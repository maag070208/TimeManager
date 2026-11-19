package com.axzydev.checklab.settings

import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.nom.PunchType
import com.axzydev.checklab.nom.label
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koin.core.module.dsl.viewModel

// ── Acuerdos de método de registro (`/nom/record-agreements`) ─────────────

@Serializable
data class AgreementPerson(val name: String, val employeeNumber: String? = null)

/** Acuerdo del método de registro que ve RH: qué aceptó la persona y si la empresa ya firmó. */
@Serializable
data class RecordAgreementAdmin(
    val id: String,
    val userId: String = "",
    val methods: List<String> = emptyList(),
    val roundingPolicy: String? = null,
    val correctionRules: String? = null,
    val textVersion: Int = 1,
    val acceptedAt: String? = null,
    val employerAcceptedAt: String? = null,
    val user: AgreementPerson? = null,
)

val RECORD_METHOD_LABELS = mapOf("CLOCK" to "Reloj", "REMOTE" to "Web o app", "ACCESS" to "Control de acceso")

fun recordMethodsLabel(methods: List<String>): String =
    methods.map { RECORD_METHOD_LABELS[it] ?: it }.joinToString(" · ")

// ── Correcciones de checadas (`/nom/adjustments`) ─────────────────────────

/**
 * Una corrección de checada como la devuelve `GET /nom/adjustments`. Los estados
 * anterior y propuesto son JSON libre: la app solo lee `occurredAt` y `type`.
 */
@Serializable
data class PunchAdjustment(
    val id: String,
    val targetType: String = "CLOCK",
    val punchId: String? = null,
    val status: String = "PENDING",
    val reason: String = "",
    val previousState: Map<String, JsonElement> = emptyMap(),
    val newState: Map<String, JsonElement> = emptyMap(),
    val requestedByName: String? = null,
    val createdAt: String = "",
    val decidedByName: String? = null,
    val decidedAt: String? = null,
    val decisionNote: String? = null,
)

@Serializable
data class AdjustmentDecision(val note: String? = null)

private fun Map<String, JsonElement>.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Hora original de la checada (la que nunca se modifica). */
val PunchAdjustment.originalAt: String? get() = previousState.text("occurredAt")

/** Hora que propone la corrección. */
val PunchAdjustment.proposedAt: String? get() = newState.text("occurredAt")

/** Tipo propuesto cuando la persona pide una checada olvidada. */
val PunchAdjustment.proposedType: String? get() = newState.text("type")

val PunchAdjustment.isMissing: Boolean get() = targetType == "MISSING"

val ADJUSTMENT_STATUS_LABEL = mapOf("PENDING" to "Por revisar", "APPROVED" to "Aprobada", "REJECTED" to "Rechazada")

val ADJUSTMENT_TARGET_LABEL = mapOf(
    "CLOCK" to "Reloj",
    "REMOTE" to "Checada web o app",
    "ACCESS" to "Control de acceso",
    "MISSING" to "Checada olvidada",
)

/** Etiqueta del tipo de checada (`ENTRY`, `LUNCH_START`…) que llega como texto en el ajuste. */
fun punchTypeLabel(type: String?): String? = PunchType.entries.firstOrNull { it.name == type }?.label

// ── Historial de una checada (`/nom/punches/:id/history`) ─────────────────

@Serializable
data class PunchHistoryPunch(
    val id: String,
    val name: String = "",
    val employeeNumber: String = "",
    val occurredAt: String,
    val method: String? = null,
    val clockSerial: String? = null,
)

@Serializable
data class PunchHistoryEffective(
    val occurredAt: String,
    val appliedAdjustmentIds: List<String> = emptyList(),
)

@Serializable
data class PunchHistoryAudit(
    val id: String,
    val action: String,
    val userName: String? = null,
    val createdAt: String = "",
)

@Serializable
data class PunchHistory(
    val punch: PunchHistoryPunch,
    val effective: PunchHistoryEffective,
    val adjustments: List<PunchAdjustment> = emptyList(),
    val audit: List<PunchHistoryAudit> = emptyList(),
)

// ── Aviso de privacidad del cliente (`/nom/privacy/*`) ────────────────────

@Serializable
data class PrivacyConsentPerson(
    val userId: String,
    val name: String,
    val employeeNumber: String? = null,
    val acceptedAt: String? = null,
)

@Serializable
data class PrivacyConsentSummary(
    val notice: String? = null,
    val version: Int = 1,
    val updatedAt: String? = null,
    val accepted: Int = 0,
    val pending: Int = 0,
    val people: List<PrivacyConsentPerson> = emptyList(),
)

@Serializable
data class PrivacyTemplate(val template: String = "")

@Serializable
data class PrivacyNoticeUpdate(val privacyNotice: String)

/** Respuesta de `PUT /nom/telework/policy` (el API devuelve la política completa). */
@Serializable
data class WorkdayPolicyTexts(
    val privacyNotice: String? = null,
    val policyVersion: Int = 1,
    val privacyNoticeVersion: Int = 1,
)

const val PRIVACY_NOTICE_MIN = 200

/**
 * Validación local del aviso, con las mismas reglas que la web (mínimo 200
 * caracteres y solo se guarda si cambió). El API sube la versión al publicarlo.
 */
fun privacyNoticeProblem(text: String, current: String?): String? {
    val clean = text.trim()
    return when {
        clean.length < PRIVACY_NOTICE_MIN -> "El aviso debe tener al menos $PRIVACY_NOTICE_MIN caracteres."
        clean == current?.trim() -> "El aviso no cambió."
        else -> null
    }
}

/** Aviso con datos entre corchetes por llenar (solo es un aviso, no bloquea el guardado). */
fun privacyNoticeHasPlaceholders(text: String): Boolean = text.contains("[")

class WorkdayAgreementsApi(private val client: HttpClient) {
    suspend fun recordAgreements(): List<RecordAgreementAdmin> = apiCall { client.get("nom/record-agreements") }

    suspend fun signRecordAgreement(id: String): RecordAgreementAdmin =
        apiCall { client.post("nom/record-agreements/$id/employer-sign") { setBody(JsonObject(emptyMap())) } }

    suspend fun adjustments(status: String? = null): List<PunchAdjustment> = apiCall {
        client.get("nom/adjustments") {
            status?.let { parameter("status", it) }
        }
    }

    suspend fun decideAdjustment(id: String, approve: Boolean, note: String?): PunchAdjustment = apiCall {
        client.post("nom/adjustments/$id/${if (approve) "approve" else "reject"}") {
            setBody(AdjustmentDecision(note?.trim()?.takeIf { it.isNotEmpty() }))
        }
    }

    suspend fun punchHistory(punchId: String): PunchHistory = apiCall { client.get("nom/punches/$punchId/history") }

    suspend fun privacyConsents(): PrivacyConsentSummary = apiCall { client.get("nom/privacy/consents") }

    suspend fun privacyTemplate(): PrivacyTemplate = apiCall { client.get("nom/privacy/template") }

    /** El API versiona el aviso y lo pide de nuevo a todo el personal; el texto es del cliente. */
    suspend fun updatePrivacyNotice(text: String): WorkdayPolicyTexts =
        apiCall { client.put("nom/telework/policy") { setBody(PrivacyNoticeUpdate(text.trim())) } }
}

/** Acuerdos de método: la persona los acepta en Mi jornada y RH firma de enterada. */
class RecordAgreementsViewModel(private val api: WorkdayAgreementsApi) : ListViewModel<List<RecordAgreementAdmin>>() {
    override suspend fun fetch() = api.recordAgreements()

    fun sign(id: String) = act("Firma de la empresa registrada.") { api.signRecordAgreement(id) }

    fun signAll(ids: List<String>) {
        if (ids.isEmpty()) return
        act(if (ids.size == 1) "Firma de la empresa registrada." else "Firmados ${ids.size} acuerdos.") {
            ids.forEach { api.signRecordAgreement(it) }
        }
    }
}

/**
 * Correcciones de checadas para RH: la checada original nunca se modifica y cada
 * decisión queda auditada. La lista se carga completa para poder contar las
 * pestañas; el filtro por estado del API queda para consultas puntuales.
 */
class PunchCorrectionsViewModel(private val api: WorkdayAgreementsApi) : ListViewModel<List<PunchAdjustment>>() {
    var status: String? = null
        private set

    private val _history = MutableStateFlow<PunchHistory?>(null)
    val history: StateFlow<PunchHistory?> = _history.asStateFlow()

    private val _historyOf = MutableStateFlow<String?>(null)
    val historyOf: StateFlow<String?> = _historyOf.asStateFlow()

    override suspend fun fetch() = api.adjustments(status)

    fun show(status: String?) {
        this.status = status
        load()
    }

    fun decide(row: PunchAdjustment, approve: Boolean, note: String? = null) =
        act(if (approve) "Corrección aprobada." else "Corrección rechazada.") {
            api.decideAdjustment(row.id, approve, note)
        }

    /** Abre el historial de la checada; si ya está abierto el mismo, lo cierra. */
    fun history(punchId: String) {
        if (_historyOf.value == punchId) {
            closeHistory()
            return
        }
        _historyOf.value = punchId
        _history.value = null
        viewModelScope.launch {
            try {
                _history.value = api.punchHistory(punchId)
            } catch (e: ApiException) {
                _historyOf.value = null
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun closeHistory() {
        _historyOf.value = null
        _history.value = null
    }

    fun counts(): Map<String, Int> {
        val rows = (_state.value.items as? Slot.Ready<List<PunchAdjustment>>)?.value.orEmpty()
        return rows.groupingBy { it.status }.eachCount()
    }
}

/** Aviso de privacidad del cliente: RH lo publica y aquí ve quién ya lo aceptó. */
class PrivacyNoticeAdminViewModel(private val api: WorkdayAgreementsApi) : ListViewModel<PrivacyConsentSummary>() {
    private val _template = MutableStateFlow<String?>(null)
    val template: StateFlow<String?> = _template.asStateFlow()

    override suspend fun fetch() = api.privacyConsents()

    fun loadTemplate() {
        viewModelScope.launch {
            try {
                _template.value = api.privacyTemplate().template
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun clearTemplate() {
        _template.value = null
    }

    fun save(text: String, current: String?) {
        val problem = privacyNoticeProblem(text, current)
        if (problem != null) {
            _state.update { it.copy(error = problem) }
            return
        }
        act(if (current.isNullOrBlank()) "Aviso publicado; cada persona lo verá en Mi jornada." else "Aviso actualizado; todo el personal debe aceptarlo de nuevo.") {
            api.updatePrivacyNotice(text)
        }
    }
}

/** Dependencias de las pestañas nuevas de acuerdos y correcciones; se conecta en `appModules`. */
val agreementsModule = org.koin.dsl.module {
    single { WorkdayAgreementsApi(get()) }
    viewModel { RecordAgreementsViewModel(get()) }
    viewModel { PunchCorrectionsViewModel(get()) }
    viewModel { PrivacyNoticeAdminViewModel(get()) }
}
