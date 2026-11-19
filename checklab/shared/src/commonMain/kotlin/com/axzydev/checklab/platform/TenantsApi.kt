package com.axzydev.checklab.platform

import com.axzydev.checklab.core.network.apiCall
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Plan contratado tal como lo resume la ficha del cliente (`TenantPlanSchema`). */
@Serializable
data class TenantPlan(
    val id: String,
    val key: String = "",
    val name: String = "",
    val employeeLimit: Int = 0,
    val clockLimit: Int = 0,
    val monthlyPrice: String? = null,
    val active: Boolean = true,
)

/** Límites efectivos: plan + override del cliente (`limitsOf` en `api/src/core/plans`). */
@Serializable
data class TenantLimits(val people: Int? = null, val clocks: Int? = null)

/** Uso actual del cliente: personas activas y relojes dados de alta. */
@Serializable
data class TenantUsage(val activeUsers: Int = 0, val clocks: Int = 0)

/** Cliente de la plataforma (`GET /tenants`, solo ADMIN/SUPPORT). */
@Serializable
data class Tenant(
    val id: String,
    val name: String = "",
    val slug: String = "",
    val status: String = TENANT_ACTIVE,
    val timezone: String = "",
    val planId: String? = null,
    val plan: TenantPlan? = null,
    val employeeLimit: Int? = null,
    val limits: TenantLimits = TenantLimits(),
    val disabledModules: List<String> = emptyList(),
    val punchChannels: List<String> = emptyList(),
    val brandColor: String? = null,
    val logoDataUrl: String? = null,
    val emailFrom: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val usage: TenantUsage = TenantUsage(),
)

data class TenantAdminInput(
    val name: String,
    val username: String,
    val email: String? = null,
    /** Sin contraseña el API genera una provisional y la devuelve una sola vez. */
    val password: String? = null,
)

/** Alta de cliente + su administrador (`TenantCreateDto`). */
data class TenantCreateInput(
    val name: String,
    val slug: String,
    val timezone: String,
    val planId: String? = null,
    val employeeLimit: Int? = null,
    val punchChannels: List<String> = PUNCH_CHANNELS,
    val admin: TenantAdminInput,
)

/** Edición de cliente: solo se manda lo que cambia (`TenantUpdateDto`). */
@Serializable
data class TenantUpdateInput(
    val name: String? = null,
    val slug: String? = null,
    val status: String? = null,
    val timezone: String? = null,
    val planId: String? = null,
    val employeeLimit: Int? = null,
    val disabledModules: List<String>? = null,
    val punchChannels: List<String>? = null,
)

@Serializable
data class TenantCreatedAdmin(val id: String, val username: String)

@Serializable
data class TenantCatalogs(val removalCategories: Int = 0, val documentTypes: Int = 0)

/** Resultado del alta: `temporaryPassword` solo llega cuando la generó el API. */
@Serializable
data class TenantCreated(
    val tenant: Tenant,
    val admin: TenantCreatedAdmin,
    val temporaryPassword: String? = null,
    val welcomeEmail: String? = null,
    val catalogs: TenantCatalogs = TenantCatalogs(),
)

@Serializable
data class TenantPayment(
    val id: String,
    val tenantId: String = "",
    val concept: String = "",
    val period: String = "",
    val amount: Double = 0.0,
    val dueDate: String = "",
    val status: String = PAYMENT_PENDING,
    val paidAt: String? = null,
    val method: String? = null,
    val reference: String? = null,
    val notes: String? = null,
    val createdAt: String = "",
)

@Serializable
data class TenantPaymentSummary(val paid: Double = 0.0, val pending: Double = 0.0)

@Serializable
data class TenantPayments(
    val rows: List<TenantPayment> = emptyList(),
    val summary: TenantPaymentSummary = TenantPaymentSummary(),
)

@Serializable
data class TenantPaymentInput(
    val concept: String,
    val period: String,
    val amount: Double,
    val dueDate: String,
    val notes: String? = null,
)

@Serializable
data class TenantPaymentPatch(
    val status: String? = null,
    val paidAt: String? = null,
    val notes: String? = null,
)

/**
 * Clientes y su cobro (`api/src/modules/tenants`). Todo es solo de plataforma:
 * un usuario de cliente recibe 403 aunque tenga la excepción de permiso.
 */
class TenantsApi(private val client: HttpClient) {
    suspend fun list(): List<Tenant> = apiCall { client.get("tenants") }

    suspend fun get(id: String): Tenant = apiCall { client.get("tenants/$id") }

    suspend fun create(input: TenantCreateInput): TenantCreated = apiCall {
        client.post("tenants") { setBody(tenantCreateBody(input)) }
    }

    suspend fun update(id: String, input: TenantUpdateInput): Tenant = apiCall {
        client.patch("tenants/$id") { setBody(input) }
    }

    /** Deja al cliente sin plan (`planId: null` explícito). */
    suspend fun clearPlan(id: String): Tenant = apiCall {
        client.patch("tenants/$id") { setBody(buildJsonObject { put("planId", JsonNull) }) }
    }

    /** PATCH de datos y marca con cuerpo explícito (`clientDataBody`): el branding vacío viaja como `null`. */
    suspend fun updateData(id: String, body: JsonObject): Tenant = apiCall {
        client.patch("tenants/$id") { setBody(body) }
    }

    suspend fun payments(id: String): TenantPayments = apiCall { client.get("tenants/$id/payments") }

    suspend fun createPayment(id: String, input: TenantPaymentInput): TenantPayment = apiCall {
        client.post("tenants/$id/payments") { setBody(input) }
    }

    suspend fun updatePayment(id: String, paymentId: String, input: TenantPaymentPatch): TenantPayment = apiCall {
        client.patch("tenants/$id/payments/$paymentId") { setBody(input) }
    }

    /** Edita solo las notas de un cargo; en blanco se manda `null` para quitarlas. */
    suspend fun updatePaymentNotes(id: String, paymentId: String, notes: String): TenantPayment = apiCall {
        client.patch("tenants/$id/payments/$paymentId") { setBody(paymentNotesBody(notes)) }
    }

    /** "Entrar como cliente": deja el evento de auditoría `TENANT_IMPERSONATED`. */
    suspend fun impersonate(id: String): Tenant = apiCall { client.post("tenants/$id/impersonate") }
}

/** Cuerpo del alta igual al de la web: plan, límite y correo van explícitos aunque sean nulos. */
internal fun tenantCreateBody(input: TenantCreateInput): JsonObject = buildJsonObject {
    put("name", input.name.trim())
    put("slug", input.slug)
    put("timezone", input.timezone)
    if (input.planId == null) put("planId", JsonNull) else put("planId", input.planId)
    if (input.employeeLimit == null) put("employeeLimit", JsonNull) else put("employeeLimit", input.employeeLimit)
    put("punchChannels", buildJsonArray { input.punchChannels.forEach { add(it) } })
    putJsonObject("admin") {
        put("name", input.admin.name.trim())
        put("username", input.admin.username.trim())
        if (input.admin.email == null) put("email", JsonNull) else put("email", input.admin.email)
        input.admin.password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
    }
}

/** Cuerpo para editar solo las notas de un cargo: en blanco se quita (`notes: null`). */
internal fun paymentNotesBody(notes: String): JsonObject = buildJsonObject {
    val clean = notes.trim()
    if (clean.isEmpty()) put("notes", JsonNull) else put("notes", clean)
}
