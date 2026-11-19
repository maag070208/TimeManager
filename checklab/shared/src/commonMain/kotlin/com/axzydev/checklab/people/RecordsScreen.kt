package com.axzydev.checklab.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class RecordsState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val records: HrRecords? = null,
    val filter: String = "ALL",
    val query: String = "",
    val selectedId: String? = null,
    val selectedDocuments: List<EmployeeDocument> = emptyList(),
    val notifying: String? = null,
)

/** Tablero de expedientes (`/dashboard/hr-records`) con avisos de faltantes. */
class RecordsViewModel(private val api: PeopleApi) : ViewModel() {
    private val _state = MutableStateFlow(RecordsState())
    val state: StateFlow<RecordsState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val records = api.records()
                _state.update {
                    it.copy(
                        loading = false,
                        records = records,
                        selectedId = it.selectedId ?: records.rows.firstOrNull()?.userId,
                    )
                }
                (_state.value.selectedId)?.let { id -> loadDocuments(id) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun filter(value: String) = _state.update { it.copy(filter = value) }

    fun search(text: String) = _state.update { it.copy(query = text) }

    fun select(userId: String) {
        _state.update { it.copy(selectedId = userId, selectedDocuments = emptyList()) }
        loadDocuments(userId)
    }

    private fun loadDocuments(userId: String) {
        viewModelScope.launch {
            val docs = runCatching { api.documents(userId) }.getOrDefault(emptyList())
            if (_state.value.selectedId == userId) _state.update { it.copy(selectedDocuments = docs) }
        }
    }

    fun notify(userId: String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null, notifying = userId) }
        viewModelScope.launch {
            try {
                api.notifyMissingRecords(userId)
                _state.update { it.copy(busy = false, notifying = null, notice = "Aviso enviado a la persona.") }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, notifying = null, error = e.message) }
            }
        }
    }

    fun notifyPending(userIds: List<String>) {
        if (_state.value.busy || userIds.isEmpty()) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val result = api.notifyMissingRecordsBulk(userIds.take(500))
                _state.update {
                    it.copy(
                        busy = false,
                        notice = "Avisados: ${result.notified}. Con correo: ${result.emailed}. Omitidos: ${result.skipped}.",
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }
}

@Composable
fun ColumnScope.RecordsContent(
    me: Me? = null,
    vm: RecordsViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val timezone = me?.tenant?.timezone ?: "America/Mexico_City"
    LaunchedEffect(Unit) { vm.load() }

    editId?.let { id ->
        EmployeeProfileEditContent(
            id = id,
            me = me,
            timezone = timezone,
            onBack = { editId = null },
            onSaved = { editId = null },
        )
        return
    }
    openId?.let { id ->
        EmployeeDetailContent(
            id = id,
            me = me,
            timezone = timezone,
            onBack = { openId = null },
            onEditProfile = { editId = id },
            onAccount = {},
            onHistory = {},
        )
        return
    }

    LinkButton("Actualizar expedientes", vm::load)
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    if (state.loading && state.records == null) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    val records = state.records ?: return
    val summary = records.summary
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Expedientes del personal")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Completos", "${summary.complete}/${summary.employees}", Modifier.weight(1f), accent = Brand.MintInk)
            Kpi("Faltan obligatorios", "${summary.missingRequired}", Modifier.weight(1f), accent = Brand.Rose)
            Kpi("Faltan datos", "${summary.missingFields}", Modifier.weight(1f), accent = Brand.AmberInk)
        }
    }
    val counts = mapOf(
        "ALL" to records.rows.size,
        RECORD_REQUIRED to records.rows.count { recordStatus(it) == RECORD_REQUIRED },
        RECORD_INCOMPLETE to records.rows.count { recordStatus(it) == RECORD_INCOMPLETE },
        RECORD_COMPLETE to records.rows.count { recordStatus(it) == RECORD_COMPLETE },
    )
    PillTabs(
        listOf("Todos (${counts["ALL"]})", "Obligatorio (${counts[RECORD_REQUIRED]})", "Incompleto (${counts[RECORD_INCOMPLETE]})", "Completo (${counts[RECORD_COMPLETE]})"),
        listOf("ALL", RECORD_REQUIRED, RECORD_INCOMPLETE, RECORD_COMPLETE).indexOf(state.filter),
        { vm.filter(listOf("ALL", RECORD_REQUIRED, RECORD_INCOMPLETE, RECORD_COMPLETE)[it]) },
    )
    Field(state.query, vm::search, "Buscar por nombre, número o área")

    val query = state.query.trim().lowercase()
    val visible = records.rows
        .filter { state.filter == "ALL" || recordStatus(it) == state.filter }
        .filter { query.isEmpty() || listOf(it.name, it.employeeNumber, it.departmentName).any { value -> (value ?: "").lowercase().contains(query) } }
    val pending = visible.filter { recordStatus(it) != RECORD_COMPLETE }
    if (pending.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${pending.size} con pendientes", color = Brand.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            SmallLink("Avisar a pendientes") { vm.notifyPending(pending.map { it.userId }) }
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("${visible.size} expediente${if (visible.size == 1) "" else "s"}")
        if (visible.isEmpty()) Text("Sin expedientes con este filtro.", color = Brand.Muted)
        visible.forEach { row ->
            val status = recordStatus(row)
            ListRow(
                title = row.name,
                detail = listOfNotNull(
                    row.employeeNumber?.let { "#$it" },
                    row.departmentName,
                    row.missingRequired.firstOrNull()?.let { "Falta: ${it.name}" },
                ).joinToString(" · "),
                status = recordStatusLabel(status),
                statusColor = if (status == RECORD_REQUIRED) Brand.Rose else if (status == RECORD_COMPLETE) Brand.MintInk else Brand.AmberInk,
                statusTint = if (status == RECORD_REQUIRED) Brand.RoseSoft else if (status == RECORD_COMPLETE) Brand.MintSoft else Brand.AmberSoft,
                onClick = { vm.select(row.userId) },
            )
        }
    }
    val selected = visible.firstOrNull { it.userId == state.selectedId }
    if (selected != null) {
        RecordDetail(selected, state, vm, onOpenRecord = { openId = selected.userId })
    }
}

@Composable
private fun ColumnScope.RecordDetail(
    row: RecordRow,
    state: RecordsState,
    vm: RecordsViewModel,
    onOpenRecord: () -> Unit,
) {
    val uri = LocalUriHandler.current
    val deliveredTypes = row.requiredDocuments.count { it.delivered }
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PersonAvatar(row.name, null, 48)
            Column(Modifier.weight(1f)) {
                Text(row.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    listOfNotNull(row.employeeNumber?.let { "#$it" }, row.departmentName, row.jobTitle).joinToString(" · "),
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
            }
            Pill(recordStatusLabel(recordStatus(row)), Brand.AmberInk, Brand.AmberSoft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Obligatorios", "$deliveredTypes/${row.requiredDocuments.size}", Modifier.weight(1f))
            Kpi(
                "Datos",
                "${row.filledFields.size}/${row.filledFields.size + row.missingFields.size}",
                Modifier.weight(1f),
                accent = Brand.MintInk,
            )
        }
        if (row.requiredDocuments.isNotEmpty()) {
            Eyebrow("Documentos obligatorios")
            row.requiredDocuments.forEach { doc ->
                val file = state.selectedDocuments
                    .filter { it.documentTypeId == doc.id }
                    .maxByOrNull { it.createdAt.orEmpty() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        doc.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (doc.delivered && file != null) {
                        SmallLink("Ver") { uri.openUri(file.url) }
                    } else {
                        Text("Pendiente", color = Brand.Rose, fontSize = 12.sp)
                    }
                }
            }
        }
        if (row.missingFields.isNotEmpty()) {
            Eyebrow("Datos personales faltantes", color = Brand.AmberInk)
            Text(row.missingFields.joinToString(", ") { profileFieldLabel(it) }, color = Brand.Muted, fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallLink("Avisar de faltantes") { vm.notify(row.userId) }
            SmallLink("Abrir ficha") { onOpenRecord() }
        }
        PendingNotice("Subir documentos requiere selector de archivos nativo; queda pendiente (se hace desde la web).")
    }
}
