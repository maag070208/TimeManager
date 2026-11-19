package com.axzydev.checklab.clocks

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.client.request.HttpRequestData
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FP_SERIAL = "MOCK-SERIAL-0001"
private const val FP_USER = "u1"

/*
 * Forma real de las respuestas de biometría de `time-clock`
 * (`api/src/modules/time-clock/services/time-clock-people.service.ts`).
 */
private const val FP_STATION = """{"configured":true,"url":"https://huellas.acme.local",
"username":"admin","hasPassword":true,"source":"tenant","scopeTenantId":"t1"}"""

private const val FP_STATION_NONE = """{"configured":false,"url":null,"username":null,
"hasPassword":false,"source":"none","scopeTenantId":"t1"}"""

private const val FP_STATUS = """{"employeeNumber":"0121","fingerIds":[1,3],"fingerprints":2,"max":10}"""

private const val FP_STATUS_AFTER = """{"employeeNumber":"0121","fingerIds":[1,2,3],"fingerprints":3,"max":10}"""

private const val FP_CAPTURE = """{"captureId":"7d793037-a2f6-4b8b-9a1e-2f8e0f4c7b11","fingerNo":2,
"quality":82,"minQuality":60,"acceptable":true}"""

private const val FP_CAPTURE_LOW = """{"captureId":"7d793037-a2f6-4b8b-9a1e-2f8e0f4c7b11","fingerNo":2,
"quality":42,"minQuality":60,"acceptable":false}"""

private const val FP_APPLY = """{"applied":true,"serial":"MOCK-SERIAL-0001","fingerNo":2,"fingerprints":3}"""

private const val FP_DEVICES = """{"configured":true,"inProgress":null,"importJob":null,"devices":[
{"clockSerial":"MOCK-SERIAL-0001","name":"Andén 3","url":"https://192.168.1.132","writeEnabled":true},
{"clockSerial":"MOCK-SERIAL-0002","name":"Oficina central","url":"https://192.168.1.140","writeEnabled":false}]}"""

private const val FP_PEOPLE = """{"people":[
{"employeeNumber":"0121","name":"ANDRES CHAVEZ","userId":"u1","cards":[]},
{"employeeNumber":"0999","name":"PERSONA DESCONOCIDA","userId":null,"cards":[]}],"cards":[]}"""

private const val FP_PEOPLE_OTHER = """{"people":[
{"employeeNumber":"0127","name":"GUADALUPE RAMIREZ","userId":"u2","cards":[]}],"cards":[]}"""

private const val FP_STATUS_ROUTE = "time-clock/employees/$FP_USER/fingerprint/status"
private const val FP_CAPTURE_ROUTE = "time-clock/employees/$FP_USER/fingerprint/capture"
private const val FP_APPLY_ROUTE = "time-clock/employees/$FP_USER/fingerprint/apply"

/** Servidor falso con el estado de la estación, el reloj y la persona. */
private class FingerprintServer(
    val station: String = FP_STATION,
    var status: String = FP_STATUS,
    var captureResponse: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { ok(FP_CAPTURE) },
    var applyResponse: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { ok(FP_APPLY) },
) {
    var statusReads = 0

    val mock: MockApi = MockApi { request ->
        when {
            request.route == "time-clock/status" -> ok(FP_DEVICES)
            request.route == "time-clock/fingerprint-station" -> ok(station)
            request.route == "time-clock/clocks/$FP_SERIAL/people" -> ok(FP_PEOPLE)
            request.route == "time-clock/clocks/MOCK-SERIAL-0002/people" -> ok(FP_PEOPLE_OTHER)
            request.route == FP_STATUS_ROUTE -> {
                statusReads += 1
                ok(status)
            }
            request.route == FP_CAPTURE_ROUTE -> captureResponse(request)
            request.route == FP_APPLY_ROUTE -> applyResponse(request)
            else -> ok("{}")
        }
    }
}

private fun fingerprintApi(server: FingerprintServer) = TimeClockAdminApi(server.mock.client)

private suspend fun <T> StateFlow<T>.awaitValue(done: (T) -> Boolean): T =
    withContext(Dispatchers.Default) { withTimeout(5_000) { first(done) } }

@OptIn(ExperimentalCoroutinesApi::class)
class FingerprintApiTest {
    @Test
    fun laEstacionSeConsultaSolaYNoExponeContrasena() = runTest {
        val server = FingerprintServer()
        val info = fingerprintApi(server).fingerprintStationInfo()
        assertEquals("time-clock/fingerprint-station", server.mock.last.route)
        assertEquals(HttpMethod.Get, server.mock.last.method)
        assertTrue(info.configured)
        assertEquals("https://huellas.acme.local", info.url)
        assertEquals("tenant", info.source)
        assertEquals(true, info.hasPassword)
    }

    @Test
    fun elEstadoDeHuellasLlevaElSerialComoQuery() = runTest {
        val server = FingerprintServer()
        val status = fingerprintApi(server).fingerprintStatus(FP_USER, FP_SERIAL)
        assertEquals(FP_STATUS_ROUTE, server.mock.last.route)
        assertEquals(FP_SERIAL, server.mock.last.url.parameters["serial"])
        assertEquals("0121", status.employeeNumber)
        assertEquals(listOf(1, 3), status.fingerIds)
        assertEquals(2, status.fingerprints)
        assertEquals(10, status.max)
    }

    @Test
    fun laCapturaMandaElRelojYElDedo() = runTest {
        val server = FingerprintServer()
        val capture = fingerprintApi(server).fingerprintCapture(FP_USER, FP_SERIAL, 2)
        assertEquals(FP_CAPTURE_ROUTE, server.mock.last.route)
        assertEquals(HttpMethod.Post, server.mock.last.method)
        val body = server.mock.last.bodyJson()
        assertEquals(JsonPrimitive(FP_SERIAL), body["serial"])
        assertEquals(JsonPrimitive(2), body["fingerNo"])
        assertEquals("7d793037-a2f6-4b8b-9a1e-2f8e0f4c7b11", capture.captureId)
        assertEquals(82, capture.quality)
        assertEquals(60, capture.minQuality)
        assertTrue(capture.acceptable)
    }

    @Test
    fun elAltaMandaLaCapturaYDevuelveElConteo() = runTest {
        val server = FingerprintServer()
        val applied = fingerprintApi(server).fingerprintApply(FP_USER, FP_SERIAL, "cap-1")
        assertEquals(FP_APPLY_ROUTE, server.mock.last.route)
        assertEquals(HttpMethod.Post, server.mock.last.method)
        val body = server.mock.last.bodyJson()
        assertEquals(JsonPrimitive(FP_SERIAL), body["serial"])
        assertEquals(JsonPrimitive("cap-1"), body["captureId"])
        assertTrue(applied.applied)
        assertEquals(2, applied.fingerNo)
        assertEquals(3, applied.fingerprints)
    }
}

/** Reglas puras de la biometría: dedos libres, permiso, estación y calidad. */
class FingerprintRulesTest {
    private val status = FingerprintStatus(employeeNumber = "0121", fingerIds = listOf(1, 3), fingerprints = 2, max = 10)

    @Test
    fun losDedosLibresSonLosQueNoTienenHuella() {
        assertEquals(listOf(2, 4, 5, 6, 7, 8, 9, 10), fingerprintFreeFingers(status))
        assertEquals(2, suggestedFinger(status), "el primero libre después de 1 y 3")
        assertEquals(1, suggestedFinger(null))
        assertEquals("2 / 10 huellas", fingerprintCountLabel(status))
    }

    @Test
    fun capturarExigePermisoEstacionYDedoLibre() {
        assertTrue(canCaptureFingerprint(status, canWrite = true, stationConfigured = true))
        assertFalse(canCaptureFingerprint(status, canWrite = false, stationConfigured = true))
        assertFalse(canCaptureFingerprint(status, canWrite = true, stationConfigured = false))
        assertFalse(canCaptureFingerprint(null, canWrite = true, stationConfigured = true))
        val full = status.copy(fingerIds = (1..10).toList(), fingerprints = 10)
        assertFalse(canCaptureFingerprint(full, canWrite = true, stationConfigured = true))
    }

    @Test
    fun laEstacionSeExplicaConSuAlcanceYSuFalta() {
        val station = FingerprintStationInfo(configured = true, url = "https://huellas.acme.local", source = "tenant")
        assertTrue(fingerprintStationText(station).contains("estación del cliente"))
        assertTrue(fingerprintStationText(station).contains("https://huellas.acme.local"))
        assertTrue(fingerprintStationText(station.copy(source = "platform")).contains("estación central"))
        assertTrue(fingerprintStationText(FingerprintStationInfo()).contains("no está configurada"))
        assertTrue(fingerprintStationText(null).contains("No se pudo consultar"))
    }

    @Test
    fun laCalidadBajaPideCapturarDeNuevo() {
        val good = FingerprintCapture(captureId = "c1", fingerNo = 2, quality = 82, minQuality = 60, acceptable = true)
        val low = good.copy(quality = 42, acceptable = false)
        assertFalse(fingerprintQualityLow(good))
        assertTrue(fingerprintQualityLow(low))
        assertTrue(fingerprintQualityText(good).contains("82"))
        assertTrue(fingerprintQualityText(good).contains("60"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ClockFingerprintViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun loaded(server: FingerprintServer): ClockFingerprintViewModel {
        val vm = ClockFingerprintViewModel(fingerprintApi(server))
        vm.state.awaitValue { !it.loading && !it.peopleLoading }
        return vm
    }

    @Test
    fun laPantallaCargaRelojesEstacionYPersonasVinculadas() = runTest {
        val server = FingerprintServer()
        val vm = loaded(server)
        val state = vm.state.value
        assertEquals(FP_SERIAL, state.serial)
        assertEquals(2, state.devices.size)
        assertTrue(state.stationConfigured)
        assertEquals(2, state.people.size)
        assertEquals("Andén 3", state.devices.first().name)
        assertNull(state.error)
    }

    @Test
    fun elegirPersonaCargaSuEstadoDeHuellas() = runTest {
        val server = FingerprintServer()
        val vm = loaded(server)
        vm.selectPerson(ClockPerson(employeeNumber = "0121", name = "ANDRES CHAVEZ", userId = FP_USER))
        val state = vm.state.awaitValue { it.status != null }
        assertEquals(FP_USER, state.selectedUserId)
        assertEquals(listOf(1, 3), state.status?.fingerIds)
        val request = server.mock.requests.last { it.route == FP_STATUS_ROUTE }
        assertEquals(FP_SERIAL, request.url.parameters["serial"])
        assertEquals(2, state.fingerNo, "se sugiere el primer dedo libre")
    }

    @Test
    fun capturaYAltaDeLaHuellaRecarganElEstado() = runTest {
        val server = FingerprintServer()
        val vm = loaded(server)
        vm.selectPerson(ClockPerson(employeeNumber = "0121", name = "ANDRES CHAVEZ", userId = FP_USER))
        vm.state.awaitValue { it.status != null }

        vm.chooseFinger(2)
        vm.capture()
        val captured = vm.state.awaitValue { it.capture != null && !it.capturing }
        assertEquals(82, captured.capture?.quality)
        assertTrue(captured.capture?.acceptable == true)

        server.status = FP_STATUS_AFTER
        vm.apply()
        val applied = vm.state.awaitValue { it.notice != null && !it.applying && it.status?.fingerprints == 3 }
        assertTrue(applied.notice!!.contains("registrada"))
        assertTrue(applied.notice!!.contains("3/10"))
        assertEquals(3, applied.status?.fingerprints)
        assertEquals(2, server.statusReads, "el alta recarga el estado de huellas")
        assertNull(applied.capture)
        assertEquals(4, applied.fingerNo, "queda sugerido el siguiente dedo libre")

        val captureBody = server.mock.requests.first { it.route == FP_CAPTURE_ROUTE }.bodyJson()
        assertEquals(JsonPrimitive(2), captureBody["fingerNo"])
        val applyBody = server.mock.requests.first { it.route == FP_APPLY_ROUTE }.bodyJson()
        assertEquals(JsonPrimitive("7d793037-a2f6-4b8b-9a1e-2f8e0f4c7b11"), applyBody["captureId"])
    }

    @Test
    fun sinEstacionConfiguradaNoSeLlamaAlApiDeCaptura() = runTest {
        val server = FingerprintServer(station = FP_STATION_NONE)
        val vm = loaded(server)
        vm.selectPerson(ClockPerson(employeeNumber = "0121", name = "ANDRES CHAVEZ", userId = FP_USER))
        vm.state.awaitValue { it.status != null }
        vm.chooseFinger(2)
        vm.capture()
        val state = vm.state.awaitValue { it.error != null }
        assertTrue(state.error!!.contains("no está configurada"))
        assertTrue(server.mock.requests.none { it.route == FP_CAPTURE_ROUTE })
    }

    @Test
    fun unErrorDeLaEstacionLlegaConElTextoDelApi() = runTest {
        val server = FingerprintServer(
            captureResponse = { fail(502, "FINGERPRINT_STATION_REJECTED", "La estación no aceptó la captura: sin dedo en el lector") },
        )
        val vm = loaded(server)
        vm.selectPerson(ClockPerson(employeeNumber = "0121", name = "ANDRES CHAVEZ", userId = FP_USER))
        vm.state.awaitValue { it.status != null }
        vm.chooseFinger(2)
        vm.capture()
        val state = vm.state.awaitValue { it.error != null && !it.capturing }
        assertEquals("La estación no aceptó la captura: sin dedo en el lector", state.error)
        assertNull(state.capture)
    }

    @Test
    fun unaCalidadBajaNoSeDaDeAltaYSePideCapturarDeNuevo() = runTest {
        val server = FingerprintServer(
            captureResponse = { ok(FP_CAPTURE_LOW) },
            applyResponse = { ok(FP_APPLY) },
        )
        val vm = loaded(server)
        vm.selectPerson(ClockPerson(employeeNumber = "0121", name = "ANDRES CHAVEZ", userId = FP_USER))
        vm.state.awaitValue { it.status != null }
        vm.chooseFinger(2)
        vm.capture()
        vm.state.awaitValue { it.capture != null }
        vm.apply()
        val state = vm.state.awaitValue { it.error != null }
        assertTrue(state.error!!.contains("Calidad 42 / 100"))
        assertTrue(server.mock.requests.none { it.route == FP_APPLY_ROUTE })
    }

    @Test
    fun siElRelojNoConfirmaElAltaSeMuestraElMotivo() = runTest {
        val server = FingerprintServer(
            applyResponse = { fail(504, "FINGERPRINT_APPLY_TIMEOUT", "El reloj no confirmó el alta de la huella a tiempo") },
        )
        val vm = loaded(server)
        vm.selectPerson(ClockPerson(employeeNumber = "0121", name = "ANDRES CHAVEZ", userId = FP_USER))
        vm.state.awaitValue { it.status != null }
        vm.chooseFinger(2)
        vm.capture()
        vm.state.awaitValue { it.capture != null }
        vm.apply()
        val state = vm.state.awaitValue { it.error != null && !it.applying }
        assertEquals("El reloj no confirmó el alta de la huella a tiempo", state.error)
    }

    @Test
    fun cambiarDeRelojRecargaSusPersonas() = runTest {
        val server = FingerprintServer()
        val vm = loaded(server)
        vm.selectClock("MOCK-SERIAL-0002")
        val state = vm.state.awaitValue { !it.peopleLoading && it.serial == "MOCK-SERIAL-0002" }
        assertEquals(1, state.people.size)
        assertEquals("GUADALUPE RAMIREZ", state.people.first().name)
        assertNull(state.selectedUserId)
    }
}
