package com.axzydev.checklab.settings

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.NOM_CONFIG
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val RETENTION = """{"retentionMonths":60,"cutoff":"2021-11-18T00:00:00.000Z",
"pending":{"punches":12,"accessEvents":3,"remotePunches":4}}"""

private val ARCHIVE = """{"tenantId":"t1","retentionMonths":60,"cutoff":"2021-11-18T00:00:00.000Z","dryRun":false,
"punches":12,"accessEvents":3,"remotePunches":4,"adjustments":0}"""

class ConfigApiTest {
    private val api = MockApi { request ->
        when (request.route) {
            "nom/config" -> ok(NOM_CONFIG)
            "nom/retention" -> ok(RETENTION)
            "nom/retention/archive" -> ok(ARCHIVE)
            else -> ok("{}")
        }
    }
    private val settings = SettingsApi(api.client)

    @Test
    fun laConfiguracionTraeOrigenLimitesLegalesYRetencion() = runTest {
        val cfg = settings.config()
        assertEquals("tenant", cfg.source.workdayLimit)
        assertEquals("legal_default", cfg.source.weeklyLimit)
        assertEquals(2026, cfg.legal.year)
        assertEquals(2880, cfg.legal.weeklyLimitMinutes)
        assertEquals(60, cfg.retentionMonths)
        assertEquals(1, cfg.policy.policyVersion)
        assertEquals(720, cfg.workdayLimitMinutes)
    }

    @Test
    fun laRetencionPendienteSeLeeDelApi() = runTest {
        val retention = settings.retention()
        assertEquals("nom/retention", api.last.route)
        assertEquals(60, retention.retentionMonths)
        assertEquals(12, retention.pending.punches)
        assertEquals(2021, retention.cutoff?.take(4)?.toInt())
    }

    @Test
    fun elArchivadoVaConDryRunFalsoYDevuelveLosConteos() = runTest {
        val result = settings.archive()
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("nom/retention/archive", api.last.route)
        assertEquals(JsonPrimitive(false), api.last.bodyJson()["dryRun"])
        assertEquals(12, result.punches)
        assertEquals(4, result.remotePunches)
    }
}

class ConfigValidationTest {
    @Test
    fun laJornadaDiariaRespetaLosTopesDelDto() {
        assertEquals("Escribe la jornada máxima diaria en horas.", workdayLimitProblem(null))
        assertNotNull(workdayLimitProblem(45))
        assertNull(workdayLimitProblem(60))
        assertNull(workdayLimitProblem(720))
        assertNotNull(workdayLimitProblem(721))
    }

    @Test
    fun laJornadaSemanalSeValidaContraLaLeyDelAnio() {
        assertNull(weeklyLimitProblem(600, 2880))
        assertNull(weeklyLimitProblem(2880, 2880))
        assertNotNull(weeklyLimitProblem(2881, 2880))
        assertNotNull(weeklyLimitProblem(599, 2880))
        assertNotNull(weeklyLimitProblem(null, 2880))
    }

    @Test
    fun laRetencionAceptaVacioYSoloElRangoDelApi() {
        assertNull(retentionProblem(null))
        assertNull(retentionProblem(1))
        assertNull(retentionProblem(120))
        assertNotNull(retentionProblem(0))
        assertNotNull(retentionProblem(121))
    }

    @Test
    fun lasToleranciasPorDefectoSeValidanAntesDeGuardar() {
        assertNull(attendanceProblem(0, 0, 0, 0))
        assertNull(attendanceProblem(240, 240, 240, 1440))
        assertNotNull(attendanceProblem(241, 0, 0, 0))
        assertNotNull(attendanceProblem(0, 0, 0, 1441))
        assertNotNull(attendanceProblem(null, 0, 0, 0))
    }

    @Test
    fun lasHorasSeConviertenAMinutosYDeVuelta() {
        assertEquals(450, hoursToMinutes("7.5"))
        assertEquals(450, hoursToMinutes(" 7,5 "))
        assertEquals(720, hoursToMinutes("12"))
        assertEquals(60, hoursToMinutes("1"))
        assertNull(hoursToMinutes(""))
        assertNull(hoursToMinutes("ocho"))
        assertEquals("7.5", hoursText(450))
        assertEquals("12", hoursText(720))
        assertEquals("1", hoursText(60))
    }

    @Test
    fun elDiaDeInicioSoloAceptaLaSemana() {
        assertNull(weekStartDayProblem(0))
        assertNull(weekStartDayProblem(6))
        assertNotNull(weekStartDayProblem(7))
    }
}

class ConfigBodiesTest {
    private val api = MockApi { ok(NOM_CONFIG) }
    private val settings = SettingsApi(api.client)

    @Test
    fun guardarOperacionMandaSoloLaSemana() = runTest {
        settings.saveConfig(operationUpdate(2))
        assertEquals(HttpMethod.Put, api.last.method)
        assertEquals("nom/config", api.last.route)
        assertEquals(setOf("weekStartDay"), api.last.bodyJson().keys)
        assertEquals(JsonPrimitive(2), api.last.bodyJson()["weekStartDay"])
    }

    @Test
    fun guardarLimitesMandaNullCuandoNoHayArchivado() = runTest {
        settings.saveConfig(limitsUpdate(720, 2880, null))
        val body = api.last.bodyJson()
        assertEquals(setOf("workdayLimitMinutes", "weeklyLimitMinutes", "retentionMonths"), body.keys)
        assertEquals(JsonNull, body["retentionMonths"])
    }

    @Test
    fun guardarLimitesMandaLosMesesCuandoExisten() = runTest {
        settings.saveConfig(limitsUpdate(480, 2400, 24))
        assertEquals(JsonPrimitive(24), api.last.bodyJson()["retentionMonths"])
        assertEquals(JsonPrimitive(480), api.last.bodyJson()["workdayLimitMinutes"])
    }

    @Test
    fun laChecadaWebQueCuentaVaDeLaManoConEstarHabilitada() = runTest {
        settings.saveConfig(remotePunchUpdate(remote = false, blockWithoutAgreement = true, unionForCollective = true, geolocation = false, lunch = true))
        val body = api.last.bodyJson()
        assertEquals(
            setOf(
                "remotePunchEnabled",
                "remoteCountsForWorkday",
                "blockRemoteWithoutAgreement",
                "requireUnionForCollective",
                "remoteGeolocationEnabled",
                "lunchPunchEnabled",
            ),
            body.keys,
        )
        assertEquals(JsonPrimitive(false), body["remotePunchEnabled"])
        assertEquals(JsonPrimitive(false), body["remoteCountsForWorkday"])
    }

    @Test
    fun elOrigenDeCadaValorSeExplicaEnEspanol() {
        assertEquals("Definido por tu empresa", configSourceLabel("tenant"))
        assertEquals("Valor de la plataforma", configSourceLabel("sys_config"))
        assertEquals("Mínimo legal", configSourceLabel("legal_default"))
        assertEquals("Sin archivado", configSourceLabel("disabled"))
    }
}

/** Espera a que el estado del ViewModel cumpla [done]; el MockEngine responde en otro hilo. */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitState(
    done: (ListState<T>) -> Boolean,
): ListState<T> = withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private suspend fun awaitTrue(condition: () -> Boolean) =
    withContext(Dispatchers.Default) { withTimeout(5_000) { while (!condition()) delay(10) } }

/** Espera a que una recarga termine (el ViewModel no marca `busy` al recargar). */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitItemsReplaced(previous: Slot<T>) =
    awaitState { it.items !== previous }

private fun <T> ListState<T>.settled() = items !is Slot.Loading && !busy

@OptIn(ExperimentalCoroutinesApi::class)
class ConfigViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun api(archiveFails: Boolean = false): MockApi {
        var configCalls = 0
        return MockApi { request ->
            when {
                request.route == "nom/retention" -> ok(RETENTION)
                request.route == "nom/retention/archive" && archiveFails -> fail(400, "INVALID_RETENTION_MONTHS", "El cliente no tiene retención configurada.")
                request.route == "nom/retention/archive" -> ok(ARCHIVE)
                request.route == "nom/config" -> {
                    configCalls++
                    ok(NOM_CONFIG.replace("\"weekStartDay\":3", "\"weekStartDay\":${configCalls % 7}"))
                }
                else -> ok(NOM_CONFIG)
            }
        }
    }

    @Test
    fun laRetencionPendienteSeCargaAparteDeLaConfiguracion() = runTest {
        val mock = api()
        val vm = ConfigViewModel(SettingsApi(mock.client))
        vm.loadRetention()
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (vm.retention.value !is Slot.Ready) delay(10) }
        }
        assertEquals(12, assertIs<Slot.Ready<RetentionInfo>>(vm.retention.value).value.pending.punches)
    }

    @Test
    fun archivarAvisaYRecargaLaConfiguracion() = runTest {
        val mock = api()
        val vm = ConfigViewModel(SettingsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        val previous = vm.state.value.items
        vm.archive()
        val after = vm.awaitState { it.notice != null && it.settled() }
        assertEquals("Registros vencidos archivados. No se borró nada.", after.notice)
        awaitTrue { mock.requests.size == 3 }
        assertEquals(listOf(HttpMethod.Get, HttpMethod.Post, HttpMethod.Get), mock.requests.map { it.method })
        vm.awaitItemsReplaced(previous)
    }

    @Test
    fun siElApiRechazaElArchivadoSeMuestraSuMensaje() = runTest {
        val vm = ConfigViewModel(SettingsApi(api(archiveFails = true).client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.archive()
        val after = vm.awaitState { it.error != null && it.settled() }
        assertEquals("El cliente no tiene retención configurada.", after.error)
        assertTrue(after.notice == null)
    }
}
