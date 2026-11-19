package com.axzydev.checklab.approvals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.time.formatMinutes
import com.axzydev.checklab.core.time.timeInZone
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.navigation.Avatar
import com.axzydev.checklab.nom.LEAVE_STATUS
import com.axzydev.checklab.nom.LeaveRequestRow
import com.axzydev.checklab.people.Named
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.koin.compose.viewmodel.koinViewModel

/** Estado común de una lista que se carga, se filtra y tiene acciones. */
data class ListState<T>(
    val items: Slot<T> = Slot.Loading,
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
)

/** Base de las pantallas de lista: carga con su filtro, acciones con aviso y recarga. */
abstract class ListViewModel<T> : ViewModel() {
    protected val _state = MutableStateFlow(ListState<T>())
    val state: StateFlow<ListState<T>> = _state.asStateFlow()

    protected abstract suspend fun fetch(): T

    fun load() {
        viewModelScope.launch {
            val r = try {
                Slot.Ready(fetch())
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(items = r) }
        }
    }

    protected fun fail(message: String) {
        _state.update { it.copy(error = message) }
    }

    protected fun act(done: String?, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, notice = null, error = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(notice = done) }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}

@Composable
fun <T> ColumnScope.ListFrame(state: ListState<T>, content: @Composable ColumnScope.(T) -> Unit) {
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    when (val s = state.items) {
        Slot.Hidden -> Unit
        Slot.Loading -> {
            CardSkeleton(Modifier.fillMaxWidth())
            CardSkeleton(Modifier.fillMaxWidth())
        }
        is Slot.Failed -> Notice(s.message)
        is Slot.Ready -> content(s.value)
    }
}

// ── Notificaciones ────────────────────────────────────────────────────────

/** "1 notificación", "3 notificaciones": el plural pierde la tilde. */
fun notificationsCount(n: Int): String = if (n == 1) "1 notificación" else "$n notificaciones"

class NotificationsViewModel(private val api: ApprovalsApi, private val unread: UnreadCounter) : ListViewModel<List<Notification>>() {
    var unreadOnly = false
        private set

    override suspend fun fetch() = api.notifications(unreadOnly).data

    fun filter(unread: Boolean) {
        unreadOnly = unread
        load()
    }

    fun read(id: String) = act(null) { api.markRead(id); unread.refresh() }
    fun readAll() = act("Todas quedaron leídas.") { api.markAllRead(); unread.refresh() }
    fun delete(id: String) = act("Notificación borrada.") { api.deleteNotification(id); unread.refresh() }
}

@Composable
fun ColumnScope.NotificationsContent(vm: NotificationsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.load() }
    PillTabs(listOf("Todas", "Sin leer"), tab, { tab = it; vm.filter(it == 1) })
    ListFrame(state) { list ->
        BentoCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Eyebrow(notificationsCount(list.size)) }
                if (list.any { !it.read }) LinkButton("Marcar todas como leídas", vm::readAll)
            }
            if (list.isEmpty()) Text("No tienes notificaciones.", color = Brand.Muted)
            list.forEach { n ->
                ListRow(
                    title = n.title,
                    detail = "${n.detail.orEmpty()}\n${n.createdAt.take(10)}",
                    status = if (n.read) null else "Nueva",
                    statusColor = Brand.MintInk,
                    statusTint = Brand.MintSoft,
                    leading = {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (n.read) Brand.Line else Brand.Mint))
                    },
                    onClick = { if (!n.read) vm.read(n.id) },
                )
                Text(
                    "Borrar",
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { vm.delete(n.id) }.padding(horizontal = 4.dp, vertical = 2.dp),
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

// ── Tiempo extra ──────────────────────────────────────────────────────────

private val OVERTIME_PERIODS = listOf("DAY", "WEEK", "FORTNIGHT", "MONTH")
private val OVERTIME_STATUSES = listOf("PENDING", "APPROVED", "REJECTED", "ALL")

private fun periodLabel(period: String): String = when (period) {
    "DAY" -> "Día"
    "WEEK" -> "Semana"
    "FORTNIGHT" -> "Quincena"
    else -> "Mes"
}

/** Mueve la fecha de referencia del periodo, en días del calendario. */
fun shiftPeriod(date: String, period: String, steps: Int): String {
    val day = LocalDate.parse(date)
    val days = when (period) {
        "DAY" -> 1
        "WEEK" -> 7
        "FORTNIGHT" -> 14
        else -> 0
    }
    val moved = if (period == "MONTH") {
        if (steps > 0) day.plus(DatePeriod(months = 1)) else day.minus(DatePeriod(months = 1))
    } else {
        if (steps > 0) day.plus(DatePeriod(days = days)) else day.minus(DatePeriod(days = days))
    }
    return moved.toString()
}

data class WeeklyOvertimeState(
    val items: Slot<List<WeeklyOvertimeRow>> = Slot.Loading,
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
)

class OvertimeApprovalViewModel(private val api: ApprovalsApi, private val today: () -> LocalDate) : ListViewModel<OvertimePage>() {
    var status = "PENDING"
        private set
    var period = "WEEK"
        private set
    var date: String = today().toString()
        private set
    var query = ""
        private set
    var departmentId = ""
        private set
    var page = 1
        private set
    var totalPages = 1
        private set
    var timezone: String? = null
        private set

    private val _departments = MutableStateFlow<List<Named>>(emptyList())
    val departments: StateFlow<List<Named>> = _departments.asStateFlow()

    private val _weekly = MutableStateFlow(WeeklyOvertimeState())
    val weekly: StateFlow<WeeklyOvertimeState> = _weekly.asStateFlow()

    override suspend fun fetch(): OvertimePage {
        val result = api.overtime(date, status, page, period, query, departmentId)
        totalPages = result.totalPages.coerceAtLeast(1)
        if (result.summary.range.timezone.isNotBlank()) timezone = result.summary.range.timezone
        return result
    }

    fun show(status: String) {
        this.status = status
        page = 1
        load()
    }

    fun setPeriod(period: String) {
        this.period = period
        date = today().toString()
        page = 1
        load()
    }

    fun shift(steps: Int) {
        date = shiftPeriod(date, period, steps)
        page = 1
        load()
    }

    fun setQuery(q: String) {
        if (q.trim() == query) return
        query = q.trim()
        page = 1
        load()
    }

    fun filterDepartment(id: String) {
        departmentId = id
        page = 1
        load()
    }

    fun nextPage() {
        if (page >= totalPages) return
        page += 1
        load()
    }

    fun prevPage() {
        if (page <= 1) return
        page -= 1
        load()
    }

    fun decide(items: List<OvertimeDay>, approve: Boolean, note: String?) =
        act(if (approve) "Tiempo extra aprobado (${items.size})." else "Tiempo extra rechazado (${items.size}).") {
            api.decideOvertime(date, items.map { OvertimeItem(it.userId, it.date) }, approve, note, period, query, departmentId)
        }

    /** El rechazo exige motivo: sin motivo no se manda la decisión. */
    fun reject(items: List<OvertimeDay>, note: String) {
        if (!rejectionReady(note)) {
            fail("Escribe el motivo del rechazo: queda en el registro de la persona.")
            return
        }
        decide(items, false, note.trim())
    }

    fun loadDepartments() {
        viewModelScope.launch {
            try {
                _departments.value = api.departments()
            } catch (_: ApiException) {
            }
        }
    }

    fun loadWeekly() {
        _weekly.update { it.copy(items = Slot.Loading, error = null, notice = null) }
        viewModelScope.launch {
            try {
                _weekly.update { it.copy(items = Slot.Ready(api.weeklyOvertime(date))) }
            } catch (e: ApiException) {
                _weekly.update { it.copy(items = Slot.Failed(e.message)) }
            }
        }
    }

    fun shiftWeekForConstancia(steps: Int) {
        date = shiftPeriod(date, "WEEK", steps)
        loadWeekly()
    }

    fun confirmWeekly(id: String) {
        if (_weekly.value.busy) return
        _weekly.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.confirmWeeklyOvertime(id)
                _weekly.update { it.copy(busy = false, notice = "Constancia semanal confirmada y congelada.") }
                loadWeekly()
            } catch (e: ApiException) {
                _weekly.update { it.copy(busy = false, error = e.message) }
            }
        }
    }
}

@Composable
fun ColumnScope.OvertimeApprovalContent(me: Me, vm: OvertimeApprovalViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val departments by vm.departments.collectAsState()
    val weekly by vm.weekly.collectAsState()
    var section by rememberSaveable { mutableStateOf(0) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    val canApprove = me.can("overtime.approve")
    val canConfirmWeekly = me.can("time_clock.write")
    LaunchedEffect(Unit) {
        vm.loadDepartments()
        if (canApprove) vm.load() else vm.show("APPROVED")
    }
    LaunchedEffect(search) {
        if (search.trim() == vm.query) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        vm.setQuery(search)
    }
    PillTabs(listOf("Días", "Constancia semanal"), section, {
        section = it
        if (it == 1) vm.loadWeekly()
    })
    if (section == 1) {
        WeeklyConstancia(vm, weekly, canConfirmWeekly)
        return
    }

    PillTabs(OVERTIME_PERIODS.map(::periodLabel), OVERTIME_PERIODS.indexOf(vm.period).coerceAtLeast(0), {
        selected.clear()
        vm.setPeriod(OVERTIME_PERIODS[it])
    })
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinkButton("‹ Anterior", { selected.clear(); vm.shift(-1) })
        Text(
            "${periodLabel(vm.period)} · ${vm.date}",
            Modifier.weight(1f),
            color = Brand.Muted,
            fontSize = 12.5.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        LinkButton("Siguiente ›", { selected.clear(); vm.shift(1) })
    }
    val visibleStatuses = if (canApprove) OVERTIME_STATUSES else listOf("APPROVED")
    val tabs = if (canApprove) listOf("Por aprobar", "Aprobado", "Rechazado", "Todas") else listOf("Aprobado")
    PillTabs(tabs, tab.coerceIn(0, tabs.size - 1), {
        tab = it
        selected.clear()
        vm.show(visibleStatuses[it])
    })
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Filtros")
        Field(search, { search = it }, "Buscar persona", imeAction = androidx.compose.ui.text.input.ImeAction.Search, onDone = { vm.setQuery(search) })
        PillTabs(
            listOf("Todos los departamentos") + departments.map { it.name },
            if (vm.departmentId.isBlank()) 0 else departments.indexOfFirst { it.id == vm.departmentId } + 1,
            {
                selected.clear()
                vm.filterDepartment(if (it == 0) "" else departments[it - 1].id)
            },
        )
    }
    ListFrame(state) { page ->
        val s = page.summary
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Resumen del periodo")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Por aprobar", formatMinutes(s.pendingMinutes), Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
                Kpi("Aprobado", formatMinutes(s.approvedMinutes), Modifier.weight(1f), accent = Brand.MintInk, tint = Brand.MintSoft)
            }
            Text(
                "${s.peopleWithPending} persona${if (s.peopleWithPending == 1) "" else "s"} con días pendientes · ${s.pendingDays} por aprobar · ${s.approvedDays} aprobados · ${s.rejectedDays} rechazados",
                color = Brand.Muted,
                fontSize = 13.sp,
            )
            if (s.byDepartment.isNotEmpty()) {
                Text(
                    s.byDepartment.take(3).joinToString(" · ") { "${it.departmentName ?: "Sin departamento"} ${formatMinutes(it.minutes)}" },
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
            }
        }
        if (!canApprove) Notice("Puedes consultar el tiempo extra aprobado; aprobarlo o rechazarlo requiere el permiso de aprobación.", error = false)
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Días")
            if (page.data.isEmpty()) Text("Nada en esta vista.", color = Brand.Muted)
            page.data.forEach { d ->
                val key = "${d.userId}|${d.date}"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canApprove && vm.status == "PENDING") {
                        Checkbox(
                            checked = key in selected,
                            onCheckedChange = { if (it) selected += key else selected -= key },
                            colors = CheckboxDefaults.colors(checkedColor = Brand.MintInk),
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        ListRow(
                            title = d.employeeName,
                            detail = buildString {
                                append("${d.date} · trabajó ${formatMinutes(d.workedMin)} de ${formatMinutes(d.scheduledMin)}")
                                val tz = vm.timezone ?: me.tenant?.timezone
                                val exit = d.exitAt?.let { iso -> tz?.let { timeInZone(iso, it) } }
                                if (d.withoutSchedule) append("\nSin horario")
                                else {
                                    append(" · ${if (d.restDay) "Descanso" else d.shift ?: "—"}")
                                    if (exit != null) append(" · salida $exit")
                                }
                                d.departmentName?.let { append(" · $it") }
                                if (d.status != "PENDING") append("\n${if (d.status == "APPROVED") "Aprobado" else "Rechazado"}${d.decidedByName?.let { " por $it" } ?: ""}${d.decidedAt?.let { " el ${it.take(10)}" } ?: ""}${d.note?.let { " · $it" } ?: ""}")
                                else if (d.note != null) append("\n${d.note}")
                            },
                            status = when (d.status) {
                                "APPROVED" -> "Aprobado"
                                "REJECTED" -> "Rechazado"
                                else -> "+${formatMinutes(d.extraMin)}"
                            },
                            statusColor = when (d.status) {
                                "APPROVED" -> Brand.MintInk
                                "REJECTED" -> Brand.Rose
                                else -> Brand.AmberInk
                            },
                            statusTint = when (d.status) {
                                "APPROVED" -> Brand.MintSoft
                                "REJECTED" -> Brand.RoseSoft
                                else -> Brand.AmberSoft
                            },
                            leading = { Avatar(d.employeeName, 30) },
                        )
                    }
                }
            }
            if (canApprove && vm.status == "PENDING" && page.data.isNotEmpty()) {
                Text(
                    if (selected.size == page.data.size) "Quitar selección" else "Seleccionar todo",
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                        if (selected.size == page.data.size) selected.clear() else { selected.clear(); selected.addAll(page.data.map { "${it.userId}|${it.date}" }) }
                    }.padding(4.dp),
                    color = Brand.MintInk,
                    fontWeight = FontWeight.SemiBold,
                )
                if (selected.isNotEmpty()) {
                    Field(note, { note = it }, "Motivo (obligatorio si rechazas)")
                    val chosen = page.data.filter { "${it.userId}|${it.date}" in selected }
                    ButtonPair(
                        "Aprobar ${chosen.size}",
                        { vm.decide(chosen, true, note); selected.clear(); note = "" },
                        "Rechazar ${chosen.size}",
                        {
                            if (rejectionReady(note)) {
                                vm.reject(chosen, note)
                                selected.clear()
                                note = ""
                            } else {
                                vm.reject(chosen, note)
                            }
                        },
                        state.busy,
                    )
                }
            }
        }
        if (page.totalPages > 1) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinkButton("‹ Anterior", vm::prevPage)
                Text("Página ${page.page} de ${page.totalPages} · ${page.total} días", Modifier.weight(1f), color = Brand.Muted, fontSize = 12.5.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                LinkButton("Siguiente ›", vm::nextPage)
            }
        }
    }
}

@Composable
private fun ColumnScope.WeeklyConstancia(vm: OvertimeApprovalViewModel, weekly: WeeklyOvertimeState, canConfirm: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinkButton("‹ Semana anterior", { vm.shiftWeekForConstancia(-1) })
        Text("Semana del ${vm.date}", Modifier.weight(1f), color = Brand.Muted, fontSize = 12.5.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        LinkButton("Siguiente ›", { vm.shiftWeekForConstancia(1) })
    }
    weekly.notice?.let { Notice(it, error = false) }
    weekly.error?.let { Notice(it) }
    when (val slot = weekly.items) {
        Slot.Hidden -> Unit
        Slot.Loading -> {
            CardSkeleton(Modifier.fillMaxWidth())
            CardSkeleton(Modifier.fillMaxWidth())
        }
        is Slot.Failed -> Notice(slot.message)
        is Slot.Ready -> {
            val rows = slot.value
            val totals = rows.fold(listOf(0, 0, 0, 0, 0)) { acc, r ->
                listOf(
                    acc[0] + r.ordinaryMin,
                    acc[1] + r.otDoubleMin,
                    acc[2] + r.otTripleMin,
                    acc[3] + r.otIllegalMin,
                    acc[4] + r.restDayWorkedMin,
                )
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Constancia semanal LFT")
                Text("Clasificación legal por persona y semana: las primeras horas extra son dobles, el excedente del tope va triple y el excedente ilegal se marca en rojo. Al confirmar, la semana se congela.", color = Brand.Muted, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Ordinarias", formatMinutes(totals[0]), Modifier.weight(1f))
                    Kpi("Dobles", formatMinutes(totals[1]), Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Triples", formatMinutes(totals[2]), Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
                    Kpi("Excedente ilegal", formatMinutes(totals[3]), Modifier.weight(1f), accent = if (totals[3] > 0) Brand.Rose else Brand.MintInk, tint = if (totals[3] > 0) Brand.RoseSoft else Brand.MintSoft)
                }
                if (totals[4] > 0) InfoRow("Descanso trabajado", formatMinutes(totals[4]))
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Personas")
                if (rows.isEmpty()) Text("Sin horas extra esta semana.", color = Brand.Muted)
                rows.forEach { r ->
                    ListRow(
                        title = r.user?.name ?: r.userId,
                        detail = buildString {
                            append("Semana del ${r.weekStart.take(10)} · ordinarias ${formatMinutes(r.ordinaryMin)}")
                            append("\ndobles ${formatMinutes(r.otDoubleMin)} · triples ${formatMinutes(r.otTripleMin)} · excedente ${formatMinutes(r.otIllegalMin)}")
                            r.user?.employeeNumber?.let { append(" · #$it") }
                            if (r.violations.isNotEmpty()) append("\n${r.violations.joinToString(" · ")}")
                        },
                        status = when (r.status) {
                            "CONFIRMED" -> "Confirmada"
                            "CLOSED" -> "Cerrada"
                            else -> "Borrador"
                        },
                        statusColor = when (r.status) {
                            "CONFIRMED" -> Brand.MintInk
                            "CLOSED" -> Brand.Muted
                            else -> Brand.AmberInk
                        },
                        statusTint = when (r.status) {
                            "CONFIRMED" -> Brand.MintSoft
                            "CLOSED" -> Brand.Surface
                            else -> Brand.AmberSoft
                        },
                        leading = { Avatar(r.user?.name ?: r.id, 28) },
                    )
                    if (canConfirm && r.status == "DRAFT") {
                        PrimaryButton("Confirmar constancia", { vm.confirmWeekly(r.id) }, busy = weekly.busy)
                    }
                }
                if (!canConfirm) Text("Puedes consultar la constancia; confirmarla requiere el permiso de escritura de jornada.", color = Brand.Muted, fontSize = 12.sp)
            }
        }
    }
}

// ── Vacaciones y permisos (RH) ────────────────────────────────────────────

class LeaveApprovalViewModel(private val api: ApprovalsApi) : ListViewModel<List<LeaveRequestRow>>() {
    var status: String? = "PENDING"
        private set

    override suspend fun fetch() = api.leaveRequests(status)

    fun show(status: String?) {
        this.status = status
        load()
    }

    fun decide(id: String, approve: Boolean, note: String?) =
        act(if (approve) "Solicitud aprobada." else "Solicitud rechazada.") { api.decideLeave(id, approve, note) }
}

@Composable
fun ColumnScope.LeaveApprovalContent(me: Me, vm: LeaveApprovalViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.load() }
    val canDecide = me.can("time_clock.write")
    PillTabs(listOf("Pendientes", "Aprobadas", "Rechazadas", "Todas"), tab, {
        tab = it
        vm.show(listOf("PENDING", "APPROVED", "REJECTED", null)[it])
    })
    ListFrame(state) { list ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("${list.size} solicitud${if (list.size == 1) "" else "es"}")
            if (list.isEmpty()) Text("No hay solicitudes en esta vista.", color = Brand.Muted)
            list.forEach { r -> LeaveRow(r, canDecide, state.busy, vm) }
        }
    }
}

@Composable
private fun LeaveRow(r: LeaveRequestRow, canDecide: Boolean, busy: Boolean, vm: LeaveApprovalViewModel) {
    var note by remember(r.id) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ListRow(
            title = "${r.user?.name ?: "Persona"} · ${r.type.name}",
            detail = "${r.startDate.take(10)} al ${r.endDate.take(10)} · ${r.days} día${if (r.days == 1) "" else "s"}${r.reason?.let { "\n$it" } ?: ""}",
            status = LEAVE_STATUS[r.status] ?: r.status,
            statusColor = when (r.status) { "APPROVED" -> Brand.MintInk; "PENDING" -> Brand.AmberInk; "REJECTED" -> Brand.Rose; else -> Brand.Muted },
            statusTint = when (r.status) { "APPROVED" -> Brand.MintSoft; "PENDING" -> Brand.AmberSoft; "REJECTED" -> Brand.RoseSoft; else -> Brand.Surface },
            leading = { Avatar(r.user?.name ?: r.id, 30) },
        )
        if (canDecide && r.status == "PENDING") {
            Field(note, { note = it }, "Nota para la persona (opcional)")
            ButtonPair("Aprobar", { vm.decide(r.id, true, note) }, "Rechazar", { vm.decide(r.id, false, note) }, busy)
        }
        Spacer(Modifier.width(1.dp))
    }
}

/**
 * Avisos sin leer de la pestaña "Avisos". Uno por sesión (single en Koin) para que la barra
 * y la pantalla de notificaciones compartan el número; si la consulta falla, queda el último valor.
 */
class UnreadCounter(private val api: ApprovalsApi) {
    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    suspend fun refresh() {
        try {
            _count.value = api.unreadCount()
        } catch (_: ApiException) {
        }
    }
}
