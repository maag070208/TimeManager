package com.axzydev.checklab.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.share.SharePayload
import com.axzydev.checklab.core.share.rememberSharer
import com.axzydev.checklab.core.time.tenantToday
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** Motivos en el orden del formulario de la web. */
val ACTA_REASON_KEYS = listOf("ABSENCE", "TARDINESS", "INTOXICATION", "MISCONDUCT", "NONCOMPLIANCE", "OTHER")

/** Folio legible del acta: el API no maneja folio, se deriva del id (como la credencial en la web). */
fun actaFolio(id: String): String = "ACTA-${id.take(8).uppercase()}"

fun actaDate(value: String?): String {
    if (value.isNullOrBlank()) return "—"
    val parts = value.take(10).split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else value
}

/** Texto para compartir el acta (no hay PDF nativo): mismo contenido del detalle. */
fun actaShareText(report: ActaReport): String {
    val subject = "Acta administrativa · ${report.user.name}"
    val body = buildString {
        appendLine(subject)
        appendLine("Folio: ${actaFolio(report.id)}")
        appendLine("Persona: ${report.user.name}${report.user.employeeNumber?.let { " (#$it)" } ?: ""}")
        report.user.jobTitle?.let { appendLine("Puesto: $it") }
        backorderDepartment(report)?.let { appendLine("Área: $it") }
        appendLine("Motivo: ${ACTA_REASONS[report.reason] ?: report.reason}")
        appendLine("Fecha del incidente: ${actaDate(report.incidentDate)}")
        report.createdBy?.name?.let { appendLine("Registró: $it") }
        appendLine()
        appendLine("Hechos:")
        appendLine(report.description)
        if (!report.sanction.isNullOrBlank()) {
            appendLine()
            appendLine("Sanción: ${report.sanction}")
        }
    }
    return body.trim()
}

private fun backorderDepartment(report: ActaReport): String? {
    val department = report.user.department?.name ?: return null
    val subarea = report.user.subarea?.name
    return if (subarea.isNullOrBlank()) department else "$department — $subarea"
}

data class ActasState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val rows: List<ActaReport> = emptyList(),
    val total: Int = 0,
    val query: String = "",
    val reason: String? = null,
    val monthOnly: Boolean = false,
    val detail: ActaReport? = null,
    val detailLoading: Boolean = false,
    val creating: Boolean = false,
    val people: List<ActaPerson> = emptyList(),
    val peopleLoading: Boolean = false,
)

/** Actas administrativas: consulta con filtros, detalle, alta y baja. */
class ActasViewModel(private val api: ActasApi) : ViewModel() {
    private val _state = MutableStateFlow(ActasState())
    val state: StateFlow<ActasState> = _state.asStateFlow()

    private var timezone = "America/Mexico_City"
    private var searchJob: Job? = null
    private var peopleJob: Job? = null

    fun start(tz: String) {
        timezone = tz.ifBlank { timezone }
        load()
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }

    /** Aviso informativo de la pantalla (p. ej. compartir no disponible). */
    fun notify(message: String) = _state.update { it.copy(notice = message, error = null) }

    fun search(text: String) {
        _state.update { it.copy(query = text) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(350)
            load()
        }
    }

    fun filterReason(reason: String?) {
        _state.update { it.copy(reason = reason, monthOnly = false) }
        load()
    }

    fun toggleMonth() {
        _state.update { it.copy(monthOnly = !it.monthOnly) }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = it.rows.isEmpty(), error = null) }
        viewModelScope.launch {
            try {
                val s = _state.value
                val (from, to) = if (s.monthOnly) {
                    val today = tenantToday(timezone).toString()
                    today.take(8) + "01" to today
                } else {
                    null to null
                }
                val page = api.query(q = s.query, reason = s.reason, fromDate = from, toDate = to)
                _state.update { it.copy(loading = false, rows = page.data, total = page.total) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun open(id: String) {
        _state.update { it.copy(detailLoading = true, detail = null, error = null) }
        viewModelScope.launch {
            try {
                val report = api.get(id)
                _state.update { it.copy(detailLoading = false, detail = report) }
            } catch (e: ApiException) {
                _state.update { it.copy(detailLoading = false, error = e.message) }
            }
        }
    }

    fun closeDetail() = _state.update { it.copy(detail = null, detailLoading = false) }

    fun beginCreate() = _state.update { it.copy(creating = true, people = emptyList()) }

    fun cancelCreate() = _state.update { it.copy(creating = false) }

    fun searchPeople(text: String) {
        peopleJob?.cancel()
        peopleJob = viewModelScope.launch {
            _state.update { it.copy(peopleLoading = true) }
            delay(350)
            val rows = runCatching { api.people(text) }.getOrDefault(emptyList())
            _state.update { it.copy(peopleLoading = false, people = rows) }
        }
    }

    fun create(userId: String, reason: String, incidentDate: String, description: String, sanction: String, onCreated: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.create(
                    CreateActaBody(
                        userId = userId,
                        reason = reason,
                        incidentDate = incidentDate,
                        description = description.trim(),
                        sanction = sanction.trim().ifBlank { null },
                    ),
                )
                _state.update { it.copy(busy = false, creating = false, notice = "Acta registrada.") }
                onCreated()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun remove(id: String, onDeleted: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.remove(id)
                _state.update { it.copy(busy = false, detail = null, notice = "Acta eliminada.") }
                onDeleted()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }
}

fun actaFormProblem(userId: String, description: String, incidentDate: String): String? = when {
    userId.isBlank() -> "Elige a la persona del acta."
    description.trim().length < 3 -> "Describe los hechos (mínimo 3 caracteres)."
    incidentDate.isBlank() -> "Elige la fecha del incidente."
    else -> null
}

@Composable
fun ColumnScope.ActasContent(me: Me? = null, vm: ActasViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val sessionMe = rememberSessionMe(me)
    val canManage = allowed(sessionMe, "hr.disciplinary_reports")
    var reasonIndex by rememberSaveable { mutableStateOf(0) }
    var askDelete by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.start(sessionMe?.tenant?.timezone ?: "America/Mexico_City") }

    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    val detail = state.detail

    when {
        state.detailLoading -> {
            CardSkeletonList()
        }
        detail != null -> {
            ActaDetail(
                report = detail,
                canManage = canManage,
                busy = state.busy,
                askDelete = askDelete,
                onAskDelete = { askDelete = true },
                onCloseAsk = { askDelete = false },
                onDelete = { report -> askDelete = false; vm.remove(report.id) { vm.closeDetail() } },
                onBack = { askDelete = false; vm.closeDetail() },
                onNotice = vm::notify,
            )
        }
        state.creating -> {
            ActaCreate(
                state = state,
                canManage = canManage,
                timezone = sessionMe?.tenant?.timezone ?: "America/Mexico_City",
                onCancel = { vm.cancelCreate() },
                onCreate = { userId, reason, date, description, sanction ->
                    vm.create(userId, reason, date, description, sanction) { vm.cancelCreate() }
                },
                onSearchPeople = vm::searchPeople,
            )
        }
        else -> ActaList(
            state = state,
            canManage = canManage,
            reasonIndex = reasonIndex,
            onSearch = vm::search,
            onReason = { index ->
                reasonIndex = index
                vm.filterReason(if (index == 0) null else ACTA_REASON_KEYS[index - 1])
            },
            onMonth = { vm.toggleMonth() },
            onCreate = { vm.beginCreate() },
            onOpen = { vm.open(it) },
        )
    }
}

@Composable
private fun ColumnScope.CardSkeletonList() {
    com.axzydev.checklab.design.CardSkeleton(Modifier.fillMaxWidth())
    com.axzydev.checklab.design.CardSkeleton(Modifier.fillMaxWidth())
}

@Composable
private fun ColumnScope.ActaList(
    state: ActasState,
    canManage: Boolean,
    reasonIndex: Int,
    onSearch: (String) -> Unit,
    onReason: (Int) -> Unit,
    onMonth: () -> Unit,
    onCreate: () -> Unit,
    onOpen: (String) -> Unit,
) {
    if (state.loading) {
        CardSkeletonList()
        return
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Actas administrativas")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Total", "${state.total}", Modifier.weight(1f))
            Kpi("En pantalla", "${state.rows.size}", Modifier.weight(1f), accent = Brand.AmberInk)
        }
        if (!canManage) {
            Text("Puedes consultar las actas; registrarlas o eliminarlas requiere el permiso de actas.", color = Brand.Muted, fontSize = 12.sp)
        }
    }
    Field(state.query, onSearch, "Buscar por nombre, número o descripción")
    PillTabs(listOf("Todas", "Mes actual"), if (state.monthOnly) 1 else 0, { if (it == 1) onMonth() else if (state.monthOnly) onMonth() })
    PillTabs(listOf("Todos") + ACTA_REASON_KEYS.map { ACTA_REASONS[it] ?: it }, reasonIndex, onReason)
    if (canManage) LinkButton("+ Nueva acta", onCreate)
    BentoCard(Modifier.fillMaxWidth()) {
        if (state.rows.isEmpty()) Text("No hay actas con este filtro.", color = Brand.Muted)
        state.rows.forEach { report ->
            ListRow(
                title = report.user.name,
                detail = listOfNotNull(
                    actaFolio(report.id),
                    report.user.employeeNumber?.let { "#$it" },
                    actaDate(report.incidentDate),
                ).joinToString(" · "),
                status = ACTA_REASONS[report.reason] ?: report.reason,
                statusColor = Brand.AmberInk,
                statusTint = Brand.AmberSoft,
                onClick = { onOpen(report.id) },
            )
        }
    }
    if (state.total > state.rows.size) {
        Text("Mostrando ${state.rows.size} de ${state.total}. Afina la búsqueda o el motivo.", color = Brand.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun ColumnScope.ActaDetail(
    report: ActaReport,
    canManage: Boolean,
    busy: Boolean,
    askDelete: Boolean,
    onAskDelete: () -> Unit,
    onCloseAsk: () -> Unit,
    onDelete: (ActaReport) -> Unit,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val sharer = rememberSharer()
    LinkButton("‹ Volver a las actas", onBack)
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(report.user.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(
                        actaFolio(report.id),
                        report.user.employeeNumber?.let { "#$it" },
                        report.user.jobTitle,
                        backorderDepartment(report),
                    ).joinToString(" · "),
                    color = Brand.Muted,
                    fontSize = 12.5.sp,
                )
            }
            Pill(ACTA_REASONS[report.reason] ?: report.reason, Brand.AmberInk, Brand.AmberSoft)
        }
        InfoRow("Fecha del incidente", actaDate(report.incidentDate))
        report.createdBy?.name?.let { InfoRow("Registró", it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallLink("Compartir acta") {
                val shared = sharer.share(SharePayload(subject = "Acta administrativa · ${report.user.name}", text = actaShareText(report)))
                if (!shared) onNotice("Este equipo no tiene con qué compartir.")
            }
            if (canManage) SmallLink("Eliminar acta", Brand.Rose) { onAskDelete() }
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Hechos")
        Text(report.description, fontSize = 13.5.sp, color = Brand.Ink)
    }
    if (!report.sanction.isNullOrBlank()) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Sanción", color = Brand.Rose)
            Text(report.sanction, fontSize = 13.5.sp, color = Brand.Ink)
        }
    }
    ConfirmDialog(
        open = askDelete,
        title = "Eliminar el acta",
        message = "Se borrará el acta ${actaFolio(report.id)} de ${report.user.name}. No se puede deshacer.",
        confirm = "Eliminar",
        danger = true,
        busy = busy,
        onConfirm = { onDelete(report) },
        onClose = onCloseAsk,
    )
}

@Composable
private fun ColumnScope.ActaCreate(
    state: ActasState,
    canManage: Boolean,
    timezone: String,
    onCancel: () -> Unit,
    onCreate: (String, String, String, String, String) -> Unit,
    onSearchPeople: (String) -> Unit,
) {
    var personQuery by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<ActaPerson?>(null) }
    var reason by rememberSaveable { mutableStateOf("ABSENCE") }
    var incidentDate by rememberSaveable { mutableStateOf(tenantToday(timezone).toString()) }
    var description by rememberSaveable { mutableStateOf("") }
    var sanction by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { onSearchPeople("") }

    LinkButton("‹ Cancelar acta", onCancel)
    if (!canManage) {
        Notice("Registrar actas requiere el permiso de actas administrativas.")
        return
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Persona y motivo")
        Field(personQuery, { personQuery = it; onSearchPeople(it) }, "Buscar persona por nombre o número")
        selected?.let { person ->
            ListRow(title = person.name, detail = listOfNotNull(person.employeeNumber?.let { "#$it" }, person.jobTitle).joinToString(" · "))
            SmallLink("Quitar selección", Brand.Rose) { selected = null }
        } ?: run {
            if (state.peopleLoading) {
                LinesSkeleton(2)
            } else if (state.people.isEmpty()) {
                Text("Sin resultados. Busca por nombre o número de empleado.", color = Brand.Muted, fontSize = 12.sp)
            }
            state.people.take(6).forEach { person ->
                ListRow(
                    title = person.name,
                    detail = listOfNotNull(person.employeeNumber?.let { "#$it" }, person.jobTitle).joinToString(" · "),
                    onClick = { selected = person },
                )
            }
        }
        ChoiceField(
            label = "Motivo",
            value = reason,
            options = ACTA_REASON_KEYS.map { it to (ACTA_REASONS[it] ?: it) },
            onSelect = { reason = it },
        )
        DateField("Fecha del incidente", incidentDate, { incidentDate = it })
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Hechos y sanción")
        LongField("Descripción de los hechos", description, { description = it })
        LongField("Sanción (opcional)", sanction, { sanction = it })
        problem?.let { Notice(it) }
        val today = tenantToday(timezone).toString()
        PrimaryButton(
            "Registrar acta",
            {
                val chosen = selected
                val base = if (chosen == null) "Elige a la persona del acta." else actaFormProblem(chosen.id, description, incidentDate)
                val error = base ?: if (incidentDate > today) "La fecha del incidente no puede ser futura." else null
                problem = error
                if (chosen != null && error == null) {
                    onCreate(chosen.id, reason, incidentDate, description, sanction)
                }
            },
            enabled = selected != null && description.trim().length >= 3,
            busy = state.busy,
        )
    }
}
