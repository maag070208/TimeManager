package com.axzydev.checklab.catalogs

import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.network.apiCallUnit
import com.axzydev.checklab.people.DepartmentNameBody
import com.axzydev.checklab.people.DepartmentRow
import com.axzydev.checklab.people.DepartmentUpdateBody
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable

/** Tipo de permiso/vacaciones (`/nom/leave/types`). */
@Serializable
data class LeaveTypeRow(
    val id: String,
    val key: String = "",
    val name: String,
    val kind: String = "OTHER",
    val paid: Boolean = false,
    val active: Boolean = true,
)

/** Tipo de documento del expediente (`/hr/catalogs/document-types`). */
@Serializable
data class DocumentTypeRow(
    val id: String,
    val name: String,
    val active: Boolean = true,
    val required: Boolean = false,
    val sortOrder: Int = 0,
)

/** Catálogo global de RH: géneros y tipos de sangre (`/hr/catalogs/...`). */
@Serializable
data class CatalogKindRow(val id: String, val name: String, val active: Boolean = true)

@Serializable
data class CatalogNameBody(val name: String)

@Serializable
data class LeaveTypeCreateBody(val key: String, val name: String, val kind: String, val paid: Boolean)

@Serializable
data class LeaveTypeUpdateBody(val name: String? = null, val paid: Boolean? = null, val active: Boolean? = null)

@Serializable
data class DocumentTypeUpdateBody(val name: String? = null, val active: Boolean? = null, val required: Boolean? = null)

@Serializable
data class KindUpdateBody(val name: String? = null, val active: Boolean? = null)

/**
 * Catálogos del cliente: tipos de permiso, tipos de documento, departamentos,
 * géneros y tipos de sangre. Puestos de nómina van por `PayrollApi` porque
 * pertenecen al módulo de pre-nómina.
 */
class CatalogsApi(private val client: HttpClient) {
    suspend fun leaveTypes(includeInactive: Boolean = true): List<LeaveTypeRow> =
        apiCall { client.get("nom/leave/types") { if (includeInactive) parameter("includeInactive", "true") } }

    suspend fun createLeaveType(key: String, name: String, paid: Boolean) =
        apiCallUnit { client.post("nom/leave/types") { setBody(LeaveTypeCreateBody(leaveKeyOf(key), name.trim(), "OTHER", paid)) } }

    suspend fun updateLeaveType(id: String, name: String? = null, paid: Boolean? = null, active: Boolean? = null) =
        apiCallUnit { client.patch("nom/leave/types/$id") { setBody(LeaveTypeUpdateBody(name?.trim(), paid, active)) } }

    suspend fun deleteLeaveType(id: String) = apiCallUnit { client.delete("nom/leave/types/$id") }

    suspend fun documentTypes(includeInactive: Boolean = true): List<DocumentTypeRow> =
        apiCall { client.get("hr/catalogs/document-types") { if (includeInactive) parameter("includeInactive", "true") } }

    suspend fun createDocumentType(name: String) =
        apiCallUnit { client.post("hr/catalogs/document-types") { setBody(CatalogNameBody(name.trim())) } }

    suspend fun updateDocumentType(
        id: String,
        name: String? = null,
        active: Boolean? = null,
        required: Boolean? = null,
    ) =
        apiCallUnit { client.patch("hr/catalogs/document-types/$id") { setBody(DocumentTypeUpdateBody(name?.trim(), active, required)) } }

    suspend fun deleteDocumentType(id: String) = apiCallUnit { client.delete("hr/catalogs/document-types/$id") }

    suspend fun genders(includeInactive: Boolean = true): List<CatalogKindRow> =
        apiCall { client.get("hr/catalogs/genders") { if (includeInactive) parameter("includeInactive", "true") } }

    suspend fun createGender(name: String) =
        apiCallUnit { client.post("hr/catalogs/genders") { setBody(CatalogNameBody(name.trim())) } }

    suspend fun updateGender(id: String, name: String? = null, active: Boolean? = null) =
        apiCallUnit { client.patch("hr/catalogs/genders/$id") { setBody(KindUpdateBody(name?.trim(), active)) } }

    suspend fun deleteGender(id: String) = apiCallUnit { client.delete("hr/catalogs/genders/$id") }

    suspend fun bloodTypes(includeInactive: Boolean = true): List<CatalogKindRow> =
        apiCall { client.get("hr/catalogs/blood-types") { if (includeInactive) parameter("includeInactive", "true") } }

    suspend fun createBloodType(name: String) =
        apiCallUnit { client.post("hr/catalogs/blood-types") { setBody(CatalogNameBody(name.trim())) } }

    suspend fun updateBloodType(id: String, name: String? = null, active: Boolean? = null) =
        apiCallUnit { client.patch("hr/catalogs/blood-types/$id") { setBody(KindUpdateBody(name?.trim(), active)) } }

    suspend fun deleteBloodType(id: String) = apiCallUnit { client.delete("hr/catalogs/blood-types/$id") }

    suspend fun departments(includeInactive: Boolean = true): List<DepartmentRow> =
        apiCall { client.get("departments") { if (includeInactive) parameter("includeInactive", "true") } }

    suspend fun createDepartment(name: String) =
        apiCallUnit { client.post("departments") { setBody(DepartmentNameBody(name.trim())) } }

    suspend fun updateDepartment(id: String, name: String? = null, active: Boolean? = null) =
        apiCallUnit { client.put("departments/$id") { setBody(DepartmentUpdateBody(name?.trim(), active)) } }

    suspend fun removeDepartment(id: String) = apiCallUnit { client.delete("departments/$id") }
}
