package com.axzydev.checklab.people

import com.axzydev.checklab.core.files.PickedFile
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.network.apiCallUnit
import com.axzydev.checklab.core.network.networkFailure
import com.axzydev.checklab.core.network.throwIfError
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
data class Named(val id: String, val name: String)

/** Catálogo global de RH (géneros, tipos de sangre). */
@Serializable
data class CatalogItem(val id: String, val name: String, val active: Boolean = true)

@Serializable
data class RoleRef(val role: String)

@Serializable
data class EmployeeDiscount(val type: String, val note: String? = null)

/**
 * Persona = cuenta (`GET /users/:id`) + expediente (`GET /hr/:id`). La tabla
 * del personal con `hr.records` devuelve el expediente completo; sin ese
 * permiso solo la cuenta, y los campos de expediente llegan nulos.
 */
@Serializable
data class Person(
    val id: String,
    val username: String,
    val name: String,
    val firstName: String? = null,
    val middleName: String? = null,
    val paternalSurname: String? = null,
    val maternalSurname: String? = null,
    val photoUrl: String? = null,
    val email: String? = null,
    val role: String = "",
    val extraRoles: List<RoleRef> = emptyList(),
    val active: Boolean = true,
    val jobTitle: String? = null,
    val employeeNumber: String? = null,
    val checkinMode: String? = null,
    val department: Named? = null,
    val subarea: Named? = null,
    val gender: CatalogItem? = null,
    val bloodType: CatalogItem? = null,
    val medicalConditions: String? = null,
    val allergies: String? = null,
    val birthDate: String? = null,
    val hireDate: String? = null,
    val rfc: String? = null,
    val curp: String? = null,
    val nss: String? = null,
    val streetAddress: String? = null,
    val neighborhood: String? = null,
    val postalCode: String? = null,
    val city: String? = null,
    val addressState: String? = null,
    val country: String? = null,
    val personalPhone: String? = null,
    val workPhone: String? = null,
    val emergencyContactName: String? = null,
    val emergencyContactPhone: String? = null,
    val emergencyContactRelationship: String? = null,
    val discounts: List<EmployeeDiscount> = emptyList(),
    val deactivatedAt: String? = null,
    val deactivatedBy: Named? = null,
    val deactivationReason: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class Page<T>(val data: List<T> = emptyList(), val total: Int = 0)

@Serializable
data class TableQuery(val page: Int, val limit: Int, val filters: Map<String, JsonPrimitive> = emptyMap())

@Serializable
data class PersonalStats(val total: Int = 0, val active: Int = 0, val inactive: Int = 0, val roles: Map<String, Int> = emptyMap())

/** Rol del catálogo dinámico (`GET /permissions/roles`). */
@Serializable
data class RoleOption(
    val key: String,
    val name: String,
    val description: String? = null,
    val module: String? = null,
    val staff: Boolean = false,
    val system: Boolean = false,
    val active: Boolean = true,
    val sortOrder: Int = 0,
    val userCount: Int = 0,
)

@Serializable
data class AvailabilityBody(val field: String, val value: String, val exceptId: String? = null)

@Serializable
data class Availability(val available: Boolean = false)

@Serializable
data class UserHistoryEntry(
    val id: String,
    val type: String,
    val title: String,
    val detail: String = "",
    val timestamp: String,
    val refId: String? = null,
)

@Serializable
data class PermissionException(
    val scope: String = "NONE",
    val reason: String? = null,
    val expiresAt: String? = null,
    val grantedById: String? = null,
)

@Serializable
data class UserPermission(
    val permission: String,
    val module: String,
    val name: String,
    val scopes: List<String> = emptyList(),
    val sensitive: Boolean = false,
    val roleScope: String = "NONE",
    val effective: String = "NONE",
    val exception: PermissionException? = null,
)

@Serializable
data class SetPermissionBody(val scope: String, val reason: String? = null, val expiresAt: String? = null)

@Serializable
data class DocumentType(
    val id: String,
    val name: String,
    val active: Boolean = true,
    val required: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: String? = null,
)

@Serializable
data class EmployeeDocument(
    val id: String,
    val documentTypeId: String,
    val documentType: Named? = null,
    val originalName: String,
    val mimeType: String = "",
    val sizeBytes: Long = 0,
    val url: String = "",
    val uploadedById: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class OverviewEmployee(
    val id: String,
    val name: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val department: String? = null,
    val active: Boolean = true,
)

@Serializable
data class OverviewSummary(
    val documents: Int = 0,
    val missingRequiredDocuments: Int = 0,
    val punchesLast30Days: Int = 0,
    val disciplinaryReportsLastYear: Int = 0,
)

@Serializable
data class OverviewSchedule(val id: String, val name: String, val validFrom: String? = null)

@Serializable
data class OverviewDocument(val id: String, val name: String, val type: String? = null, val uploadedAt: String? = null)

@Serializable
data class OverviewPunch(
    val id: String,
    val occurredAt: String,
    val method: String? = null,
    val clock: String? = null,
    val source: String? = null,
)

@Serializable
data class EmployeeOverview(
    val employee: OverviewEmployee,
    val summary: OverviewSummary = OverviewSummary(),
    val schedule: OverviewSchedule? = null,
    val documents: List<OverviewDocument> = emptyList(),
    val punches: List<OverviewPunch> = emptyList(),
)

@Serializable
data class PunchLocation(
    val latitude: Double,
    val longitude: Double,
    val gpsAccuracyMeters: Double? = null,
)

@Serializable
data class PunchAdjustment(
    val id: String,
    val status: String,
    val reason: String = "",
    val proposedAt: String? = null,
    val decisionNote: String? = null,
    val createdAt: String,
    val decidedAt: String? = null,
)

@Serializable
data class PunchHistoryEntry(
    val id: String,
    val occurredAt: String,
    val source: String = "CLOCK",
    val type: String? = null,
    val method: String? = null,
    val clock: String? = null,
    val workMode: String? = null,
    val location: PunchLocation? = null,
    val clientReportedAt: String? = null,
    val note: String? = null,
    val receivedAt: String = "",
    val adjustments: List<PunchAdjustment> = emptyList(),
)

@Serializable
data class PunchRange(val from: String, val to: String, val timezone: String = "")

@Serializable
data class PunchHistory(val range: PunchRange? = null, val punches: List<PunchHistoryEntry> = emptyList())

@Serializable
data class PunchHistoryQuery(val from: String, val to: String)

/** Documento del catálogo con lo entregado, tal como llega en el tablero de expedientes. */
@Serializable
data class RecordDocument(val id: String, val name: String, val delivered: Boolean = false)

/** Estado del expediente de una persona (`GET /dashboard/hr-records`). */
@Serializable
data class RecordRow(
    val userId: String,
    val name: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val departmentId: String? = null,
    val departmentName: String? = null,
    val missingRequired: List<Named> = emptyList(),
    val missingDocuments: List<Named> = emptyList(),
    val missingFields: List<String> = emptyList(),
    val requiredDocuments: List<RecordDocument> = emptyList(),
    val otherDocuments: List<RecordDocument> = emptyList(),
    val filledFields: List<String> = emptyList(),
)

@Serializable
data class RecordsSummary(
    val employees: Int = 0,
    val complete: Int = 0,
    val missingRequired: Int = 0,
    val missingDocuments: Int = 0,
    val missingFields: Int = 0,
)

@Serializable
data class HrRecords(val summary: RecordsSummary = RecordsSummary(), val rows: List<RecordRow> = emptyList())

@Serializable
data class NotifyMissingBody(val userIds: List<String>)

@Serializable
data class NotifyMissingResult(val notified: Int = 0, val emailed: Int = 0, val skipped: Int = 0)

/** Persona a de alta/reasignación: la cuenta `POST /users`. */
@Serializable
data class CreatePerson(
    val username: String,
    val password: String,
    val name: String,
    val middleName: String? = null,
    val paternalSurname: String? = null,
    val maternalSurname: String? = null,
    val email: String? = null,
    val jobTitle: String? = null,
    val employeeNumber: String? = null,
    val departmentId: String? = null,
    val subareaId: String? = null,
    val role: String? = null,
    val roles: List<String>? = null,
)

/** `PUT /users/:id`: el usuario no se puede cambiar (el DTO del API no lo acepta). */
@Serializable
data class UpdateUser(
    val role: String? = null,
    val roles: List<String>? = null,
)

@Serializable
data class PasswordBody(val password: String)

/** `PATCH /hr/:id/profile`: se manda el formulario completo, con `null` para limpiar. */
@Serializable
data class ProfileUpdate(
    val name: String,
    val middleName: String?,
    val paternalSurname: String?,
    val maternalSurname: String?,
    val email: String?,
    val employeeNumber: String?,
    val jobTitle: String?,
    val checkinMode: String?,
    val departmentId: String?,
    val subareaId: String?,
    val genderId: String?,
    val bloodTypeId: String?,
    val medicalConditions: String?,
    val allergies: String?,
    val birthDate: String?,
    val hireDate: String?,
    val rfc: String?,
    val curp: String?,
    val nss: String?,
    val streetAddress: String?,
    val neighborhood: String?,
    val postalCode: String?,
    val city: String?,
    val addressState: String?,
    val country: String?,
    val personalPhone: String?,
    val workPhone: String?,
    val emergencyContactName: String?,
    val emergencyContactPhone: String?,
    val emergencyContactRelationship: String?,
)

@Serializable
data class DiscountsBody(val discounts: List<EmployeeDiscount>)

@Serializable
data class DeactivateBody(val reason: String, val notifyUser: Boolean)

/** Respuesta de `POST /hr/:id/photo` (ruta firmada de la foto nueva). */
@Serializable
data class PhotoUpload(val photoUrl: String? = null)

/** Número de resultados de la carga masiva, con el formato que devuelve la web. */
@Serializable
data class ImportResult(
    val created: Int = 0,
    val skipped: List<SkippedRow> = emptyList(),
)

@Serializable
data class SkippedRow(val row: Int, val username: String, val reason: String)

private val ExplicitJson = kotlinx.serialization.json.Json { explicitNulls = true }

class PeopleApi(private val client: HttpClient) {
    /** Tabla de personal: `hr/query` con expediente, `users/query` sin él (mismos filtros). */
    suspend fun people(
        name: String,
        active: Boolean?,
        page: Int = 1,
        limit: Int = 50,
        departmentId: String? = null,
        records: Boolean = false,
    ): Page<Person> {
        val filters = buildMap {
            if (name.isNotBlank()) put("name", JsonPrimitive(name.trim()))
            if (active != null) put("active", JsonPrimitive(active))
            if (!departmentId.isNullOrBlank()) put("departmentId", JsonPrimitive(departmentId))
        }
        val path = if (records) "hr/query" else "users/query"
        return apiCall { client.post(path) { setBody(TableQuery(page, limit, filters)) } }
    }

    suspend fun stats(): PersonalStats = apiCall { client.get("hr/stats") }

    suspend fun person(id: String): Person = apiCall { client.get("users/$id") }

    suspend fun profile(id: String): Person = apiCall { client.get("hr/$id") }

    suspend fun overview(id: String): EmployeeOverview = apiCall { client.get("hr/$id/overview") }

    suspend fun punches(id: String, from: String, to: String): PunchHistory =
        apiCall { client.get("hr/$id/punches") { parameter("from", from); parameter("to", to) } }

    suspend fun history(id: String): List<UserHistoryEntry> = apiCall { client.get("users/$id/history") }

    suspend fun availability(field: String, value: String, exceptId: String? = null): Availability =
        apiCall { client.post("users/availability") { setBody(AvailabilityBody(field, value, exceptId)) } }

    /** Devuelve la cuenta creada; el contrato de la app no depende de sus campos. */
    suspend fun create(person: CreatePerson): JsonObject = apiCall { client.post("users") { setBody(person) } }

    suspend fun updateUser(id: String, update: UpdateUser): Person = apiCall { client.put("users/$id") { setBody(update) } }

    suspend fun changePassword(id: String, password: String) =
        apiCallUnit { client.put("users/$id/password") { setBody(PasswordBody(password)) } }

    suspend fun deactivate(id: String, reason: String): JsonObject =
        apiCall { client.patch("users/$id/deactivate") { setBody(DeactivateBody(reason, true)) } }

    suspend fun reactivate(id: String): JsonObject =
        apiCall { client.patch("users/$id/reactivate") { setBody(JsonObject(emptyMap())) } }

    suspend fun deleteUser(id: String, force: Boolean = false): JsonObject =
        apiCall { client.delete("users/$id") { if (force) parameter("force", "true") } }

    /**
     * El expediente se manda completo y con `null` explícito en lo que se vació:
     * con el JSON de la app (sin nulos) los campos no se limpiarían nunca.
     */
    suspend fun updateProfile(id: String, input: ProfileUpdate): Person =
        apiCall { client.patch("hr/$id/profile") { setBody(ExplicitJson.encodeToJsonElement(input)) } }

    suspend fun setDiscounts(id: String, discounts: List<EmployeeDiscount>): Person =
        apiCall { client.put("hr/$id/discounts") { setBody(DiscountsBody(discounts)) } }

    suspend fun documents(id: String): List<EmployeeDocument> = apiCall { client.get("hr/$id/documents") }

    suspend fun removeDocument(id: String, docId: String): JsonObject =
        apiCall { client.delete("hr/$id/documents/$docId") }

    suspend fun documentTypes(): List<DocumentType> = apiCall { client.get("hr/catalogs/document-types") }

    suspend fun genders(): List<CatalogItem> = apiCall { client.get("hr/catalogs/genders") }

    suspend fun bloodTypes(): List<CatalogItem> = apiCall { client.get("hr/catalogs/blood-types") }

    suspend fun roles(): List<RoleOption> = apiCall { client.get("permissions/roles") }

    suspend fun permissions(id: String): List<UserPermission> = apiCall { client.get("users/$id/permissions") }

    suspend fun setPermission(id: String, permission: String, body: SetPermissionBody): List<UserPermission> =
        apiCall { client.put("users/$id/permissions/$permission") { setBody(body) } }

    suspend fun removePermission(id: String, permission: String): List<UserPermission> =
        apiCall { client.delete("users/$id/permissions/$permission") }

    suspend fun records(): HrRecords = apiCall { client.get("dashboard/hr-records") }

    suspend fun notifyMissingRecords(id: String): JsonObject =
        apiCall { client.post("hr/$id/notify-missing-records") { setBody(JsonObject(emptyMap())) } }

    suspend fun notifyMissingRecordsBulk(userIds: List<String>): NotifyMissingResult =
        apiCall { client.post("hr/notify-missing-records") { setBody(NotifyMissingBody(userIds)) } }

    /** Foto del expediente: la ruta trae su credencial firmada, así que no necesita sesión. */
    suspend fun photo(relativeUrl: String): ByteArray {
        val response = try {
            client.get(relativeUrl.removePrefix("/"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw networkFailure(e)
        }
        response.throwIfError()
        return try {
            response.bodyAsBytes()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(
                response.status.value,
                ApiException.UNEXPECTED_RESPONSE,
                com.axzydev.checklab.core.network.SupportCode.message(com.axzydev.checklab.core.network.SupportCode.UNEXPECTED),
                com.axzydev.checklab.core.network.SupportCode.UNEXPECTED,
            )
        }
    }

    /** Importación masiva real: `POST /users/import` (multipart, campo `file`). */
    suspend fun importUsers(file: PickedFile): ImportResult = apiCall {
        client.post("users/import") { setBody(fileBody("file", file)) }
    }

    /** Foto del expediente: `POST /hr/:id/photo` (multipart, campo `file`). */
    suspend fun uploadPhoto(id: String, file: PickedFile): PhotoUpload = apiCall {
        client.post("hr/$id/photo") { setBody(fileBody("file", file)) }
    }

    /** Documento del expediente: `POST /hr/:id/documents` (multipart: `file` + `documentTypeId`). */
    suspend fun uploadDocument(id: String, documentTypeId: String, file: PickedFile): EmployeeDocument = apiCall {
        client.post("hr/$id/documents") {
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("documentTypeId", documentTypeId)
                        append("file", file.bytes, fileHeaders(file))
                    },
                ),
            )
        }
    }

    private fun fileBody(field: String, file: PickedFile): MultiPartFormDataContent =
        MultiPartFormDataContent(formData { append(field, file.bytes, fileHeaders(file)) })

    private fun fileHeaders(file: PickedFile): Headers = Headers.build {
        append(HttpHeaders.ContentType, file.mime.ifBlank { "application/octet-stream" })
        append(HttpHeaders.ContentDisposition, "filename=\"${file.name.replace("\"", "")}\"")
    }

    suspend fun departments(): List<Department> = apiCall { client.get("departments") }

    suspend fun actas(q: String): Page<Acta> {
        val filters = if (q.isBlank()) emptyMap() else mapOf("q" to JsonPrimitive(q.trim()))
        return apiCall { client.post("hr/disciplinary-reports/query") { setBody(TableQuery(1, 50, filters)) } }
    }
}

@Serializable
data class Department(
    val id: String,
    val name: String,
    val active: Boolean = true,
    val subareas: List<Named> = emptyList(),
    @SerialName("_count") val count: DepartmentCount? = null,
)

@Serializable
data class DepartmentCount(val users: Int = 0)

@Serializable
data class ActaUser(val id: String, val name: String, val employeeNumber: String? = null, val department: Named? = null)

@Serializable
data class Acta(
    val id: String,
    val reason: String,
    val incidentDate: String,
    val description: String? = null,
    val sanction: String? = null,
    val user: ActaUser? = null,
    val createdBy: Named? = null,
)

val ACTA_REASONS = mapOf(
    "ABSENCE" to "Inasistencia",
    "TARDINESS" to "Retardo",
    "INTOXICATION" to "Estado de ebriedad",
    "MISCONDUCT" to "Conducta inapropiada",
    "NONCOMPLIANCE" to "Incumplimiento de funciones",
    "OTHER" to "Otro",
)
