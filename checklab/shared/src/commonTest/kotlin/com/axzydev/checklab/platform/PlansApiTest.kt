package com.axzydev.checklab.platform

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Respuesta real de `GET /plans?includeInactive=true` (catálogo de arranque + una baja). */
const val PLANS = """[
{"id":"p500","key":"PLAN_500","name":"500 personas","employeeLimit":500,"clockLimit":1,"monthlyPrice":"500.00",
"active":true,"sortOrder":1,"createdAt":"2026-11-01T00:00:00.000Z","updatedAt":"2026-11-01T00:00:00.000Z"},
{"id":"p1000","key":"PLAN_1000","name":"1,000 personas","employeeLimit":1000,"clockLimit":3,"monthlyPrice":null,
"active":false,"sortOrder":3,"createdAt":"2026-11-01T00:00:00.000Z","updatedAt":"2026-11-01T00:00:00.000Z"}]"""

class PlansApiTest {
    @Test
    fun elCatalogoSePideSinLasBajasPorDefaultYConEllasCuandoSePiden() = runTest {
        val mock = MockApi { ok(PLANS) }
        val plans = PlansApi(mock.client).list()
        assertEquals("plans", mock.last.route)
        assertEquals(null, mock.last.url.parameters["includeInactive"])
        assertEquals(listOf("500 personas", "1,000 personas"), plans.map { it.name })
        assertEquals(listOf("PLAN_500", "PLAN_1000"), plans.map { it.key })
        assertEquals("500.00", plans.first().monthlyPrice)
        assertEquals(null, plans[1].monthlyPrice)
        assertEquals(listOf(true, false), plans.map { it.active })
    }

    @Test
    fun incluirLasBajasViajaComoParametro() = runTest {
        val mock = MockApi { ok(PLANS) }
        PlansApi(mock.client).list(includeInactive = true)
        assertEquals("true", mock.last.url.parameters["includeInactive"])
    }

    @Test
    fun elAltaMandaElPrecioExplicitoAunqueQuedePorDefinir() = runTest {
        val mock = MockApi { ok("""{"id":"p1"}""") }
        PlansApi(mock.client).create(PlanCreateInput(name = "  Básico  ", employeeLimit = 100, clockLimit = 1))
        val body = mock.last.bodyJson()
        assertEquals(HttpMethod.Post, mock.last.method)
        assertEquals("plans", mock.last.route)
        assertEquals(JsonPrimitive("Básico"), body["name"])
        assertEquals(JsonPrimitive(100), body["employeeLimit"])
        assertEquals(JsonPrimitive(1), body["clockLimit"])
        assertEquals(JsonNull, body["monthlyPrice"])
        assertFalse("key" in body.keys)
    }

    @Test
    fun conPrecioYClaveElCuerpoLosIncluye() = runTest {
        val mock = MockApi { ok("""{"id":"p1"}""") }
        PlansApi(mock.client).create(
            PlanCreateInput(name = "Básico", employeeLimit = 100, clockLimit = 1, monthlyPrice = 750.0, key = "BASICO"),
        )
        val body = mock.last.bodyJson()
        assertEquals(750.0, body["monthlyPrice"]?.jsonPrimitive?.double)
        assertEquals(JsonPrimitive("BASICO"), body["key"])
    }

    @Test
    fun reactivarSoloMandaElEstado() = runTest {
        val mock = MockApi { ok("""{"id":"p1000","active":true}""") }
        PlansApi(mock.client).update("p1000", PlanUpdateInput(active = true))
        val body = mock.last.bodyJson()
        assertEquals(HttpMethod.Patch, mock.last.method)
        assertEquals("plans/p1000", mock.last.route)
        assertEquals(setOf("active"), body.keys)
        assertEquals(JsonPrimitive(true), body["active"])
    }

    @Test
    fun editarConPrecioVacioLoDejaPorDefinir() = runTest {
        val mock = MockApi { ok("""{"id":"p1"}""") }
        PlansApi(mock.client).update("p1", planDraftUpdate(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "1")))
        val body = mock.last.bodyJson()
        assertEquals("plans/p1", mock.last.route)
        assertEquals(JsonNull, body["monthlyPrice"])
        assertEquals(JsonPrimitive("Básico"), body["name"])
    }

    @Test
    fun laBajaEsUnDeleteLogicoQueDevuelveElPlan() = runTest {
        val mock = MockApi { ok("""{"id":"p1000","active":false}""") }
        val plan = PlansApi(mock.client).deactivate("p1000")
        assertEquals(HttpMethod.Delete, mock.last.method)
        assertEquals("plans/p1000", mock.last.route)
        assertFalse(plan.active)
    }

    @Test
    fun unPlanInexistenteLlegaConSuCodigo() = runTest {
        val mock = MockApi { fail(404, "PLAN_NOT_FOUND", "El plan no existe.") }
        val e = assertFailsWith<ApiException> { PlansApi(mock.client).get("p-x") }
        assertEquals(404, e.status)
        assertEquals("PLAN_NOT_FOUND", e.code)
        assertEquals("El plan no existe.", e.message)
    }

    @Test
    fun laClaveDuplicadaSeExplicaDesdeElApi() = runTest {
        val mock = MockApi { fail(409, "PLAN_KEY_TAKEN", "Esa clave de plan ya existe.") }
        val e = assertFailsWith<ApiException> { PlansApi(mock.client).create(PlanCreateInput("Básico", 100, 1)) }
        assertEquals("PLAN_KEY_TAKEN", e.code)
        assertTrue(e.message.contains("clave"))
    }
}
