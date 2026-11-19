package com.axzydev.checklab.clocks

import com.axzydev.checklab.core.network.apiCall
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * Contrato de `POST /schedules/attendance/time-clock`
 * (`api/src/modules/schedules/services/people-attendance.service.ts` y
 * `web/src/entities/access/model/types.ts`): una fila por persona con cada día
 * del periodo calificado contra su horario.
 */

@Serializable
data class AttendanceDay(
    val date: String,
    /** `ATTENDED` · `LATE` · `ABSENCE` · `REST` · `PENDING` · `NO_INFO`. */
    val status: String,
    val entryAt: String? = null,
    val exitAt: String? = null,
    /** Comida: pausa entre el primer y el segundo tramo del día. */
    val lunchStartAt: String? = null,
    val lunchEndAt: String? = null,
    /** Incluye lo que lleva una entrada abierta (en sitio). */
    val workedMinutes: Int = 0,
    val lateMinutes: Int = 0,
    val onSite: Boolean = false,
    /** `ENTRY_WITHOUT_EXIT` · `EXIT_WITHOUT_ENTRY`. */
    val incident: String? = null,
)

@Serializable
data class AttendanceRow(
    val employeeId: String,
    val employeeName: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val departmentId: String? = null,
    val departmentName: String? = null,
    val active: Boolean = true,
    /** `false` en los números del reloj que aún no se vinculan a una persona. */
    val linked: Boolean = true,
    val days: List<AttendanceDay> = emptyList(),
    val workedMinutes: Int = 0,
    val onSite: Boolean = false,
    val hasRecords: Boolean = false,
    val lateDays: Int = 0,
    val absences: Int = 0,
    val withoutExit: Int = 0,
    val withoutEntry: Int = 0,
)

@Serializable
data class AttendanceRange(
    val start: String = "",
    val end: String = "",
    val timezone: String = "America/Mexico_City",
    val period: String = "WEEK",
    val days: List<String> = emptyList(),
    val today: String = "",
)

/** Totales de todas las personas del filtro (no dependen de la vista ni de la página). */
@Serializable
data class AttendanceSummary(
    val people: Int = 0,
    val withRecords: Int = 0,
    val withoutRecords: Int = 0,
    val onSite: Int = 0,
    val workedMinutes: Int = 0,
    val lateDays: Int = 0,
    val absences: Int = 0,
    val withoutExit: Int = 0,
    val withoutEntry: Int = 0,
    val range: AttendanceRange = AttendanceRange(),
)

@Serializable
data class AttendancePage(
    val data: List<AttendanceRow> = emptyList(),
    val total: Int = 0,
    val summary: AttendanceSummary = AttendanceSummary(),
)

/** Una fila por SESIÓN del periodo (`POST /time-clock/report`, el mismo de la web). */
@Serializable
data class AttendanceSession(
    val id: String = "",
    val employeeId: String = "",
    val date: String = "",
    val entryAt: String? = null,
    val exitAt: String? = null,
    val workedMinutes: Int = 0,
    val incident: String? = null,
)

@Serializable
data class AttendanceSessionsPage(
    val data: List<AttendanceSession> = emptyList(),
    val total: Int = 0,
)

/** Sesión del periodo con nombre y departamento: la fila del CSV (`/time-clock/report/export`). */
@Serializable
data class AttendanceSessionRow(
    val id: String = "",
    val employeeName: String = "",
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val departmentName: String? = null,
    val date: String = "",
    val entryAt: String? = null,
    val exitAt: String? = null,
    val workedMinutes: Int = 0,
    val incident: String? = null,
)

@Serializable
data class AttendanceExport(
    val data: List<AttendanceSessionRow> = emptyList(),
    val total: Int = 0,
    val summary: AttendanceSummary = AttendanceSummary(),
)

@Serializable
data class AttendanceSort(val key: String, val direction: String)

@Serializable
data class AttendanceQuery(
    val page: Int,
    val limit: Int,
    val filters: Map<String, JsonPrimitive> = emptyMap(),
    val sort: AttendanceSort? = null,
)

@Serializable
data class AttendanceDepartment(val id: String, val name: String, val active: Boolean = true)

class AttendanceApi(private val client: HttpClient) {
    /** Una fila por persona con cada día del periodo. */
    suspend fun page(page: Int, limit: Int, filters: Map<String, JsonPrimitive>): AttendancePage =
        apiCall { client.post("schedules/attendance/time-clock") { setBody(AttendanceQuery(page, limit, filters)) } }

    /** Sesiones de una persona en un día (detalle al tocar un día de la rejilla). */
    suspend fun daySessions(date: String, employeeId: String): AttendanceSessionsPage =
        apiCall { client.post("time-clock/report") { setBody(AttendanceQuery(1, 20, attendanceDayFilters(date, employeeId))) } }

    /** Todas las sesiones del periodo, sin paginar: es lo que se exporta. */
    suspend fun export(
        period: String,
        date: String,
        departmentId: String = "",
        query: String = "",
        includeInactive: Boolean = false,
    ): AttendanceExport =
        apiCall {
            client.post("time-clock/report/export") {
                setBody(
                    AttendanceQuery(
                        1,
                        EXPORT_LIMIT,
                        attendanceBarFilters(period, date, departmentId, query, includeInactive),
                        AttendanceSort("entryAt", "desc"),
                    ),
                )
            }
        }

    suspend fun departments(): List<AttendanceDepartment> =
        apiCall { client.get("departments") { parameter("includeInactive", "true") } }
}
