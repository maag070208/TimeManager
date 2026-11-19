package com.axzydev.checklab.clocks

import com.axzydev.checklab.core.network.apiCall
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Contrato completo de `time-clock` para el administrador del cliente
 * (`api/src/modules/time-clock`, `web/src/entities/time-clock`). Incluye el
 * dashboard, los relojes dados de alta, el padrón de personas, la vinculación
 * número↔usuario, el padrón de bajas y la inspección de solo lectura.
 */

// ── Dashboard ───────────────────────────────────────────────────────────────

@Serializable
data class ClockAlert(val code: String, val severity: String = "info", val count: Int = 0)

@Serializable
data class RosterFacts(val suspicious: Boolean = false, val pendingRemovals: Int = 0, val reappeared: Int = 0, val unlinked: Int = 0)

@Serializable
data class ClockPunchRow(
    val occurredAt: String = "",
    val employeeNumber: String = "",
    val name: String = "",
    val method: String = "",
)

@Serializable
data class HourlyPunch(val hour: Int = 0, val count: Int = 0)

/** Reloj del resumen (`GET /time-clock/summary`): estado, alertas y checadas de hoy. */
@Serializable
data class ClockSummaryRow(
    val serial: String = "",
    val name: String = "",
    val countsAttendance: Boolean = true,
    /** `ONLINE` · `NO_RESPONSE` · `PAUSED_CREDENTIALS` · `NOT_READ`. */
    val connection: String = "NOT_READ",
    val lastReadAt: String? = null,
    val lastSyncAt: String? = null,
    val lastSyncOk: Boolean? = null,
    val punchesToday: Int = 0,
    val hourly: List<HourlyPunch> = emptyList(),
    val recentPunches: List<ClockPunchRow> = emptyList(),
    val alerts: List<ClockAlert> = emptyList(),
)

@Serializable
data class ClockSummary(
    val generatedAt: String? = null,
    val timezone: String = "America/Mexico_City",
    val roster: RosterFacts = RosterFacts(),
    val alerts: List<ClockAlert> = emptyList(),
    val clocks: List<ClockSummaryRow> = emptyList(),
)

// ── Relojes dados de alta ───────────────────────────────────────────────────

@Serializable
data class ClockProgress(
    val startedAt: String? = null,
    val readCount: Int = 0,
    val newCount: Int = 0,
    val remaining: Int? = null,
    val total: Int? = null,
)

@Serializable
data class ClockRun(
    val ok: Boolean = false,
    val clockSerial: String? = null,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val readCount: Int = 0,
    val newCount: Int = 0,
    val lastSerialNo: Int? = null,
    val error: String? = null,
)

@Serializable
data class ClockImport(
    val from: String = "",
    val to: String = "",
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val total: Int? = null,
    val readCount: Int = 0,
    val newCount: Int = 0,
    val error: String? = null,
)

@Serializable
data class ClockImportInput(val from: String, val to: String)

/** Un reloj dado de alta y el estado de su sincronización (`/status`). */
@Serializable
data class TimeClockDevice(
    val clockSerial: String = "",
    val name: String = "",
    val url: String = "",
    val countsAttendance: Boolean = true,
    val writeEnabled: Boolean = false,
    /** Usuario efectivo del reloj (la contraseña nunca se devuelve). */
    val username: String? = null,
    val hasCredentials: Boolean = false,
    val apiKeyPrefix: String? = null,
    val model: String? = null,
    val lastSerialNo: Int = 0,
    val syncedAt: String? = null,
    val punches: Int = 0,
    val lastPunch: String? = null,
    val inProgress: ClockProgress? = null,
    val lastRun: ClockRun? = null,
    val pausedByCredentials: Boolean = false,
)

@Serializable
data class TimeClockStatus(
    val configured: Boolean = false,
    val inProgress: ClockProgress? = null,
    val importJob: ClockImport? = null,
    val devices: List<TimeClockDevice> = emptyList(),
)

@Serializable
data class RegisterClockInput(
    val url: String,
    val name: String? = null,
    val countsAttendance: Boolean? = null,
    val username: String? = null,
    val password: String? = null,
)

@Serializable
data class UpdateClockInput(
    val name: String? = null,
    val countsAttendance: Boolean? = null,
    val writeEnabled: Boolean? = null,
    val username: String? = null,
    val password: String? = null,
)

@Serializable
data class RetiredClock(val clockSerial: String = "")

@Serializable
data class ClockApiKey(val clockSerial: String = "", val apiKey: String = "", val prefix: String = "", val createdAt: String = "")

/** Configuración leída en vivo del reloj (`/clocks/:serial/settings`). */
@Serializable
data class ClockConfig(
    val clockSerial: String = "",
    val readAt: String = "",
    val device: ClockConfigDevice = ClockConfigDevice(),
    val hour: ClockConfigHour? = null,
    val people: ClockConfigPeople? = null,
)

@Serializable
data class ClockConfigDevice(
    val name: String? = null,
    val model: String? = null,
    val firmware: String? = null,
    val mac: String? = null,
)

@Serializable
data class ClockConfigHour(
    val localTime: String = "",
    val mode: String? = null,
    val zone: String? = null,
    val driftSeconds: Int = 0,
)

@Serializable
data class ClockConfigPeople(val total: Int = 0, val withFace: Int = 0, val withFingerprint: Int = 0, val withCard: Int = 0)

@Serializable
data class ClockSyncEvent(
    val id: String = "",
    val clockSerial: String = "",
    val trigger: String = "AUTO",
    val ok: Boolean = false,
    val startedAt: String = "",
    val finishedAt: String = "",
    val readCount: Int = 0,
    val newCount: Int = 0,
    val lastSerialNo: Int? = null,
    val error: String? = null,
)

@Serializable
data class ClockSyncSummary(
    val attempts: Int = 0,
    val okCount: Int = 0,
    val failCount: Int = 0,
    val failuresInARow: Int = 0,
    val lastOkAt: String? = null,
    val lastFailAt: String? = null,
    val lastError: String? = null,
)

@Serializable
data class ClockSyncHistory(
    val clockSerial: String = "",
    val events: List<ClockSyncEvent> = emptyList(),
    val summary: ClockSyncSummary = ClockSyncSummary(),
)

// ── Inspección (solo lectura del equipo) ────────────────────────────────────

@Serializable
data class ClockInspectOverview(
    val clock: ClockInspectClock = ClockInspectClock(),
    val device: ClockInspectDevice = ClockInspectDevice(),
    val time: ClockInspectTime = ClockInspectTime(),
    val counts: ClockInspectCounts = ClockInspectCounts(),
)

@Serializable
data class ClockInspectClock(val serialNumber: String = "", val name: String? = null, val url: String = "")

@Serializable
data class ClockInspectDevice(
    val serialNumber: String = "",
    val model: String? = null,
    val deviceName: String? = null,
    val firmwareVersion: String? = null,
    val macAddress: String? = null,
)

@Serializable
data class ClockInspectTime(val localTime: String = "", val timeMode: String? = null, val timeZone: String? = null)

@Serializable
data class ClockInspectCounts(
    val userNumber: Int = 0,
    val bindFaceUserNumber: Int = 0,
    val bindFingerprintUserNumber: Int = 0,
    val bindCardUserNumber: Int = 0,
)

@Serializable
data class ClockInspectUser(val employeeNumber: String = "", val name: String = "")

@Serializable
data class ClockInspectUsers(val total: Int = 0, val shown: Int = 0, val people: List<ClockInspectUser> = emptyList())

@Serializable
data class ClockInspectCard(val cardNo: String = "", val employeeNumber: String = "", val cardType: String? = null)

@Serializable
data class ClockInspectCards(val total: Int = 0, val shown: Int = 0, val cards: List<ClockInspectCard> = emptyList())

@Serializable
data class ClockInspectEvent(
    val serialNo: Int = 0,
    val time: String = "",
    val minor: Int = 0,
    val employeeNumber: String? = null,
    val name: String? = null,
)

@Serializable
data class ClockInspectEvents(val total: Int = 0, val shown: Int = 0, val events: List<ClockInspectEvent> = emptyList())

@Serializable
data class ClockCameraPlayback(val mode: String = "none", val url: String? = null, val reason: String? = null, val rtspPath: String? = null)

@Serializable
data class ClockCamera(
    val inputs: List<JsonElement> = emptyList(),
    val streams: List<JsonElement> = emptyList(),
    val playback: ClockCameraPlayback = ClockCameraPlayback(),
)

// ── Vinculación número del reloj ↔ usuario ──────────────────────────────────

@Serializable
data class ClockUserRef(
    val userId: String = "",
    val name: String = "",
    val employeeNumber: String? = null,
    val active: Boolean = true,
)

@Serializable
data class ClockEmployeeSuggestion(
    val userId: String = "",
    val name: String = "",
    val employeeNumber: String? = null,
    val active: Boolean = true,
    /** `HIGH` = nombre y número coinciden; `MEDIUM` = solo el nombre. */
    val confidence: String = "MEDIUM",
)

@Serializable
data class ClockEmployee(
    val employeeNumber: String = "",
    val name: String = "",
    val punches: Int = 0,
    val lastPunch: String = "",
    val link: ClockUserRef? = null,
    val suggestion: ClockEmployeeSuggestion? = null,
)

@Serializable
data class ClockEmployeesSummary(
    val total: Int = 0,
    val linkedCount: Int = 0,
    val withoutLink: Int = 0,
    val registrationSuggestions: Int = 0,
)

@Serializable
data class ClockEmployeesPage(
    val data: List<ClockEmployee> = emptyList(),
    val total: Int = 0,
    val summary: ClockEmployeesSummary = ClockEmployeesSummary(),
)

@Serializable
data class ClockEmployeesQuery(
    val page: Int,
    val limit: Int,
    val filters: Map<String, JsonPrimitive> = emptyMap(),
)

@Serializable
data class LinkedCount(val linkedCount: Int = 0)

@Serializable
data class LinkEmployeeInput(val userId: String)

/** Usuario del sistema para el selector de vinculación (`GET /users/employees`). */
@Serializable
data class ClockSystemUser(
    val id: String = "",
    val name: String = "",
    val employeeNumber: String? = null,
    val active: Boolean = true,
    val username: String = "",
)

// ── Personas del reloj (CRUD en el equipo) ──────────────────────────────────

@Serializable
data class ClockPerson(
    val employeeNumber: String = "",
    val name: String = "",
    val userId: String? = null,
    val cards: List<String> = emptyList(),
)

@Serializable
data class ClockCardRow(val cardNo: String = "", val employeeNumber: String = "", val cardType: String? = null)

@Serializable
data class ClockPeopleList(
    val people: List<ClockPerson> = emptyList(),
    val cards: List<ClockCardRow> = emptyList(),
)

@Serializable
data class ClockPersonInput(val employeeNumber: String, val name: String, val gender: String = "unknown")

@Serializable
data class ClockPersonNameInput(val name: String)

@Serializable
data class ClockCardInput(val cardNo: String)

@Serializable
data class ClockPersonResult(val employeeNumber: String = "")

@Serializable
data class ClockCardResult(val cardNo: String = "")

@Serializable
data class UnifiedClock(val serial: String = "", val name: String = "", val error: String? = null)

@Serializable
data class UnifiedPerson(val employeeNumber: String = "", val name: String = "", val presentIn: List<String> = emptyList())

@Serializable
data class UnifiedPeople(val clocks: List<UnifiedClock> = emptyList(), val people: List<UnifiedPerson> = emptyList())

// ── Padrón (roster) ─────────────────────────────────────────────────────────

@Serializable
data class RosterPerson(val employeeNumber: String = "", val name: String = "", val clocks: List<String> = emptyList())

@Serializable
data class RosterPendingRemoval(
    val employeeNumber: String = "",
    val userId: String = "",
    val userName: String = "",
    val missingSince: String? = null,
)

@Serializable
data class RosterReappeared(
    val employeeNumber: String = "",
    val userId: String = "",
    val userName: String = "",
    val reappearedAt: String? = null,
)

@Serializable
data class RosterClockResult(val serial: String = "", val ok: Boolean = false, val count: Int = 0, val error: String? = null)

@Serializable
data class RosterRun(
    val id: String = "",
    val trigger: String = "AUTO",
    val startedAt: String = "",
    val finishedAt: String = "",
    val ok: Boolean = false,
    val suspicious: Boolean = false,
    val added: Int = 0,
    val removalPending: Int = 0,
    val cancelled: Int = 0,
    val reappeared: Int = 0,
    val perClock: List<RosterClockResult> = emptyList(),
)

@Serializable
data class TimeClockRoster(
    val lastRun: RosterRun? = null,
    val unlinked: List<RosterPerson> = emptyList(),
    val pendingRemovals: List<RosterPendingRemoval> = emptyList(),
    val reappeared: List<RosterReappeared> = emptyList(),
)

@Serializable
data class RosterRunResult(
    val ok: Boolean = false,
    val suspicious: Boolean = false,
    val added: Int = 0,
    val removalPending: Int = 0,
    val cancelled: Int = 0,
    val reappeared: Int = 0,
    val newCount: Int = 0,
    val perClock: List<RosterClockResult> = emptyList(),
)

@Serializable
data class RosterRemovalInput(val categoryId: String, val reason: String, val notifyUser: Boolean = false)

@Serializable
data class RemovalCategory(val id: String = "", val key: String = "", val name: String = "", val active: Boolean = true)


// ── Biometría del reloj (huellas de la persona) ─────────────────────────────

/** `GET /time-clock/fingerprint-station`: estación de enrolamiento efectiva (sin contraseña). */
@Serializable
data class FingerprintStationInfo(
    val configured: Boolean = false,
    val url: String? = null,
    val username: String? = null,
    val hasPassword: Boolean = false,
    /** `tenant` (override del cliente) · `platform` (central) · `env` · `none`. */
    val source: String = "none",
    val scopeTenantId: String? = null,
)

/** `GET /time-clock/employees/:userId/fingerprint/status`: dedos ocupados en un reloj. */
@Serializable
data class FingerprintStatus(
    val employeeNumber: String = "",
    val fingerIds: List<Int> = emptyList(),
    val fingerprints: Int = 0,
    val max: Int = 10,
)

/** Paso 1: captura con la estación (`POST .../fingerprint/capture`). */
@Serializable
data class FingerprintCaptureInput(val serial: String, val fingerNo: Int)

@Serializable
data class FingerprintCapture(
    val captureId: String = "",
    val fingerNo: Int = 0,
    val quality: Int = 0,
    val minQuality: Int = 60,
    val acceptable: Boolean = false,
)

/** Paso 2: alta de la plantilla capturada en el reloj (`POST .../fingerprint/apply`). */
@Serializable
data class FingerprintApplyInput(val serial: String, val captureId: String)

@Serializable
data class FingerprintApply(
    val applied: Boolean = false,
    val serial: String = "",
    val fingerNo: Int = 0,
    val fingerprints: Int = 0,
)

/** Cliente del API de relojes para el administrador del cliente. */
class TimeClockAdminApi(private val client: HttpClient) {

    // Dashboard
    suspend fun summary(): ClockSummary = apiCall { client.get("time-clock/summary") }
    suspend fun status(): TimeClockStatus = apiCall { client.get("time-clock/status") }
    suspend fun sync(): ClockProgress = apiCall { client.post("time-clock/sync") { setBody(JsonObject(emptyMap())) } }
    /** Importación manual por rango de días (`POST /time-clock/import`); avanza en segundo plano. */
    suspend fun startImport(input: ClockImportInput): ClockImport = apiCall { client.post("time-clock/import") { setBody(input) } }

    // Relojes
    suspend fun register(input: RegisterClockInput): TimeClockDevice =
        apiCall { client.post("time-clock/clocks") { setBody(input) } }
    suspend fun updateClock(serial: String, input: UpdateClockInput): TimeClockDevice =
        apiCall { client.patch("time-clock/clocks/${serial.encoded()}") { setBody(input) } }
    suspend fun retireClock(serial: String): RetiredClock =
        apiCall { client.delete("time-clock/clocks/${serial.encoded()}") }
    suspend fun rotateApiKey(serial: String): ClockApiKey =
        apiCall { client.post("time-clock/clocks/${serial.encoded()}/key") { setBody(JsonObject(emptyMap())) } }
    suspend fun clockSettings(serial: String): ClockConfig =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/settings") }
    suspend fun clockEvents(serial: String, limit: Int = 50): ClockSyncHistory =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/events") { parameter("limit", limit) } }

    // Inspección (solo lectura)
    suspend fun inspectOverview(serial: String): ClockInspectOverview =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/inspect/overview") }
    suspend fun inspectUsers(serial: String): ClockInspectUsers =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/inspect/users") }
    suspend fun inspectCards(serial: String): ClockInspectCards =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/inspect/cards") }
    suspend fun inspectEvents(serial: String, days: Int = 2): ClockInspectEvents =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/inspect/events") { parameter("days", days) } }
    suspend fun inspectCamera(serial: String): ClockCamera =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/inspect/camera") }

    // Vinculación número del reloj ↔ usuario
    suspend fun employees(page: Int, limit: Int, filters: Map<String, JsonPrimitive>): ClockEmployeesPage =
        apiCall { client.post("time-clock/employees/query") { setBody(ClockEmployeesQuery(page, limit, filters)) } }
    suspend fun linkEmployee(employeeNumber: String, userId: String): ClockEmployee =
        apiCall { client.put("time-clock/employees/${employeeNumber.encoded()}") { setBody(LinkEmployeeInput(userId)) } }
    suspend fun unlinkEmployee(employeeNumber: String): ClockPersonResult =
        apiCall { client.delete("time-clock/employees/${employeeNumber.encoded()}") }
    suspend fun linkSuggested(): LinkedCount =
        apiCall { client.post("time-clock/employees/link-suggested") { setBody(JsonObject(emptyMap())) } }
    suspend fun systemUsers(): List<ClockSystemUser> = apiCall { client.get("users/employees") }

    // Personas del reloj
    suspend fun people(serial: String): ClockPeopleList =
        apiCall { client.get("time-clock/clocks/${serial.encoded()}/people") }
    suspend fun createPerson(serial: String, input: ClockPersonInput): ClockPersonResult =
        apiCall { client.post("time-clock/clocks/${serial.encoded()}/people") { setBody(input) } }
    suspend fun renamePerson(serial: String, employeeNumber: String, name: String): ClockPersonResult =
        apiCall {
            client.patch("time-clock/clocks/${serial.encoded()}/people/${employeeNumber.encoded()}") { setBody(ClockPersonNameInput(name)) }
        }
    suspend fun removePerson(serial: String, employeeNumber: String): ClockPersonResult =
        apiCall { client.delete("time-clock/clocks/${serial.encoded()}/people/${employeeNumber.encoded()}") }
    suspend fun addCard(serial: String, employeeNumber: String, cardNo: String): ClockCardResult =
        apiCall {
            client.post("time-clock/clocks/${serial.encoded()}/people/${employeeNumber.encoded()}/cards") { setBody(ClockCardInput(cardNo)) }
        }
    suspend fun removeCard(serial: String, cardNo: String): ClockCardResult =
        apiCall { client.delete("time-clock/clocks/${serial.encoded()}/cards/${cardNo.encoded()}") }
    suspend fun unifiedPeople(): UnifiedPeople = apiCall { client.get("time-clock/people/unified") }

    // Huellas de la persona en el reloj (biometría; capturar/guardar exige `time_clock.write`)
    suspend fun fingerprintStationInfo(): FingerprintStationInfo =
        apiCall { client.get("time-clock/fingerprint-station") }
    suspend fun fingerprintStatus(userId: String, serial: String): FingerprintStatus =
        apiCall { client.get("time-clock/employees/${userId.encoded()}/fingerprint/status") { parameter("serial", serial) } }
    suspend fun fingerprintCapture(userId: String, serial: String, fingerNo: Int): FingerprintCapture =
        apiCall {
            client.post("time-clock/employees/${userId.encoded()}/fingerprint/capture") { setBody(FingerprintCaptureInput(serial, fingerNo)) }
        }
    suspend fun fingerprintApply(userId: String, serial: String, captureId: String): FingerprintApply =
        apiCall {
            client.post("time-clock/employees/${userId.encoded()}/fingerprint/apply") { setBody(FingerprintApplyInput(serial, captureId)) }
        }

    // Padrón
    suspend fun roster(): TimeClockRoster = apiCall { client.get("time-clock/roster") }
    suspend fun runRoster(): RosterRunResult =
        apiCall { client.post("time-clock/roster/run") { setBody(JsonObject(emptyMap())) } }
    suspend fun applyRemoval(employeeNumber: String, input: RosterRemovalInput): ClockPersonResult =
        apiCall { client.post("time-clock/roster/employees/${employeeNumber.encoded()}/removal") { setBody(input) } }
    suspend fun dismissRemoval(employeeNumber: String): ClockPersonResult =
        apiCall { client.post("time-clock/roster/employees/${employeeNumber.encoded()}/dismiss") { setBody(JsonObject(emptyMap())) } }
    suspend fun removalCategories(): List<RemovalCategory> = apiCall { client.get("time-clock/removal-categories") }
}

private fun String.encoded(): String =
    buildString {
        for (char in this@encoded) {
            if (char.isLetterOrDigit() || char in "-._~") append(char) else append('%').append(char.code.toString(16).uppercase().padStart(2, '0'))
        }
    }
