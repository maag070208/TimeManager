package com.axzydev.checklab.settings

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val AUDIT_EXTENDED = """{"data":[{"id":"a1","action":"PUNCH_ADJUSTMENT_APPROVED","module":"Nom","entityType":"TimeClockPunch",
"entityId":"p1","userId":"u1","userName":"Ricardo Salinas","ipAddress":"187.190.124.87","userAgent":"Mozilla/5.0 (Macintosh)",
"createdAt":"2026-11-18T01:34:18.102Z","previousState":{"status":"PENDING"},"newState":{"status":"APPROVED"},"metadata":{"origin":"WEB"}}],
"total":1,"page":1,"limit":30}"""

private val PEOPLE = """[{"id":"u1","name":"Ricardo Salinas","employeeNumber":"0001","active":true},
{"id":"u2","name":"Andrés Chávez Álvarez","employeeNumber":"0121","active":true}]"""

class AuditApiTest {
    private val mock = MockApi { request ->
        when (request.route) {
            "audit" -> ok(AUDIT_EXTENDED)
            "users/employees" -> ok(PEOPLE)
            else -> ok("{}")
        }
    }
    private val api = SettingsApi(mock.client)

    @Test
    fun elDetalleInmutableSeParseaConEntidadIpYEstados() = runTest {
        val page = api.audit()
        val entry = page.data.single()
        assertEquals("Nom", entry.module)
        assertEquals("TimeClockPunch", entry.entityType)
        assertEquals("p1", entry.entityId)
        assertEquals("187.190.124.87", entry.ipAddress)
        assertEquals("Mozilla/5.0 (Macintosh)", entry.userAgent)
        assertEquals("""{"status":"PENDING"}""", entry.previousState.toString())
        assertEquals("""{"status":"APPROVED"}""", entry.newState.toString())
        assertTrue(entry.metadata.toString().contains("WEB"))
    }

    @Test
    fun losFiltrosViajanComoParametrosDelApi() = runTest {
        api.audit(
            page = 2,
            limit = 50,
            filters = AuditFilters(
                userId = "u1",
                q = "  ricardo ",
                action = "LOGIN",
                module = "Auth",
                start = "2026-11-01T00:00:00Z",
                end = "2026-11-30T23:59:59.999Z",
            ),
        )
        val params = mock.last.url.parameters
        assertEquals("2", params["page"])
        assertEquals("50", params["limit"])
        assertEquals("u1", params["userId"])
        assertEquals("ricardo", params["q"])
        assertEquals("LOGIN", params["action"])
        assertEquals("Auth", params["module"])
        assertEquals("2026-11-01T00:00:00Z", params["start"])
        assertEquals("2026-11-30T23:59:59.999Z", params["end"])
    }

    @Test
    fun sinFiltrosNoSeMandanParametrosVacios() = runTest {
        api.audit()
        val params = mock.last.url.parameters
        assertEquals("1", params["page"])
        assertEquals("30", params["limit"])
        listOf("userId", "q", "action", "module", "start", "end").forEach { assertNull(params[it], it) }
    }

    @Test
    fun elRangoDeFechasSeConvierteALaZonaDelCliente() = runTest {
        val (start, end) = auditRangeIso("2026-11-18", "2026-11-18", "America/Mexico_City")
        assertEquals(Instant.parse("2026-11-18T06:00:00Z"), Instant.parse(start!!))
        assertEquals(Instant.parse("2026-11-19T05:59:59.999Z"), Instant.parse(end!!))
        val (onlyEnd, onlyStart) = auditRangeIso("", "", "America/Mexico_City")
        assertNull(onlyEnd)
        assertNull(onlyStart)
        val allowed = auditRangeIso("2026-11-01", "2026-11-18", "America/Mexico_City")
        assertTrue(Instant.parse(allowed.first!!) < Instant.parse(allowed.second!!))
    }
}

class AuditJsonTest {
    @Test
    fun elJsonDeAntesYDespuesSeMuestraConSangria() {
        val json = buildJsonObject {
            put("remotePunchEnabled", true)
            put("retentionMonths", JsonNull)
            put("workdayLimitMinutes", 720)
        }
        val pretty = prettyJson(json)
        assertEquals(
            "{\n  \"remotePunchEnabled\": true,\n  \"retentionMonths\": null,\n  \"workdayLimitMinutes\": 720\n}",
            pretty,
        )
        assertEquals("{}", prettyJson(buildJsonObject { }))
        assertNull(prettyJson(null))
    }

    @Test
    fun lasAccionesConocidasSeTraducenYLasDesconocidasSeHumanizan() {
        assertEquals("Corrección de checada aprobada", auditLabel("PUNCH_ADJUSTMENT_APPROVED"))
        assertEquals("Holiday created", auditLabel("HOLIDAY_CREATED"))
        assertTrue(auditActionOptions().any { it.first == "LOGIN" })
        assertEquals("Login", auditLabel("LOGIN"))
    }
}

/** Espera a que el estado del ViewModel cumpla [done]; el MockEngine responde en otro hilo. */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitState(
    done: (ListState<T>) -> Boolean,
): ListState<T> = withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private suspend fun awaitTrue(condition: () -> Boolean) =
    withContext(Dispatchers.Default) { withTimeout(5_000) { while (!condition()) kotlinx.coroutines.delay(10) } }

private fun <T> ListState<T>.settled() = items !is Slot.Loading && !busy

/** Espera a que una recarga termine (el ViewModel no marca `busy` al recargar). */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitItemsReplaced(previous: Slot<T>) =
    awaitState { it.items !== previous }

@OptIn(ExperimentalCoroutinesApi::class)
class AuditViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun mock(): MockApi {
        var auditCalls = 0
        return MockApi { request ->
            when (request.route) {
                "audit" -> {
                    auditCalls++
                    val page = request.url.parameters["page"] ?: "1"
                    val module = request.url.parameters["module"] ?: "Nom"
                    val user = request.url.parameters["userId"] ?: "u0"
                    val action = request.url.parameters["action"] ?: "PUNCH_ADJUSTMENT_APPROVED"
                    ok(
                        """{"data":[{"id":"a$auditCalls","action":"$action","module":"$module","entityType":"NomSettings",
                        "entityId":"e$auditCalls","userId":"$user","userName":"$user","ipAddress":"127.0.0.1",
                        "createdAt":"2026-11-18T01:34:18.102Z"}],"total":${auditCalls + 1},"page":$page,"limit":30}""",
                    )
                }
                "users/employees" -> ok(PEOPLE)
                else -> ok("{}")
            }
        }
    }

    @Test
    fun filtrarPorModuloOAccionVuelveALaPrimeraPagina() = runTest {
        val api = mock()
        val vm = AuditViewModel(SettingsApi(api.client))
        vm.load()
        vm.awaitState { it.settled() }
        var previous = vm.state.value.items
        vm.go(1)
        awaitTrue { api.requests.size == 2 }
        vm.awaitItemsReplaced(previous)
        assertEquals(2, vm.page)
        previous = vm.state.value.items
        vm.setModule("Auth")
        awaitTrue { api.requests.size == 3 }
        vm.awaitItemsReplaced(previous)
        assertEquals(1, vm.page)
        assertEquals("Auth", vm.filters.value.module)
        assertEquals("Auth", api.requests.last().url.parameters["module"])
        previous = vm.state.value.items
        vm.setAction("LOGIN")
        awaitTrue { api.requests.size == 4 }
        vm.awaitItemsReplaced(previous)
        assertEquals("LOGIN", api.requests.last().url.parameters["action"])
        assertEquals("Auth", api.requests.last().url.parameters["module"])
    }

    @Test
    fun elegirPersonaFiltraPorIdYNombre() = runTest {
        val api = mock()
        val vm = AuditViewModel(SettingsApi(api.client))
        vm.loadPeople()
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (vm.people.value.isEmpty()) kotlinx.coroutines.delay(10) } }
        vm.searchPeople("rica")
        assertEquals(listOf("u1"), vm.matches.value.map { it.id })
        var previous = vm.state.value.items
        vm.pickPerson(vm.matches.value.single())
        awaitTrue { api.requests.any { it.url.parameters["userId"] == "u1" } }
        vm.awaitItemsReplaced(previous)
        assertEquals("u1", vm.filters.value.userId)
        assertEquals("Ricardo Salinas", vm.filters.value.userName)
        assertEquals("u1", api.requests.last().url.parameters["userId"])
        previous = vm.state.value.items
        vm.pickPerson(null)
        awaitTrue { api.requests.size >= 3 && api.requests.last().url.parameters["userId"] == null }
        vm.awaitItemsReplaced(previous)
        assertNull(vm.filters.value.userId)
    }

    @Test
    fun unRangoInvertidoSeAvisaYNoConsulta() = runTest {
        val api = mock()
        val vm = AuditViewModel(SettingsApi(api.client))
        vm.load()
        vm.awaitState { it.settled() }
        val previous = vm.state.value.items
        vm.setStart("2026-11-18T06:00:00Z")
        awaitTrue { api.requests.size == 2 }
        vm.awaitItemsReplaced(previous)
        val before = api.requests.size
        vm.setEnd("2026-11-01T05:59:59.999Z")
        val failed = vm.awaitState { it.error != null }
        assertEquals("La fecha inicial no puede ser posterior a la final.", failed.error)
        assertEquals(before, api.requests.size)
    }

    @Test
    fun limpiarFiltrosDejaLaConsultaEnBlanco() = runTest {
        val api = mock()
        val vm = AuditViewModel(SettingsApi(api.client))
        vm.setModule("Auth")
        vm.awaitState { it.settled() }
        assertTrue(vm.filters.value.active)
        val previous = vm.state.value.items
        vm.clearFilters()
        awaitTrue { api.requests.size == 2 }
        vm.awaitItemsReplaced(previous)
        assertTrue(!vm.filters.value.active)
        assertNull(api.requests.last().url.parameters["module"])
    }

    @Test
    fun elDetalleSeAbreYSeCierraConElMismoMovimiento() = runTest {
        val api = mock()
        val vm = AuditViewModel(SettingsApi(api.client))
        vm.load()
        val entry = (vm.awaitState { it.settled() }.items as Slot.Ready<com.axzydev.checklab.people.Page<AuditEntry>>).value.data.single()
        vm.open(entry)
        assertEquals("a1", vm.detail.value?.id)
        vm.closeDetail()
        assertNull(vm.detail.value)
    }
}
