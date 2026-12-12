package com.axzydev.checklab.nom

import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.TenantInfo
import com.axzydev.checklab.core.device.NoDeviceKey
import com.axzydev.checklab.core.location.LocationProvider
import com.axzydev.checklab.core.location.LocationResult
import com.axzydev.checklab.core.network.ApiJson
import com.axzydev.checklab.core.storage.InMemorySecureStore
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

private val ME = Me(
    id = "u1",
    username = "ana",
    name = "Ana López",
    role = "CLIENT_STAFF",
    tenant = TenantInfo(id = "t1", slug = "acme", name = "Acme", timezone = "UTC", punchChannels = listOf("APP")),
)

private object NoLocation : LocationProvider {
    override suspend fun current(): LocationResult = LocationResult.Unavailable
}

private suspend fun awaitTrue(condition: () -> Boolean) =
    withContext(Dispatchers.Default) { withTimeout(5_000) { while (!condition()) kotlinx.coroutines.delay(10) } }

/** Servidor falso de Mi jornada: con red responde una entrada de hoy; sin red falla como un corte. */
private class WorkdayServer {
    var online = true
    val now = Clock.System.now().toString()
    val api = MockApi { request ->
        if (!online) throw IllegalStateException("sin red")
        when (request.route) {
            "nom/me/punches" -> ok("""[{"id":"p1","source":"REMOTE","type":"ENTRY","occurredAt":"$now"}]""")
            "nom/me/telework" -> ok("""{"canPunchApp":true,"punchChannels":["APP"],"lunchPunchEnabled":true}""")
            "nom/me/today" -> ok("""{"date":"${now.take(10)}","schedule":{"name":"Matutino"},"entryAt":"$now","lateMinutes":7}""")
            "nom/me/discrepancies" -> ok("""[{"id":"c1","targetType":"MISSING","status":"PENDING","reason":"Olvidé la salida","newState":{"type":"EXIT","occurredAt":"$now"},"createdAt":"$now"}]""")
            "nom/me/missing-punches" -> ok("""{"id":"c2"}""")
            "nom/me/punch" -> ok("""{"created":true,"punch":{"id":"p2","type":"EXIT","occurredAt":"$now"}}""")
            else -> ok("{}")
        }
    }
    fun vm(store: InMemorySecureStore) = MyWorkdayViewModel(NomApi(api.client), store, WorkerApi(api.client), DeviceBinding(NomApi(api.client), NoDeviceKey(), store))
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkdayOfflineTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun alAbrirSinRedUsaLoUltimoLeidoYNoRepiteLaEntrada() = runTest {
        val store = InMemorySecureStore()
        val server = WorkdayServer()
        val first = server.vm(store)
        first.start(ME)
        awaitTrue { !first.state.value.loading && first.state.value.today.isNotEmpty() }
        assertEquals("Retardo · 7 min" to true, first.state.value.dayStatus?.entryStatus())
        assertEquals(PunchType.EXIT, first.state.value.corrections.single().missingType)

        server.online = false
        val reopened = server.vm(store)
        reopened.start(ME)
        awaitTrue { reopened.state.value.offline && !reopened.state.value.loading }
        assertEquals(listOf(PunchType.LUNCH_START, PunchType.EXIT), reopened.state.value.next, "la entrada de hoy ya estaba: no se ofrece otra vez")

        reopened.punch(PunchType.EXIT, NoLocation)
        awaitTrue { reopened.state.value.pending.size == 1 && !reopened.state.value.busy }
        assertEquals(emptyList(), reopened.state.value.next)
        assertTrue(offlineMessage(1, true).startsWith("Sin conexión. 1 checada sin enviar"))
        // Sigue sin red: el reintento seguiría vivo y runTest no terminaría.
        listOf(first, reopened).forEach { it.viewModelScope.cancel() }
    }

    @Test
    fun alVolverLaRedLaColaSeMandaYElAvisoSeQuita() = runTest {
        val store = InMemorySecureStore()
        val server = WorkdayServer()
        server.online = false
        val vm = server.vm(store)
        vm.start(ME)
        awaitTrue { vm.state.value.offline }
        vm.punch(PunchType.ENTRY, NoLocation)
        awaitTrue { vm.state.value.pending.size == 1 && !vm.state.value.busy }

        server.online = true
        vm.refresh()
        awaitTrue { vm.state.value.pending.isEmpty() && !vm.state.value.offline }
        assertTrue(server.api.requests.any { it.route == "nom/me/punch" && it.method == HttpMethod.Post })
    }

    @Test
    fun meFaltoChecarMandaLaHoraEnLaZonaDeLaEmpresa() = runTest {
        val server = WorkdayServer()
        val vm = server.vm(InMemorySecureStore())
        vm.start(ME)
        awaitTrue { !vm.state.value.loading }
        var closed = false
        vm.reportMissingPunch(PunchType.EXIT, "2026-11-20", "18:05", "Se me olvidó checar la salida") { closed = true }
        awaitTrue { closed }
        val body = server.api.requests.last { it.route == "nom/me/missing-punches" }.bodyJson()
        assertEquals("EXIT", body["type"]!!.jsonPrimitive.content)
        assertEquals("2026-11-20T18:05:00Z", body["occurredAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun meFaltoChecarNoAceptaUnaHoraFuturaNiUnMotivoCorto() = runTest {
        val server = WorkdayServer()
        val vm = server.vm(InMemorySecureStore())
        vm.reportMissingPunch(PunchType.EXIT, "2026-11-20", "18:05", "nada") {}
        assertEquals("Explica el motivo con al menos 5 caracteres.", vm.state.value.error)
        vm.reportMissingPunch(PunchType.EXIT, "2999-01-01", "08:00", "Motivo suficiente") {}
        assertEquals("Elige un día y una hora que ya hayan pasado.", vm.state.value.error)
        assertTrue(server.api.requests.none { it.route == "nom/me/missing-punches" })
    }
}

class WorkdayStatusTest {
    @Test
    fun elEstadoDelDiaSigueElOrdenDeLaWeb() {
        assertEquals("Sin horario asignado" to true, MyToday("2026-11-20").entryStatus())
        val schedule = DaySchedule("Matutino")
        assertEquals("Hoy es tu descanso" to false, MyToday("2026-11-20", schedule, restDay = true).entryStatus())
        assertNull(MyToday("2026-11-20", schedule).entryStatus())
        assertEquals("A tiempo" to false, MyToday("2026-11-20", schedule, entryAt = "2026-11-20T15:00:00Z").entryStatus())
    }

    @Test
    fun laCorreccionDistingueUnaChecadaOlvidadaDeUnaHoraMal() {
        val fix = ApiJson.decodeFromString(
            MyCorrection.serializer(),
            """{"id":"c","targetType":"REMOTE","status":"APPROVED","reason":"La hora no es correcta","previousState":{"occurredAt":"2026-11-20T15:00:00Z"},"newState":{"occurredAt":"2026-11-20T14:55:00Z"},"createdAt":"2026-11-20T16:00:00Z"}""",
        )
        assertNull(fix.missingType)
        assertEquals("2026-11-20T15:00:00Z", fix.before)
        assertEquals("2026-11-20T14:55:00Z", fix.after)
    }

    @Test
    fun conRedYSinPendientesNoHayAviso() {
        assertEquals("", offlineMessage(0, false))
        assertFalse(offlineMessage(0, true).contains("sin enviar"))
    }

    @Test
    fun laConstanciaEsDeLaSemanaCerrada() {
        val weeks = MyWeeks(
            current = MyWeek("2026-11-16", "2026-11-22", 600),
            previous = MyWeek("2026-11-09", "2026-11-15", 2400, days = listOf(WorkedDay("2026-11-09", 480), WorkedDay("2026-11-10", 0))),
        )
        val ack = RecordAcknowledgment("a", "2026-11-09T00:00:00.000Z", "2026-11-15T00:00:00.000Z", "ACCEPTED")
        val c = Compliance(null, RecordProposal(), listOf(ack), emptyList(), weeks)
        assertEquals(ack, c.closedAck)
        assertEquals(1, weeks.previous.workedDays.size)
        assertNull(c.copy(acknowledgments = emptyList()).closedAck)
    }
}
