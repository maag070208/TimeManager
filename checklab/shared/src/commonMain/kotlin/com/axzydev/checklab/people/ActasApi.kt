package com.axzydev.checklab.people

import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.network.apiCallUnit
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class ActaPerson(
    val id: String,
    val name: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val department: Named? = null,
)

@Serializable
data class ActaReportUser(
    val id: String,
    val name: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val department: Named? = null,
    val subarea: Named? = null,
)

/** Acta administrativa completa (`/hr/disciplinary-reports`). */
@Serializable
data class ActaReport(
    val id: String,
    val reason: String,
    val incidentDate: String,
    val description: String = "",
    val sanction: String? = null,
    val createdAt: String? = null,
    val user: ActaReportUser,
    val createdBy: Named? = null,
)

@Serializable
data class ActaPage(val data: List<ActaReport> = emptyList(), val total: Int = 0)

@Serializable
data class ActaQueryBody(val page: Int, val limit: Int, val filters: JsonObject)

@Serializable
data class CreateActaBody(
    val userId: String,
    val reason: String,
    val incidentDate: String,
    val description: String,
    val sanction: String? = null,
)

/** Actas administrativas: consulta, detalle, alta y baja (mismos endpoints que la web). */
class ActasApi(private val client: HttpClient) {
    suspend fun query(
        q: String = "",
        reason: String? = null,
        fromDate: String? = null,
        toDate: String? = null,
        page: Int = 1,
        limit: Int = 100,
    ): ActaPage {
        val filters = buildJsonObject {
            if (q.isNotBlank()) put("q", q.trim())
            if (!reason.isNullOrBlank()) put("reason", JsonPrimitive(reason))
            if (!fromDate.isNullOrBlank() && !toDate.isNullOrBlank()) {
                put(
                    "incidentDate",
                    JsonArray(listOf(JsonPrimitive("${fromDate}T00:00:00.000Z"), JsonPrimitive("${toDate}T00:00:00.000Z"))),
                )
            }
        }
        return apiCall { client.post("hr/disciplinary-reports/query") { setBody(ActaQueryBody(page, limit, filters)) } }
    }

    suspend fun get(id: String): ActaReport = apiCall { client.get("hr/disciplinary-reports/$id") }

    suspend fun create(body: CreateActaBody): ActaReport =
        apiCall {
            client.post("hr/disciplinary-reports") {
                setBody(
                    body.copy(
                        description = body.description.trim(),
                        sanction = body.sanction?.trim()?.ifBlank { null },
                    ),
                )
            }
        }

    suspend fun remove(id: String) = apiCallUnit { client.delete("hr/disciplinary-reports/$id") }

    /** Directorio para elegir a la persona del acta (`GET /users/employees`). */
    suspend fun people(query: String = ""): List<ActaPerson> =
        apiCall {
            client.get("users/employees") {
                parameter("limit", "25")
                if (query.isNotBlank()) parameter("q", query.trim())
            }
        }
}
