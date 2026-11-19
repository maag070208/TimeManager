package com.axzydev.checklab.settings

import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.auth.PermissionScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.people.Page
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ── Configuración del sistema (`/nom/config`) ─────────────────────────────

@Serializable
data class AttendanceDefaults(val entryToleranceMin: Int = 0, val exitToleranceMin: Int = 0, val mealBreakMin: Int = 0, val minOvertimeMin: Int = 0)

/** De dónde sale cada tope: `tenant` (el cliente), `sys_config` (plataforma) o `legal_default`. */
@Serializable
data class ConfigSource(val workdayLimit: String = "legal_default", val weeklyLimit: String = "legal_default", val retention: String = "disabled")

@Serializable
data class ConfigLegal(
    val year: Int = 2026,
    val weeklyLimitMinutes: Int = 2880,
    val workdayLimitMinutes: Int = 720,
    val weeklyOvertimeLimitMinutes: Int = 540,
    val weeklyTripleLimitMinutes: Int = 240,
    val dailyOvertimeLimitMinutes: Int = 240,
    val maxOvertimeDaysPerWeek: Int = 4,
    val weeklyInfractionLimitMinutes: Int = 0,
)

/** Política NOM-037 del cliente y aviso de privacidad, con sus versiones. */
@Serializable
data class TeleworkPolicy(
    val teleworkPolicy: String? = null,
    val disconnectPolicy: String? = null,
    val equipmentPolicy: String? = null,
    val returnToOfficePolicy: String? = null,
    val privacyNotice: String? = null,
    val policyVersion: Int = 1,
    val privacyNoticeVersion: Int = 1,
    val policiesUpdatedAt: String? = null,
)

/** `GET /nom/config`: configuración efectiva, su origen y los máximos legales del año. */
@Serializable
data class NomConfig(
    val workdayLimitMinutes: Int = 720,
    val weekStartDay: Int = 1,
    val attendanceDefaults: AttendanceDefaults = AttendanceDefaults(),
    val weeklyLimitMinutes: Int = 2880,
    val retentionMonths: Int? = null,
    val remotePunchEnabled: Boolean = false,
    val remoteCountsForWorkday: Boolean = false,
    val blockRemoteWithoutAgreement: Boolean = false,
    val requireUnionForCollective: Boolean = false,
    val remoteGeolocationEnabled: Boolean = true,
    val lunchPunchEnabled: Boolean = true,
    val policy: TeleworkPolicy = TeleworkPolicy(),
    val source: ConfigSource = ConfigSource(),
    val legal: ConfigLegal = ConfigLegal(),
)

@Serializable
data class DistributionAgreement(
    val id: String,
    val kind: String = "INDIVIDUAL",
    val party: String = "WORKER",
    val effectiveFrom: String,
    val effectiveTo: String? = null,
    val evidenceText: String = "",
    val acceptedAt: String? = null,
    val user: AgreementUser? = null,
)

@Serializable
data class AgreementUser(val name: String, val employeeNumber: String? = null)

// ── Teletrabajo NOM-037 ───────────────────────────────────────────────────

@Serializable
data class TeleworkChecklistRef(val kind: String = "INITIAL", val completedAt: String? = null)

@Serializable
data class TeleworkRegistration(
    val id: String,
    val userId: String = "",
    val userName: String? = null,
    val email: String? = null,
    val employeeNumber: String? = null,
    val mode: String = "REMOTO",
    val status: String = "ACTIVE",
    val homeAddress: String? = null,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val consentAcceptedAt: String? = null,
    val notes: String? = null,
    val lastChecklist: TeleworkChecklistRef? = null,
    val nextPeriodicDueAt: String? = null,
)

@Serializable
data class TeleworkChecklist(
    val id: String,
    val registrationId: String = "",
    val userId: String = "",
    val userName: String? = null,
    val kind: String = "INITIAL",
    val answers: Map<String, String> = emptyMap(),
    val completedAt: String = "",
)

@Serializable
data class OutOfHoursContact(
    val id: String = "",
    val userId: String = "",
    val userName: String? = null,
    val contactedAt: String = "",
    val channel: String = "CALL",
    val reason: String = "",
    val notifiedEmployee: Boolean = false,
    val createdAt: String = "",
)

@Serializable
data class TeleworkAdminData(
    val registrations: List<TeleworkRegistration> = emptyList(),
    val policy: TeleworkPolicy = TeleworkPolicy(),
    val checklists: List<TeleworkChecklist> = emptyList(),
    val contacts: List<OutOfHoursContact> = emptyList(),
)

@Serializable
data class TeleworkRegistrationInput(val userId: String, val mode: String = "REMOTO", val homeAddress: String? = null, val notes: String? = null)

@Serializable
data class TeleworkRegistrationUpdate(val mode: String? = null, val status: String? = null, val homeAddress: String? = null, val notes: String? = null, val endedAt: String? = null)

@Serializable
data class OutOfHoursContactInput(val userId: String, val channel: String, val reason: String)

// ── Roles y permisos ──────────────────────────────────────────────────────

@Serializable
data class RoleInfo(
    val key: String,
    val name: String,
    val description: String? = null,
    val module: String? = null,
    val staff: Boolean = false,
    val system: Boolean = false,
    val active: Boolean = true,
    val userCount: Int = 0,
    val sortOrder: Int = 0,
)

@Serializable
data class PermissionInfo(
    val key: String,
    val module: String = "",
    val name: String = "",
    val description: String? = null,
    val scopes: List<PermissionScope> = emptyList(),
    val sensitive: Boolean = false,
    val active: Boolean = true,
    val sortOrder: Int = 0,
)

@Serializable
data class MatrixCell(val role: String, val permission: String, val scope: PermissionScope = PermissionScope.NONE)

@Serializable
data class MatrixChange(val role: String, val permission: String, val scope: PermissionScope)

@Serializable
private data class MatrixUpdate(val changes: List<MatrixChange>)

/** `GET /permissions/admin`: solo lo responde la plataforma (un cliente recibe 403). */
@Serializable
data class RolesAdminData(
    val roles: List<String> = emptyList(),
    val catalog: List<PermissionInfo> = emptyList(),
    val matrix: List<MatrixCell> = emptyList(),
)

@Serializable
data class RolesData(
    val roles: List<RoleInfo> = emptyList(),
    val catalog: List<PermissionInfo> = emptyList(),
    val matrix: Map<String, Map<String, PermissionScope>> = emptyMap(),
    val canAdmin: Boolean = false,
)

// ── Auditoría ─────────────────────────────────────────────────────────────

@Serializable
data class AuditEntry(
    val id: String,
    val action: String,
    val module: String? = null,
    val entityType: String? = null,
    val entityId: String? = null,
    val userId: String? = null,
    val userName: String? = null,
    val ipAddress: String? = null,
    val userAgent: String? = null,
    val createdAt: String,
    val previousState: JsonElement? = null,
    val newState: JsonElement? = null,
    val metadata: JsonElement? = null,
)

@Serializable
data class DirectoryPerson(val id: String, val name: String, val employeeNumber: String? = null, val active: Boolean = true)

/** Filtros de `GET /audit`; `userName` solo se usa para mostrar la persona elegida. */
data class AuditFilters(
    val userId: String? = null,
    val userName: String? = null,
    val q: String? = null,
    val action: String? = null,
    val module: String? = null,
    val start: String? = null,
    val end: String? = null,
) {
    val active: Boolean get() = listOf(userId, q, action, module, start, end).any { !it.isNullOrBlank() }
}

@Serializable
data class RetentionPending(val punches: Int = 0, val accessEvents: Int = 0, val remotePunches: Int = 0)

@Serializable
data class RetentionInfo(val retentionMonths: Int? = null, val cutoff: String? = null, val pending: RetentionPending = RetentionPending())

@Serializable
data class ArchiveResult(
    val tenantId: String = "",
    val retentionMonths: Int = 0,
    val cutoff: String = "",
    val dryRun: Boolean = false,
    val punches: Int = 0,
    val accessEvents: Int = 0,
    val remotePunches: Int = 0,
    val adjustments: Int = 0,
)

class SettingsApi(private val client: HttpClient) {
    suspend fun config(): NomConfig = apiCall { client.get("nom/config") }

    suspend fun saveConfig(body: JsonObject): NomConfig = apiCall { client.put("nom/config") { setBody(body) } }

    suspend fun retention(): RetentionInfo = apiCall { client.get("nom/retention") }

    suspend fun archive(): ArchiveResult = apiCall {
        client.post("nom/retention/archive") { setBody(buildJsonObject { put("dryRun", false) }) }
    }

    suspend fun agreements(): List<DistributionAgreement> = apiCall { client.get("nom/distribution-agreements") }

    suspend fun createAgreement(input: AgreementInput): JsonObject = apiCall { client.post("nom/distribution-agreements") { setBody(input) } }

    suspend fun telework(): List<TeleworkRegistration> = apiCall { client.get("nom/telework/registrations") }

    suspend fun teleworkPolicy(): TeleworkPolicy = apiCall { client.get("nom/telework/policy") }

    suspend fun saveTeleworkPolicy(body: JsonObject): TeleworkPolicy = apiCall { client.put("nom/telework/policy") { setBody(body) } }

    suspend fun teleworkChecklists(): List<TeleworkChecklist> = apiCall { client.get("nom/telework/checklists") }

    suspend fun outOfHoursContacts(): List<OutOfHoursContact> = apiCall { client.get("nom/telework/out-of-hours-contacts") }

    suspend fun registerTelework(input: TeleworkRegistrationInput): TeleworkRegistration = apiCall { client.post("nom/telework/registrations") { setBody(input) } }

    suspend fun updateTelework(id: String, input: TeleworkRegistrationUpdate): TeleworkRegistration =
        apiCall { client.patch("nom/telework/registrations/$id") { setBody(input) } }

    suspend fun registerOutOfHoursContact(input: OutOfHoursContactInput): OutOfHoursContact =
        apiCall { client.post("nom/telework/out-of-hours-contacts") { setBody(input) } }

    /** Directorio para selectores; el API lo limita a quien tiene lectura de RH/reloj. */
    suspend fun people(): List<DirectoryPerson> = apiCall {
        client.get("users/employees") { parameter("includeInactive", "true") }
    }

    suspend fun roles(): List<RoleInfo> = apiCall { client.get("permissions/roles") }

    suspend fun permissionCatalog(): List<PermissionInfo> = apiCall { client.get("permissions/catalog") }

    suspend fun rolesAdmin(): RolesAdminData = apiCall { client.get("permissions/admin") }

    suspend fun saveMatrix(changes: List<MatrixChange>) {
        apiCall<JsonElement> { client.put("permissions/matrix") { setBody(MatrixUpdate(changes)) } }
    }

    suspend fun audit(page: Int = 1, limit: Int = 30, filters: AuditFilters = AuditFilters()): Page<AuditEntry> = apiCall {
        client.get("audit") {
            parameter("page", page)
            parameter("limit", limit)
            filters.userId?.let { parameter("userId", it) }
            filters.q?.takeIf { it.isNotBlank() }?.let { parameter("q", it.trim()) }
            filters.action?.let { parameter("action", it) }
            filters.module?.let { parameter("module", it) }
            filters.start?.let { parameter("start", it) }
            filters.end?.let { parameter("end", it) }
        }
    }
}

// ── Configuración del sistema ─────────────────────────────────────────────

class ConfigViewModel(private val api: SettingsApi) : ListViewModel<NomConfig>() {
    private val _retention = MutableStateFlow<Slot<RetentionInfo>>(Slot.Loading)
    val retention: StateFlow<Slot<RetentionInfo>> = _retention.asStateFlow()

    override suspend fun fetch() = api.config()

    fun loadRetention() {
        viewModelScope.launch {
            _retention.value = try {
                Slot.Ready(api.retention())
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
        }
    }

    fun save(body: JsonObject) = act("Configuración guardada.") { api.saveConfig(body) }

    fun archive() = act("Registros vencidos archivados. No se borró nada.") { api.archive() }
}

// ── Acuerdos de distribución de jornada ───────────────────────────────────

@Serializable
data class AgreementInput(
    val userId: String? = null,
    val scheduleId: String? = null,
    val kind: String,
    val party: String,
    val effectiveFrom: String,
    val effectiveTo: String? = null,
    val evidenceText: String,
)

/** Validación local con las mismas reglas que `DistributionAgreementService.create`. */
fun agreementProblem(input: AgreementInput): String? = when {
    input.userId == null && input.scheduleId == null ->
        if (input.kind == "COLECTIVO") "Elige el horario del convenio." else "Elige a la persona del convenio."
    input.effectiveFrom.isBlank() -> "Elige desde cuándo aplica."
    input.effectiveTo != null && input.effectiveTo < input.effectiveFrom -> "La fecha final no puede ser antes de la inicial."
    input.evidenceText.trim().length < 20 -> "Describe el convenio con al menos 20 caracteres."
    else -> null
}

class AgreementsViewModel(
    private val api: SettingsApi,
    private val people: com.axzydev.checklab.people.PeopleApi,
    private val schedules: com.axzydev.checklab.schedules.SchedulesApi,
) : ListViewModel<List<DistributionAgreement>>() {
    private val _matches = kotlinx.coroutines.flow.MutableStateFlow<List<com.axzydev.checklab.people.Person>>(emptyList())
    val matches: kotlinx.coroutines.flow.StateFlow<List<com.axzydev.checklab.people.Person>> = _matches
    private val _scheduleOptions = kotlinx.coroutines.flow.MutableStateFlow<List<com.axzydev.checklab.schedules.Schedule>>(emptyList())
    val scheduleOptions: kotlinx.coroutines.flow.StateFlow<List<com.axzydev.checklab.schedules.Schedule>> = _scheduleOptions

    override suspend fun fetch() = api.agreements()

    fun search(q: String) {
        if (q.trim().length < 2) {
            _matches.value = emptyList()
            return
        }
        viewModelScope.launch { _matches.value = runCatching { people.people(q, active = true).data.take(6) }.getOrDefault(emptyList()) }
    }

    fun loadSchedules() {
        if (_scheduleOptions.value.isNotEmpty()) return
        viewModelScope.launch { _scheduleOptions.value = runCatching { schedules.list() }.getOrDefault(emptyList()) }
    }

    fun create(input: AgreementInput, onDone: () -> Unit) {
        val problem = agreementProblem(input)
        if (problem != null) {
            _state.update { it.copy(error = problem, notice = null) }
            return
        }
        act("Convenio registrado; queda pendiente de firma.") {
            api.createAgreement(input)
            onDone()
        }
    }
}

// La pantalla de acuerdos y correcciones vive en WorkdayAgreementsScreen.kt.

// ── Teletrabajo (NOM-037) ─────────────────────────────────────────────────

class TeleworkAdminViewModel(private val api: SettingsApi) : ListViewModel<TeleworkAdminData>() {
    private val _people = MutableStateFlow<List<DirectoryPerson>>(emptyList())
    val people: StateFlow<List<DirectoryPerson>> = _people.asStateFlow()

    private val _matches = MutableStateFlow<List<DirectoryPerson>>(emptyList())
    val matches: StateFlow<List<DirectoryPerson>> = _matches.asStateFlow()

    private val _peopleError = MutableStateFlow<String?>(null)
    val peopleError: StateFlow<String?> = _peopleError.asStateFlow()

    override suspend fun fetch(): TeleworkAdminData = coroutineScope {
        val registrations = async { api.telework() }
        val policy = async { api.teleworkPolicy() }
        val checklists = async { api.teleworkChecklists() }
        val contacts = async { api.outOfHoursContacts() }
        TeleworkAdminData(registrations.await(), policy.await(), checklists.await(), contacts.await())
    }

    fun loadPeople() {
        if (_people.value.isNotEmpty()) return
        viewModelScope.launch {
            try {
                _people.value = api.people()
            } catch (e: ApiException) {
                _peopleError.value = e.message
            }
        }
    }

    fun searchPeople(q: String) {
        val clean = q.trim()
        if (clean.length < 2) {
            _matches.value = emptyList()
            return
        }
        _matches.value = _people.value
            .filter { it.name.contains(clean, ignoreCase = true) || it.employeeNumber?.contains(clean) == true }
            .take(6)
    }

    fun savePolicy(body: JsonObject) = act("Política publicada; el personal la verá de nuevo.") { api.saveTeleworkPolicy(body) }

    fun register(userId: String, mode: String, homeAddress: String) = act("Teletrabajo registrado.") {
        api.registerTelework(TeleworkRegistrationInput(userId, mode, homeAddress.trim().ifEmpty { null }))
    }

    fun end(id: String) = act("Baja de teletrabajo registrada; el historial se conserva.") {
        api.updateTelework(id, TeleworkRegistrationUpdate(status = "ENDED"))
    }

    fun registerContact(userId: String, channel: String, reason: String) = act("Comunicación fuera de jornada registrada.") {
        api.registerOutOfHoursContact(OutOfHoursContactInput(userId, channel, reason.trim()))
    }
}

// ── Roles y permisos ──────────────────────────────────────────────────────

private fun List<MatrixCell>.toMatrix(): Map<String, Map<String, PermissionScope>> =
    groupBy { it.role }.mapValues { (_, cells) -> cells.associate { it.permission to it.scope } }

private fun draftKey(role: String, permission: String) = "$role|$permission"

class RolesViewModel(private val api: SettingsApi) : ListViewModel<RolesData>() {
    private val _draft = MutableStateFlow<Map<String, PermissionScope>>(emptyMap())
    val draft: StateFlow<Map<String, PermissionScope>> = _draft.asStateFlow()

    override suspend fun fetch(): RolesData = coroutineScope {
        val roles = async { api.roles() }
        val admin = async { runCatching { api.rolesAdmin() }.getOrNull() }
        val adminData = admin.await()
        if (adminData != null) {
            RolesData(roles.await(), adminData.catalog, adminData.matrix.toMatrix(), canAdmin = true)
        } else {
            RolesData(roles.await(), runCatching { api.permissionCatalog() }.getOrDefault(emptyList()), emptyMap(), canAdmin = false)
        }
    }

    fun scopeOf(data: RolesData, role: String, permission: String): PermissionScope =
        _draft.value[draftKey(role, permission)] ?: data.matrix[role]?.get(permission) ?: PermissionScope.NONE

    fun setScope(role: String, permission: String, scope: PermissionScope) {
        _draft.update { it + (draftKey(role, permission) to scope) }
    }

    fun discard() {
        _draft.value = emptyMap()
    }

    /** Solo viaja al API lo que difiere de lo guardado. */
    fun changes(data: RolesData): List<MatrixChange> = _draft.value.mapNotNull { (key, scope) ->
        val role = key.substringBefore('|')
        val permission = key.substringAfter('|')
        val saved = data.matrix[role]?.get(permission) ?: PermissionScope.NONE
        if (saved == scope) null else MatrixChange(role, permission, scope)
    }

    fun save(data: RolesData) {
        val changed = changes(data)
        if (changed.isEmpty()) return
        act("Permisos actualizados.") {
            api.saveMatrix(changed)
            _draft.value = emptyMap()
        }
    }
}

// ── Auditoría ─────────────────────────────────────────────────────────────

class AuditViewModel(private val api: SettingsApi) : ListViewModel<Page<AuditEntry>>() {
    var page = 1
        private set

    private val _filters = MutableStateFlow(AuditFilters())
    val filters: StateFlow<AuditFilters> = _filters.asStateFlow()

    private val _people = MutableStateFlow<List<DirectoryPerson>>(emptyList())
    val people: StateFlow<List<DirectoryPerson>> = _people.asStateFlow()

    private val _matches = MutableStateFlow<List<DirectoryPerson>>(emptyList())
    val matches: StateFlow<List<DirectoryPerson>> = _matches.asStateFlow()

    private val _detail = MutableStateFlow<AuditEntry?>(null)
    val detail: StateFlow<AuditEntry?> = _detail.asStateFlow()

    override suspend fun fetch() = api.audit(page, AUDIT_PAGE_SIZE, _filters.value)

    fun go(delta: Int) {
        page = (page + delta).coerceAtLeast(1)
        load()
    }

    fun loadPeople() {
        if (_people.value.isNotEmpty()) return
        viewModelScope.launch { _people.value = runCatching { api.people() }.getOrDefault(emptyList()) }
    }

    fun searchPeople(q: String) {
        val clean = q.trim()
        if (clean.length < 2) {
            _matches.value = emptyList()
            return
        }
        _matches.value = _people.value
            .filter { it.name.contains(clean, ignoreCase = true) || it.employeeNumber?.contains(clean) == true }
            .take(6)
    }

    fun pickPerson(person: DirectoryPerson?) {
        _matches.value = emptyList()
        apply(_filters.value.copy(userId = person?.id, userName = person?.name))
    }

    fun setQuery(q: String) = apply(_filters.value.copy(q = q.trim().ifEmpty { null }))

    fun setModule(module: String?) = apply(_filters.value.copy(module = module))

    fun setAction(action: String?) = apply(_filters.value.copy(action = action))

    fun setStart(start: String?) = apply(_filters.value.copy(start = start?.ifBlank { null }))

    fun setEnd(end: String?) = apply(_filters.value.copy(end = end?.ifBlank { null }))

    fun clearFilters() = apply(AuditFilters())

    private fun apply(next: AuditFilters) {
        val start = next.start
        val end = next.end
        if (start != null && end != null && start > end) {
            _state.update { it.copy(error = "La fecha inicial no puede ser posterior a la final.", notice = null) }
            return
        }
        if (next == _filters.value) return
        _filters.value = next
        page = 1
        load()
    }

    fun open(entry: AuditEntry) {
        _detail.value = entry
    }

    fun closeDetail() {
        _detail.value = null
    }
}

const val AUDIT_PAGE_SIZE = 30
