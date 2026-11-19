package com.axzydev.checklab.people

import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.network.apiCallUnit
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Subárea con su estado (`/subareas`), tal como la devuelve el API. */
@Serializable
data class SubareaRow(
    val id: String,
    val departmentId: String,
    val name: String,
    val active: Boolean = true,
    val department: Named? = null,
)

/** Departamento con sus subáreas y el conteo de personas (`/departments`). */
@Serializable
data class DepartmentRow(
    val id: String,
    val name: String,
    val active: Boolean = true,
    val subareas: List<SubareaRow> = emptyList(),
    @SerialName("_count") val count: DepartmentCount? = null,
)

@Serializable
data class DepartmentNameBody(val name: String)

@Serializable
data class DepartmentUpdateBody(val name: String? = null, val active: Boolean? = null)

@Serializable
data class SubareaCreateBody(val departmentId: String, val name: String)

@Serializable
data class SubareaUpdateBody(val name: String? = null, val active: Boolean? = null)

/** CRUD de departamentos y subáreas (`/departments`, `/subareas`). */
class DepartmentsApi(private val client: HttpClient) {
    suspend fun departments(includeInactive: Boolean = true): List<DepartmentRow> =
        apiCall { client.get("departments") { if (includeInactive) parameter("includeInactive", "true") } }

    suspend fun createDepartment(name: String) =
        apiCallUnit { client.post("departments") { setBody(DepartmentNameBody(name.trim())) } }

    suspend fun updateDepartment(id: String, name: String? = null, active: Boolean? = null) =
        apiCallUnit { client.put("departments/$id") { setBody(DepartmentUpdateBody(name?.trim(), active)) } }

    suspend fun removeDepartment(id: String) = apiCallUnit { client.delete("departments/$id") }

    suspend fun subareas(includeInactive: Boolean = true, departmentId: String? = null): List<SubareaRow> =
        apiCall {
            client.get("subareas") {
                if (includeInactive) parameter("includeInactive", "true")
                if (!departmentId.isNullOrBlank()) parameter("departmentId", departmentId)
            }
        }

    suspend fun createSubarea(departmentId: String, name: String) =
        apiCallUnit { client.post("subareas") { setBody(SubareaCreateBody(departmentId, name.trim())) } }

    suspend fun updateSubarea(id: String, name: String? = null, active: Boolean? = null) =
        apiCallUnit { client.put("subareas/$id") { setBody(SubareaUpdateBody(name?.trim(), active)) } }

    suspend fun removeSubarea(id: String) = apiCallUnit { client.delete("subareas/$id") }
}
