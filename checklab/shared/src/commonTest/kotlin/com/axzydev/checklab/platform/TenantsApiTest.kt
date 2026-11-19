package com.axzydev.checklab.platform

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.bodyText
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Respuesta real de `GET /tenants` (recortada) con plan, límites, uso y branding. */
const val TENANTS = """[
{"id":"t-altamira","name":"Altamira Logística","slug":"altamira","status":"ACTIVE",
"timezone":"America/Mexico_City","planId":"p500",
"plan":{"id":"p500","key":"PLAN_500","name":"500 personas","employeeLimit":500,"clockLimit":1,"monthlyPrice":"500.00","active":true},
"employeeLimit":null,"limits":{"people":500,"clocks":1},"disabledModules":["telework"],
"punchChannels":["WEB","APP"],"brandColor":"#1D2636","logoDataUrl":null,"emailFrom":"rh@altamira.test",
"createdAt":"2026-01-15T18:00:00.000Z","updatedAt":"2026-11-10T18:00:00.000Z",
"usage":{"activeUsers":143,"clocks":1}},
{"id":"t-norte","name":"Grupo Norte","slug":"grupo-norte","status":"SUSPENDED",
"timezone":"America/Monterrey","planId":null,"plan":null,"employeeLimit":null,
"limits":{"people":null,"clocks":null},"disabledModules":[],"punchChannels":["WEB"],
"brandColor":null,"logoDataUrl":null,"emailFrom":null,
"createdAt":"2026-03-01T18:00:00.000Z","updatedAt":"2026-03-01T18:00:00.000Z",
"usage":{"activeUsers":0,"clocks":0}}]"""

const val TENANT_ALTAMIRA = """{"id":"t-altamira","name":"Altamira Logística","slug":"altamira","status":"ACTIVE",
"timezone":"America/Mexico_City","planId":"p500",
"plan":{"id":"p500","key":"PLAN_500","name":"500 personas","employeeLimit":500,"clockLimit":1,"monthlyPrice":"500.00","active":true},
"employeeLimit":null,"limits":{"people":500,"clocks":1},"disabledModules":[],"punchChannels":["WEB","APP"],
"brandColor":null,"logoDataUrl":null,"emailFrom":null,
"createdAt":"2026-01-15T18:00:00.000Z","updatedAt":"2026-11-10T18:00:00.000Z","usage":{"activeUsers":143,"clocks":1}}"""

const val TENANT_CREATED = """{"tenant":$TENANT_ALTAMIRA,
"admin":{"id":"u-admin","username":"ana.altamira"},"temporaryPassword":"Abc234Def567Gh",
"welcomeEmail":"ana@altamira.test","catalogs":{"removalCategories":4,"documentTypes":7}}"""

const val TENANT_PAYMENTS = """{"rows":[
{"id":"pay1","tenantId":"t-altamira","concept":"Suscripción mensual","period":"2026-11","amount":500,
"dueDate":"2026-11-15T00:00:00.000Z","status":"PENDING","paidAt":null,"method":null,"reference":null,
"notes":null,"createdAt":"2026-11-01T18:00:00.000Z"}],
"summary":{"paid":1000,"pending":500}}"""

class TenantsApiTest {
    private fun api(): TenantsApi {
        val mock = MockApi { request ->
            when {
                request.route == "tenants" && request.method == HttpMethod.Get -> ok(TENANTS)
                request.route == "tenants" -> ok(TENANT_CREATED)
                request.route == "tenants/t-altamira" && request.method == HttpMethod.Get -> ok(TENANT_ALTAMIRA)
                request.route == "tenants/t-altamira" -> ok(TENANT_ALTAMIRA)
                request.route == "tenants/t-altamira/payments" && request.method == HttpMethod.Get -> ok(TENANT_PAYMENTS)
                request.route == "tenants/t-altamira/payments" -> ok("""{"id":"pay2"}""")
                request.route == "tenants/t-altamira/payments/pay1" -> ok("""{"id":"pay1","status":"PAID"}""")
                request.route.endsWith("/impersonate") -> ok(TENANT_ALTAMIRA)
                else -> fail(404, "NOT_FOUND", "No encontrado")
            }
        }
        lastMock = mock
        return TenantsApi(mock.client)
    }

    private var lastMock: MockApi? = null

    @Test
    fun laListaTraePlanLimitesUsoYCanales() = runTest {
        val tenants = api().list()
        val mock = lastMock!!
        assertEquals("tenants", mock.last.route)
        assertEquals(HttpMethod.Get, mock.last.method)
        assertEquals(listOf("Altamira Logística", "Grupo Norte"), tenants.map { it.name })
        assertEquals(listOf("ACTIVE", "SUSPENDED"), tenants.map { it.status })
        val altamira = tenants.first()
        assertEquals("500 personas", altamira.plan?.name)
        assertEquals("500.00", altamira.plan?.monthlyPrice)
        assertEquals(500, altamira.limits.people)
        assertEquals(1, altamira.usage.clocks)
        assertEquals(listOf("WEB", "APP"), altamira.punchChannels)
        assertEquals(listOf("telework"), altamira.disabledModules)
        assertEquals("#1D2636", altamira.brandColor)
        assertEquals("rh@altamira.test", altamira.emailFrom)
        assertEquals(null, tenants[1].plan)
        assertEquals(null, tenants[1].limits.people)
    }

    @Test
    fun laFichaYLosPagosSePidenPorId() = runTest {
        val api = api()
        api.get("t-altamira")
        assertEquals("tenants/t-altamira", lastMock!!.last.route)
        val payments = api.payments("t-altamira")
        assertEquals("tenants/t-altamira/payments", lastMock!!.last.route)
        assertEquals(1000.0, payments.summary.paid)
        assertEquals(500.0, payments.summary.pending)
        assertEquals(500.0, payments.rows.single().amount)
        assertEquals("PENDING", payments.rows.single().status)
    }

    @Test
    fun elAltaMandaPlanLimiteCorreoYCanalesComoLaWeb() = runTest {
        val created = api().create(
            TenantCreateInput(
                name = "  Hotel Playa Azul  ",
                slug = "playa-azul",
                timezone = "America/Mexico_City",
                planId = null,
                employeeLimit = null,
                punchChannels = listOf("WEB", "APP"),
                admin = TenantAdminInput(
                    name = "  Ana Torres  ",
                    username = "  ana.playa  ",
                    email = null,
                    password = "ClaveInicial123",
                ),
            ),
        )
        val mock = lastMock!!
        assertEquals(HttpMethod.Post, mock.last.method)
        assertEquals("tenants", mock.last.route)
        val body = mock.last.bodyJson()
        assertEquals(JsonPrimitive("Hotel Playa Azul"), body["name"])
        assertEquals(JsonPrimitive("playa-azul"), body["slug"])
        assertEquals(JsonPrimitive("America/Mexico_City"), body["timezone"])
        assertEquals(JsonNull, body["planId"])
        assertEquals(JsonNull, body["employeeLimit"])
        assertEquals(listOf("WEB", "APP"), (body["punchChannels"] as JsonArray).map { it.jsonPrimitive.content })
        val admin = body["admin"] as JsonObject
        assertEquals(JsonPrimitive("Ana Torres"), admin["name"])
        assertEquals(JsonPrimitive("ana.playa"), admin["username"])
        assertEquals(JsonNull, admin["email"])
        assertEquals(JsonPrimitive("ClaveInicial123"), admin["password"])
        assertEquals("Abc234Def567Gh", created.temporaryPassword)
        assertEquals("ana.altamira", created.admin.username)
        assertEquals(4, created.catalogs.removalCategories)
        assertEquals("ana@altamira.test", created.welcomeEmail)
    }

    @Test
    fun sinContrasenaNoSeMandaElCampoParaQueElApiLaGenere() = runTest {
        api().create(
            TenantCreateInput(
                name = "Hotel Playa Azul",
                slug = "playa-azul",
                timezone = "America/Mexico_City",
                punchChannels = listOf("WEB", "APP"),
                admin = TenantAdminInput(name = "Ana Torres", username = "ana.playa"),
            ),
        )
        val admin = lastMock!!.last.bodyJson()["admin"] as JsonObject
        assertFalse("password" in admin.keys)
    }

    @Test
    fun suspenderSoloMandaElEstado() = runTest {
        api().update("t-altamira", TenantUpdateInput(status = TENANT_SUSPENDED))
        val mock = lastMock!!
        assertEquals(HttpMethod.Patch, mock.last.method)
        assertEquals("tenants/t-altamira", mock.last.route)
        assertEquals("""{"status":"SUSPENDED"}""", mock.last.bodyText())
    }

    @Test
    fun losCanalesSeGuardanComoArregloCompleto() = runTest {
        api().update("t-altamira", TenantUpdateInput(punchChannels = listOf("WEB", "CLOCK")))
        assertEquals(
            listOf("WEB", "CLOCK"),
            (lastMock!!.last.bodyJson()["punchChannels"] as JsonArray).map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun quitarElPlanMandaNullExplicito() = runTest {
        api().clearPlan("t-altamira")
        val body = lastMock!!.last.bodyJson()
        assertEquals(setOf("planId"), body.keys)
        assertEquals(JsonNull, body["planId"])
        assertEquals("tenants/t-altamira", lastMock!!.last.route)
    }

    @Test
    fun losCargosSeCreanYSeMarcanPagados() = runTest {
        val api = api()
        api.createPayment(
            "t-altamira",
            TenantPaymentInput(concept = "Suscripción mensual", period = "2026-11", amount = 500.0, dueDate = "2026-11-15"),
        )
        val create = lastMock!!
        assertEquals("tenants/t-altamira/payments", create.last.route)
        val body = create.last.bodyJson()
        assertEquals(JsonPrimitive("Suscripción mensual"), body["concept"])
        assertEquals(JsonPrimitive("2026-11"), body["period"])
        assertEquals(500.0, body["amount"]?.jsonPrimitive?.double)
        assertEquals(JsonPrimitive("2026-11-15"), body["dueDate"])

        api.updatePayment("t-altamira", "pay1", TenantPaymentPatch(status = PAYMENT_PAID, paidAt = "2026-11-20T10:00:00Z"))
        val update = lastMock!!
        assertEquals(HttpMethod.Patch, update.last.method)
        assertEquals("tenants/t-altamira/payments/pay1", update.last.route)
        assertEquals("""{"status":"PAID","paidAt":"2026-11-20T10:00:00Z"}""", update.last.bodyText())
    }

    @Test
    fun impersonateEsUnPostSinCuerpoQueDevuelveElCliente() = runTest {
        val tenant = api().impersonate("t-altamira")
        val mock = lastMock!!
        assertEquals(HttpMethod.Post, mock.last.method)
        assertEquals("tenants/t-altamira/impersonate", mock.last.route)
        assertTrue(mock.last.bodyText().isEmpty())
        assertEquals("t-altamira", tenant.id)
        assertEquals("ACTIVE", tenant.status)
    }

    @Test
    fun elErrorDelApiLlegaConSuCodigo() = runTest {
        val mock = MockApi { fail(409, "TENANT_SLUG_TAKEN", "Ese código de empresa ya está en uso.") }
        val e = assertFailsWith<ApiException> {
            TenantsApi(mock.client).create(
                TenantCreateInput(
                    name = "Hotel",
                    slug = "altamira",
                    timezone = "America/Mexico_City",
                    punchChannels = listOf("WEB"),
                    admin = TenantAdminInput(name = "Ana", username = "ana.altamira"),
                ),
            )
        }
        assertEquals("TENANT_SLUG_TAKEN", e.code)
        assertEquals("Ese código de empresa ya está en uso.", e.message)
    }

    @Test
    fun elCargoConNotasSeMandaComoLoEsperaElApi() = runTest {
        val api = api()
        api.createPayment(
            "t-altamira",
            TenantPaymentInput(
                concept = "Suscripción mensual",
                period = "2026-12",
                amount = 500.0,
                dueDate = "2026-12-15",
                notes = "Factura A-12",
            ),
        )
        val mock = lastMock!!
        assertEquals(HttpMethod.Post, mock.last.method)
        assertEquals("tenants/t-altamira/payments", mock.last.route)
        val body = mock.last.bodyJson()
        assertEquals(JsonPrimitive("Factura A-12"), body["notes"])
        assertEquals(500.0, body["amount"]?.jsonPrimitive?.double)
        assertEquals(JsonPrimitive("2026-12-15"), body["dueDate"])
    }

    @Test
    fun editarLaNotaDeUnCargoMandaSoloLasNotas() = runTest {
        api().updatePaymentNotes("t-altamira", "pay1", "  Transferencia  ")
        val mock = lastMock!!
        assertEquals(HttpMethod.Patch, mock.last.method)
        assertEquals("tenants/t-altamira/payments/pay1", mock.last.route)
        assertEquals("""{"notes":"Transferencia"}""", mock.last.bodyText())
    }

    @Test
    fun quitarLaNotaMandaNullExplicito() = runTest {
        api().updatePaymentNotes("t-altamira", "pay1", "   ")
        assertEquals("""{"notes":null}""", lastMock!!.last.bodyText())
    }

    @Test
    fun elPatchDeDatosMandaSoloLoQueCambio() = runTest {
        val api = api()
        val tenant = api.get("t-altamira")
        val draft = ClientDataDraft(
            name = tenant.name,
            slug = "altamira-norte",
            timezone = tenant.timezone,
            emailFrom = "pagos@altamira.test",
            brandColor = "#0E9F6E",
        )
        api.updateData(tenant.id, clientDataBody(draft, tenant))
        val mock = lastMock!!
        assertEquals(HttpMethod.Patch, mock.last.method)
        assertEquals("tenants/t-altamira", mock.last.route)
        val body = mock.last.bodyJson()
        assertEquals(setOf("slug", "emailFrom", "brandColor"), body.keys)
        assertEquals(JsonPrimitive("altamira-norte"), body["slug"])
        assertEquals(JsonPrimitive("pagos@altamira.test"), body["emailFrom"])
        assertEquals(JsonPrimitive("#0E9F6E"), body["brandColor"])
    }

    @Test
    fun quitarElBrandingMandaNullExplicito() = runTest {
        val api = api()
        val tenant = api.get("t-altamira").copy(emailFrom = "rh@altamira.test", brandColor = "#1D2636")
        val draft = tenant.toDataDraft().copy(emailFrom = "", brandColor = "")
        api.updateData(tenant.id, clientDataBody(draft, tenant))
        assertEquals("""{"emailFrom":null,"brandColor":null}""", lastMock!!.last.bodyText())
    }

    @Test
    fun losModulosApagadosSeGuardanComoListaCompleta() = runTest {
        api().update("t-altamira", TenantUpdateInput(disabledModules = listOf("telework", "payroll")))
        assertEquals("""{"disabledModules":["telework","payroll"]}""", lastMock!!.last.bodyText())
    }

    @Test
    fun elSlugRepetidoAlEditarLlegaConSuCodigo() = runTest {
        val mock = MockApi { fail(409, "TENANT_SLUG_TAKEN", "Ese código de empresa ya está en uso.") }
        val e = assertFailsWith<ApiException> {
            TenantsApi(mock.client).updateData("t-altamira", buildJsonObject { put("slug", "otro") })
        }
        assertEquals("TENANT_SLUG_TAKEN", e.code)
        assertEquals("Ese código de empresa ya está en uso.", e.message)
    }
}
