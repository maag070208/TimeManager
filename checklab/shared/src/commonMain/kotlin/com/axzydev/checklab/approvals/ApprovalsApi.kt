package com.axzydev.checklab.approvals

import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.network.apiCallUnit
import com.axzydev.checklab.nom.DecideLeave
import com.axzydev.checklab.nom.LeaveRequestRow
import com.axzydev.checklab.people.Named
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// ── Notificaciones ────────────────────────────────────────────────────────

@Serializable
data class Notification(
    val id: String,
    val type: String,
    val title: String,
    val detail: String? = null,
    val read: Boolean = false,
    val createdAt: String,
)

@Serializable
data class NotificationPage(val data: List<Notification> = emptyList(), val total: Int = 0)

@Serializable
data class UnreadCount(val count: Int = 0)

// ── Tiempo extra por día (`/overtime`) ────────────────────────────────────

@Serializable
data class OvertimeDay(
    val userId: String,
    val employeeName: String,
    val employeeNumber: String? = null,
    val departmentId: String? = null,
    val departmentName: String? = null,
    val active: Boolean = true,
    val date: String,
    val extraMin: Int = 0,
    val workedMin: Int = 0,
    val scheduledMin: Int = 0,
    val scheduleName: String? = null,
    val shift: String? = null,
    val restDay: Boolean = false,
    val withoutSchedule: Boolean = false,
    val exitAt: String? = null,
    val status: String,
    val approvedExtraMin: Int = 0,
    val note: String? = null,
    val decidedById: String? = null,
    val decidedByName: String? = null,
    val decidedAt: String? = null,
)

@Serializable
data class OvertimeDepartmentMinutes(
    val departmentId: String? = null,
    val departmentName: String? = null,
    val minutes: Int = 0,
)

@Serializable
data class OvertimeRange(
    val start: String = "",
    val end: String = "",
    val timezone: String = "",
    val period: String = "WEEK",
)

@Serializable
data class OvertimeSummary(
    val totalDays: Int = 0,
    val pendingDays: Int = 0,
    val approvedDays: Int = 0,
    val rejectedDays: Int = 0,
    val pendingMinutes: Int = 0,
    val approvedMinutes: Int = 0,
    val rejectedMinutes: Int = 0,
    val peopleWithPending: Int = 0,
    val byDepartment: List<OvertimeDepartmentMinutes> = emptyList(),
    val range: OvertimeRange = OvertimeRange(),
)

@Serializable
data class OvertimePage(
    val data: List<OvertimeDay> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val totalPages: Int = 1,
    val limit: Int = 50,
    val summary: OvertimeSummary = OvertimeSummary(),
)

@Serializable
data class OvertimeQuery(val page: Int, val limit: Int, val filters: Map<String, JsonPrimitive>)

@Serializable
data class OvertimeItem(val userId: String, val date: String)

@Serializable
data class OvertimeDecide(val filters: Map<String, JsonPrimitive>, val items: List<OvertimeItem>, val status: String, val note: String? = null)

@Serializable
data class OvertimeDecideResult(val updated: Int = 0, val skipped: Int = 0)

// ── Constancia semanal de horas extra (`/nom/overtime/weekly`) ────────────

@Serializable
data class WeeklyOvertimeUser(val name: String, val employeeNumber: String? = null)

/** Snapshot legal por persona y semana que congela la aprobación de RH (F1). */
@Serializable
data class WeeklyOvertimeRow(
    val id: String,
    val userId: String,
    val weekStart: String,
    val year: Int = 0,
    val ordinaryMin: Int = 0,
    val otDoubleMin: Int = 0,
    val otTripleMin: Int = 0,
    val otIllegalMin: Int = 0,
    val restDayWorkedMin: Int = 0,
    val holidayWorkedMin: Int = 0,
    val sundayWorked: Boolean = false,
    val minor: Boolean = false,
    val violations: List<String> = emptyList(),
    val engineVersion: String = "",
    val status: String = "DRAFT",
    val user: WeeklyOvertimeUser? = null,
)

class ApprovalsApi(private val client: HttpClient) {
    suspend fun notifications(unreadOnly: Boolean = false): NotificationPage =
        apiCall { client.get("notifications") { if (unreadOnly) parameter("unread", "true") } }
    suspend fun unreadCount(): Int = apiCall<UnreadCount> { client.get("notifications/unread-count") }.count
    suspend fun markRead(id: String) = apiCallUnit { client.post("notifications/$id/read") { setBody(JsonObject(emptyMap())) } }
    suspend fun markAllRead() = apiCallUnit { client.post("notifications/read-all") { setBody(JsonObject(emptyMap())) } }
    suspend fun deleteNotification(id: String) = apiCallUnit { client.delete("notifications/$id") }

    /** Días de tiempo extra del periodo que contiene `date`, filtrados por estado y persona. */
    suspend fun overtime(
        date: String,
        status: String,
        page: Int = 1,
        period: String = "WEEK",
        query: String = "",
        departmentId: String = "",
        limit: Int = 50,
    ): OvertimePage =
        apiCall {
            client.post("overtime/query") {
                setBody(OvertimeQuery(page, limit, filters(date, period, query, departmentId) + ("status" to JsonPrimitive(status))))
            }
        }

    suspend fun decideOvertime(
        date: String,
        items: List<OvertimeItem>,
        approve: Boolean,
        note: String?,
        period: String = "WEEK",
        query: String = "",
        departmentId: String = "",
    ): OvertimeDecideResult =
        apiCall {
            client.post("overtime/approvals") {
                setBody(OvertimeDecide(filters(date, period, query, departmentId), items, if (approve) "APPROVED" else "REJECTED", note?.trim()?.takeIf { it.isNotBlank() }))
            }
        }

    /** Snapshot semanal legal por persona (lo calcula el API al consultar). */
    suspend fun weeklyOvertime(date: String): List<WeeklyOvertimeRow> =
        apiCall { client.get("nom/overtime/weekly") { parameter("date", date) } }

    /** Congela la constancia semanal (aprobación de RH). */
    suspend fun confirmWeeklyOvertime(id: String): WeeklyOvertimeRow =
        apiCall { client.post("nom/overtime/weekly/$id/confirm") { setBody(JsonObject(emptyMap())) } }

    suspend fun departments(): List<Named> = apiCall { client.get("departments") }

    suspend fun leaveRequests(status: String?): List<LeaveRequestRow> =
        apiCall { client.get("nom/leave/requests") { status?.let { parameter("status", it) } } }

    suspend fun decideLeave(id: String, approve: Boolean, note: String?): LeaveRequestRow =
        apiCall { client.post("nom/leave/requests/$id/decide") { setBody(DecideLeave(approve, note?.trim()?.takeIf { it.isNotBlank() })) } }

    private fun filters(date: String, period: String, query: String, departmentId: String) = buildMap {
        put("period", JsonPrimitive(period))
        put("date", JsonPrimitive(date))
        if (query.isNotBlank()) put("q", JsonPrimitive(query.trim()))
        if (departmentId.isNotBlank()) put("departmentId", JsonPrimitive(departmentId))
    }
}

/** El rechazo exige motivo: el API lo guarda y la NOM pide la razón de la decisión. */
fun rejectionReady(note: String): Boolean = note.isBlank().not()
