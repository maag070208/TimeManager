package com.axzydev.checklab.platform

import com.axzydev.checklab.core.network.apiCall
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Plan del catálogo del SaaS (`api/src/modules/plans/models/dto/plan.dto.ts`).
 * El precio es de lista: el cobro va por fuera (`docs/modules/plans.md`).
 */
@Serializable
data class Plan(
    val id: String,
    val key: String = "",
    val name: String = "",
    val employeeLimit: Int = 0,
    val clockLimit: Int = 0,
    /** Precio mensual de lista; `null` = por definir. */
    val monthlyPrice: String? = null,
    val active: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: String = "",
    val updatedAt: String = "",
)

/** Alta de plan: la clave la deriva el API del nombre cuando no se manda. */
data class PlanCreateInput(
    val name: String,
    val employeeLimit: Int,
    val clockLimit: Int,
    val monthlyPrice: Double? = null,
    val key: String? = null,
    val sortOrder: Int? = null,
)

/** Edición de plan; solo se manda lo que cambia. */
data class PlanUpdateInput(
    val name: String? = null,
    val employeeLimit: Int? = null,
    val clockLimit: Int? = null,
    val monthlyPrice: Double? = null,
    /** Manda `monthlyPrice: null` para dejar el precio «por definir». */
    val clearMonthlyPrice: Boolean = false,
    val sortOrder: Int? = null,
    val active: Boolean? = null,
)

/**
 * Catálogo de planes; solo el equipo de CheckLab (`plans.view` / `plans.manage`).
 * La baja es lógica: los clientes que tienen el plan lo conservan.
 */
class PlansApi(private val client: HttpClient) {
    suspend fun list(includeInactive: Boolean = false): List<Plan> = apiCall {
        client.get("plans") { if (includeInactive) parameter("includeInactive", true) }
    }

    suspend fun get(id: String): Plan = apiCall { client.get("plans/$id") }

    suspend fun create(input: PlanCreateInput): Plan = apiCall { client.post("plans") { setBody(planCreateBody(input)) } }

    suspend fun update(id: String, input: PlanUpdateInput): Plan = apiCall { client.patch("plans/$id") { setBody(planUpdateBody(input)) } }

    /** Baja lógica (`active = false`). */
    suspend fun deactivate(id: String): Plan = apiCall { client.delete("plans/$id") }
}

/** Cuerpo del alta igual al de la web: el precio va explícito aunque quede «por definir». */
internal fun planCreateBody(input: PlanCreateInput): JsonObject = buildJsonObject {
    input.key?.trim()?.takeIf { it.isNotEmpty() }?.let { put("key", it) }
    put("name", input.name.trim())
    put("employeeLimit", input.employeeLimit)
    put("clockLimit", input.clockLimit)
    if (input.monthlyPrice == null) put("monthlyPrice", JsonNull) else put("monthlyPrice", input.monthlyPrice)
    input.sortOrder?.let { put("sortOrder", it) }
}

internal fun planUpdateBody(input: PlanUpdateInput): JsonObject = buildJsonObject {
    input.name?.let { put("name", it.trim()) }
    input.employeeLimit?.let { put("employeeLimit", it) }
    input.clockLimit?.let { put("clockLimit", it) }
    if (input.clearMonthlyPrice) put("monthlyPrice", JsonNull) else input.monthlyPrice?.let { put("monthlyPrice", it) }
    input.sortOrder?.let { put("sortOrder", it) }
    input.active?.let { put("active", it) }
}
