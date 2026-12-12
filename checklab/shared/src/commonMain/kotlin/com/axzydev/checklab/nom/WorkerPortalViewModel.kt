package com.axzydev.checklab.nom

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.share.FileSharePayload
import com.axzydev.checklab.home.Slot
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class Compliance(
    val agreement: RecordAgreement?,
    val proposal: RecordProposal,
    val acknowledgments: List<RecordAcknowledgment>,
    val overtime: List<OvertimeRequestRow>,
    val weeks: MyWeeks?,
    val groupAgreements: List<GroupAgreement> = emptyList(),
) {
    /** Se confirma la última semana cerrada: una semana a medias no se da por buena. */
    val closedAck: RecordAcknowledgment? get() = weeks?.let { w -> acknowledgments.firstOrNull { it.periodStart.take(10) == w.previous.periodStart } }
}

data class LeaveData(val balance: LeaveBalance, val types: List<LeaveType>, val requests: List<LeaveRequestRow>)

data class WorkerPortalState(
    val telework: Slot<MeTelework> = Slot.Loading,
    val compliance: Slot<Compliance> = Slot.Loading,
    val leave: Slot<LeaveData> = Slot.Loading,
    /** Acuerdos de jornada que RH propuso y la persona aún no acepta. */
    val agreements: List<DistributionAgreement> = emptyList(),
    val busy: Boolean = false,
    /** Acta de un acuerdo de grupo lista para abrirse con el menú del sistema. */
    val document: FileSharePayload? = null,
    val notice: String? = null,
    val error: String? = null,
)

/** Pestañas de Mi jornada fuera de la checada: teletrabajo, registro y horas extra, vacaciones. */
class WorkerPortalViewModel(private val api: WorkerApi, private val today: () -> LocalDate) : ViewModel() {
    private val _state = MutableStateFlow(WorkerPortalState())
    val state: StateFlow<WorkerPortalState> = _state.asStateFlow()

    fun load() {
        fetch({ api.telework() }) { s, v -> s.copy(telework = v) }
        fetch({
            coroutineScope {
                val agreement = async { api.recordAgreement() }
                val proposal = async { api.recordProposal() }
                val acks = async { api.acknowledgments() }
                val overtime = async { api.overtimeRequests() }
                val weeks = async { runCatching { api.weeks() }.getOrNull() }
                val groups = async { runCatching { api.groupAgreements() }.getOrDefault(emptyList()) }
                Compliance(agreement.await(), proposal.await(), acks.await(), overtime.await(), weeks.await(), groups.await())
            }
        }) { s, v -> s.copy(compliance = v) }
        viewModelScope.launch {
            val pending = runCatching { api.distributionAgreements() }.getOrNull()?.filter { it.acceptedAt == null } ?: return@launch
            _state.update { it.copy(agreements = pending) }
        }
        fetch({
            val year = today().year
            LeaveData(api.leaveBalance(year), api.leaveTypes().filter { it.active }, api.myLeave())
        }) { s, v -> s.copy(leave = v) }
    }

    private fun <T> fetch(call: suspend () -> T, set: (WorkerPortalState, Slot<T>) -> WorkerPortalState) {
        viewModelScope.launch {
            val r = try {
                Slot.Ready(call())
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { set(it, r) }
        }
    }

    /** Ejecuta una acción, avisa y recarga; un error del API se muestra tal cual. */
    private fun act(done: String, block: suspend () -> Unit) {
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

    fun dismiss() = _state.update { it.copy(notice = null, error = null) }

    fun acceptTelework(policy: TeleworkPolicy) = act("Aceptaste la política de teletrabajo.") { api.acceptTelework(policy) }

    fun submitChecklist(kind: String, answers: Map<String, Boolean>) =
        act("Checklist enviado a Recursos Humanos.") { api.submitChecklist(kind, answers.mapValues { if (it.value) "YES" else "NO" }) }

    fun acceptAgreement(proposal: RecordProposal) = act("Firmaste el acuerdo del método de registro.") { api.acceptRecordAgreement(proposal) }

    /** Constancia de la última semana cerrada: la persona la confirma o reporta qué no coincide. */
    fun acknowledgeWeek(week: MyWeek, accept: Boolean, note: String?) =
        act(if (accept) "Confirmaste tu semana." else "Enviaste tu discrepancia de la semana.") {
            api.acknowledge(AcknowledgeRequest(week.periodStart, week.periodEnd, accept, note?.takeIf { it.isNotBlank() }))
        }

    fun acceptDistributionAgreement(id: String) = act("Aceptaste el acuerdo de jornada.") { api.acceptDistributionAgreement(id) }

    fun openGroupDocument(row: GroupAgreement) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val bytes = api.groupAgreementDocument(row.id)
                val name = row.documentName ?: "acta-${row.id.take(8)}.pdf"
                _state.update { it.copy(document = FileSharePayload(name, bytes, row.documentType ?: "application/pdf", row.title)) }
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun documentShown(failed: Boolean) =
        _state.update { it.copy(document = null, error = if (failed) "No se pudo abrir el acta en este equipo." else it.error) }

    fun decideOvertime(id: String, accept: Boolean) =
        act(if (accept) "Aceptaste el tiempo extra." else "Rechazaste el tiempo extra.") { api.decideOvertime(id, accept) }

    fun requestLeave(typeId: String, start: String, end: String, reason: String) =
        act("Solicitud enviada; te avisamos cuando RH la decida.") { api.requestLeave(CreateLeave(typeId, start, end, reason.trim().takeIf { it.isNotEmpty() })) }

    fun cancelLeave(id: String) = act("Solicitud cancelada.") { api.cancelLeave(id) }
}
