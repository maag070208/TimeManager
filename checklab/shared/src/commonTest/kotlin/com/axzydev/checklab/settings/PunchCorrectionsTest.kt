package com.axzydev.checklab.settings

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * Respuestas reales de `GET /nom/adjustments` recortadas a dos correcciones:
 * una de reloj con hora propuesta y una checada olvidada ya aprobada.
 */
private val ADJUSTMENTS = """
[{"id":"ad1","targetType":"CLOCK","punchId":"p1","status":"PENDING",
"reason":"La hora no es correcta. Llegué antes","previousState":{"occurredAt":"2026-11-18T14:00:00.000Z","method":"FINGERPRINT",
"minor":0,"clockSerial":"MOCK-SERIAL-0001","serialNo":1,"employeeNumber":"0121","name":"Andrés Chávez Álvarez"},
"newState":{"occurredAt":"2026-11-18T14:05:00.000Z","note":"Discrepancia reportada por el trabajador"},
"requestedById":"u2","requestedByName":"Andrés Chávez Álvarez","createdAt":"2026-11-18T15:00:00.000Z",
"decidedById":null,"decidedByName":null,"decidedAt":null,"decisionNote":null},
{"id":"ad2","targetType":"MISSING","punchId":"rp1","status":"APPROVED",
"reason":"Me faltó checar la entrada","previousState":{"missing":true,"employeeNumber":"0127","name":"Guadalupe Isabel Ramírez Rodríguez"},
"newState":{"type":"ENTRY","occurredAt":"2026-11-17T14:02:00.000Z"},
"requestedById":"u3","requestedByName":"Guadalupe Isabel Ramírez Rodríguez","createdAt":"2026-11-17T16:00:00.000Z",
"decidedById":"u1","decidedByName":"Ricardo Salinas","decidedAt":"2026-11-18T01:34:18.102Z","decisionNote":"Se verificó con el reloj"}]
""".trimIndent()

private val DECIDED = """
{"id":"ad1","targetType":"CLOCK","punchId":"p1","status":"APPROVED",
"reason":"La hora no es correcta. Llegué antes","previousState":{"occurredAt":"2026-11-18T14:00:00.000Z"},
"newState":{"occurredAt":"2026-11-18T14:05:00.000Z"},"requestedById":"u2","requestedByName":"Andrés Chávez Álvarez",
"createdAt":"2026-11-18T15:00:00.000Z","decidedById":"u1","decidedByName":"Ricardo Salinas",
"decidedAt":"2026-11-18T02:00:00.000Z","decisionNote":"Procede"}
""".trimIndent()

private val REJECTED = """
{"id":"ad1","targetType":"CLOCK","punchId":"p1","status":"REJECTED",
"reason":"La hora no es correcta. Llegué antes","previousState":{"occurredAt":"2026-11-18T14:00:00.000Z"},
"newState":{"occurredAt":"2026-11-18T14:05:00.000Z"},"requestedById":"u2","requestedByName":"Andrés Chávez Álvarez",
"createdAt":"2026-11-18T15:00:00.000Z","decidedById":"u1","decidedByName":"Ricardo Salinas",
"decidedAt":"2026-11-18T02:00:00.000Z","decisionNote":"La hora no corresponde"}
""".trimIndent()

private val HISTORY = """
{"punch":{"id":"p1","clockSerial":"MOCK-SERIAL-0001","serialNo":1,"employeeNumber":"0121","name":"Andrés Chávez Álvarez",
"method":"FINGERPRINT","minor":0,"occurredAt":"2026-11-18T14:00:00.000Z","createdAt":"2026-11-18T14:00:01.000Z"},
"effective":{"occurredAt":"2026-11-18T14:05:00.000Z","method":"FINGERPRINT","minor":0,"appliedAdjustmentIds":["ad1"]},
"adjustments":[{"id":"ad1","targetType":"CLOCK","punchId":"p1","status":"APPROVED","reason":"La hora no es correcta. Llegué antes",
"previousState":{"occurredAt":"2026-11-18T14:00:00.000Z"},"newState":{"occurredAt":"2026-11-18T14:05:00.000Z"},
"requestedById":"u2","requestedByName":"Andrés Chávez Álvarez","createdAt":"2026-11-18T15:00:00.000Z",
"decidedById":"u1","decidedByName":"Ricardo Salinas","decidedAt":"2026-11-18T02:00:00.000Z","decisionNote":"Procede"}],
"audit":[{"id":"l1","action":"PUNCH_DISCREPANCY_REPORTED","entityType":"TimeClockPunch","entityId":"p1","userId":"u2",
"userName":"Andrés Chávez Álvarez","createdAt":"2026-11-18T15:00:00.000Z"},
{"id":"l2","action":"PUNCH_ADJUSTMENT_APPROVED","entityType":"TimeClockPunch","entityId":"p1","userId":"u1",
"userName":"Ricardo Salinas","createdAt":"2026-11-18T02:00:00.000Z"}]}
""".trimIndent()

class PunchCorrectionsApiTest {
    private val client = MockApi { request ->
        when (request.route) {
            "nom/adjustments" -> ok(ADJUSTMENTS)
            "nom/adjustments/ad1/approve" -> ok(DECIDED)
            "nom/adjustments/ad1/reject" -> ok(REJECTED)
            "nom/punches/p1/history" -> ok(HISTORY)
            else -> ok("{}")
        }
    }
    private val api = WorkdayAgreementsApi(client.client)

    @Test
    fun laListaParseaElContratoRealYLaChecadaOlvidada() = runTest {
        val rows = api.adjustments()
        assertEquals(2, rows.size)
        val clock = rows[0]
        assertEquals("PENDING", clock.status)
        assertEquals("2026-11-18T14:00:00.000Z", clock.originalAt)
        assertEquals("2026-11-18T14:05:00.000Z", clock.proposedAt)
        assertFalse(clock.isMissing)
        assertEquals("Andrés Chávez Álvarez", clock.requestedByName)
        val missing = rows[1]
        assertTrue(missing.isMissing)
        assertEquals("ENTRY", missing.proposedType)
        assertEquals("Entrada", punchTypeLabel(missing.proposedType))
        assertEquals("2026-11-17T14:02:00.000Z", missing.proposedAt)
        assertEquals("rp1", missing.punchId)
        assertEquals("Se verificó con el reloj", missing.decisionNote)
    }

    @Test
    fun elFiltroPorEstadoViajaComoParametro() = runTest {
        api.adjustments("PENDING")
        assertEquals("nom/adjustments", client.last.route)
        assertEquals("PENDING", client.last.url.parameters["status"])
    }

    // AdjustmentDecisionDto es estricto y `note` es opcional: aprobar sin nota no manda llaves.
    @Test
    fun aprobarSinNotaNoMandaCuerpoConLlaves() = runTest {
        val row = api.decideAdjustment("ad1", approve = true, note = null)
        assertEquals(HttpMethod.Post, client.last.method)
        assertEquals("nom/adjustments/ad1/approve", client.last.route)
        assertTrue(client.last.bodyJson().isEmpty())
        assertEquals("APPROVED", row.status)
    }

    @Test
    fun rechazarMandaElMotivoRecortado() = runTest {
        val row = api.decideAdjustment("ad1", approve = false, note = "  La hora no corresponde  ")
        assertEquals("nom/adjustments/ad1/reject", client.last.route)
        assertEquals(setOf("note"), client.last.bodyJson().keys)
        assertEquals(JsonPrimitive("La hora no corresponde"), client.last.bodyJson()["note"])
        assertEquals("REJECTED", row.status)
        assertEquals("Ricardo Salinas", row.decidedByName)
    }

    @Test
    fun decidirDosVecesLoDiceElApiYLaAppMuestraSuMensaje() = runTest {
        val conflict = MockApi {
            fail(409, "PUNCH_ADJUSTMENT_NOT_PENDING", "Esta corrección ya fue decidida.")
        }
        val error = assertFailsWith<ApiException> {
            WorkdayAgreementsApi(conflict.client).decideAdjustment("ad1", approve = true, note = null)
        }
        assertEquals(409, error.status)
        assertEquals("Esta corrección ya fue decidida.", error.message)
    }

    @Test
    fun elHistorialTraeOriginalVigenteYBitacora() = runTest {
        val history = api.punchHistory("p1")
        assertEquals("nom/punches/p1/history", client.last.route)
        assertEquals("2026-11-18T14:00:00.000Z", history.punch.occurredAt)
        assertEquals("Andrés Chávez Álvarez", history.punch.name)
        assertEquals("2026-11-18T14:05:00.000Z", history.effective.occurredAt)
        assertEquals(listOf("ad1"), history.effective.appliedAdjustmentIds)
        assertEquals(listOf("PUNCH_DISCREPANCY_REPORTED", "PUNCH_ADJUSTMENT_APPROVED"), history.audit.map { it.action })
    }

    @Test
    fun lasEtiquetasDeEstadoYSonLasDeLaWeb() {
        assertEquals("Por revisar", ADJUSTMENT_STATUS_LABEL["PENDING"])
        assertEquals("Aprobada", ADJUSTMENT_STATUS_LABEL["APPROVED"])
        assertEquals("Rechazada", ADJUSTMENT_STATUS_LABEL["REJECTED"])
        assertEquals("Checada web o app", ADJUSTMENT_TARGET_LABEL["REMOTE"])
        assertNull(punchTypeLabel("NO_EXISTE"))
    }
}

/** Espera a que el estado del ViewModel cumpla [done]; el MockEngine responde en otro hilo. */
private suspend fun <T> ListViewModel<T>.awaitState(done: (ListState<T>) -> Boolean): ListState<T> =
    withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private fun <T> ListState<T>.settled() = items !is Slot.Loading && !busy

@OptIn(ExperimentalCoroutinesApi::class)
class PunchCorrectionsViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun mockApi() = MockApi { request ->
        when (request.route) {
            "nom/adjustments" -> ok(ADJUSTMENTS)
            "nom/adjustments/ad1/approve" -> ok(DECIDED)
            "nom/punches/p1/history" -> ok(HISTORY)
            else -> ok("{}")
        }
    }

    @Test
    fun aprobarAvisaYRecargaLaLista() = runTest {
        val mock = mockApi()
        val vm = PunchCorrectionsViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.decide(ADJUSTMENT_PENDING, approve = true)
        val saved = vm.awaitState { it.notice != null && it.settled() }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (mock.requests.size < 3) kotlinx.coroutines.delay(10) } }
        assertEquals("Corrección aprobada.", saved.notice)
        assertNull(saved.error)
        assertEquals(listOf(HttpMethod.Get, HttpMethod.Post, HttpMethod.Get), mock.requests.map { it.method })
    }

    @Test
    fun unErrorDelApiQuedaEnElEstado() = runTest {
        val mock = MockApi { request ->
            if (request.method == HttpMethod.Post) fail(403, "SELF_APPROVAL_FORBIDDEN", "No puedes decidir tu propia corrección.")
            else ok(ADJUSTMENTS)
        }
        val vm = PunchCorrectionsViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.decide(ADJUSTMENT_PENDING, approve = true)
        val failed = vm.awaitState { it.error != null && it.settled() }
        assertEquals("No puedes decidir tu propia corrección.", failed.error)
        assertNull(failed.notice)
    }

    @Test
    fun elHistorialSeAbreYSeCierraPorLaMismaChecada() = runTest {
        val mock = mockApi()
        val vm = PunchCorrectionsViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.history("p1")
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (vm.history.value == null) kotlinx.coroutines.delay(10) } }
        assertEquals("p1", vm.historyOf.value)
        assertEquals("2026-11-18T14:05:00.000Z", vm.history.value?.effective?.occurredAt)
        vm.history("p1")
        assertNull(vm.historyOf.value)
        assertNull(vm.history.value)
    }

    @Test
    fun lasPestanasCuentanPorEstado() = runTest {
        val vm = PunchCorrectionsViewModel(WorkdayAgreementsApi(mockApi().client))
        vm.load()
        vm.awaitState { it.settled() }
        assertEquals(mapOf("PENDING" to 1, "APPROVED" to 1), vm.counts())
    }
}

private val ADJUSTMENT_PENDING = PunchAdjustment(
    id = "ad1",
    targetType = "CLOCK",
    punchId = "p1",
    status = "PENDING",
    reason = "La hora no es correcta. Llegué antes",
    requestedByName = "Andrés Chávez Álvarez",
)
