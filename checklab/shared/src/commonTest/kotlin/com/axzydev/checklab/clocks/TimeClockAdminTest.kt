package com.axzydev.checklab.clocks

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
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
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ZONE = "America/Mexico_City"
private const val SERIAL = "MOCK-SERIAL-0001"
private const val PEOPLE_ROUTE = "time-clock/clocks/$SERIAL/people"

/** Servidor falso con la forma real de `time-clock`; cada prueba mira las peticiones recibidas. */
private fun adminMock(): MockApi = MockApi { request ->
    val path = request.route
    when {
        path == "time-clock/summary" -> ok(CLOCK_SUMMARY_ADMIN)
        path == "time-clock/status" -> ok(CLOCK_STATUS)
        path == "time-clock/sync" -> ok(CLOCK_PROGRESS)
        path == "time-clock/clocks" -> ok(CLOCK_REGISTER_RESULT)
        path == "time-clock/clocks/$SERIAL" -> ok(CLOCK_REGISTER_RESULT)
        path == "time-clock/clocks/$SERIAL/settings" -> ok(CLOCK_SETTINGS)
        path == "time-clock/clocks/$SERIAL/events" -> ok(CLOCK_SYNC_HISTORY)
        path.endsWith("/inspect/overview") -> ok(CLOCK_INSPECT_OVERVIEW)
        path.endsWith("/inspect/users") -> ok(CLOCK_INSPECT_USERS)
        path.endsWith("/inspect/cards") -> ok(CLOCK_INSPECT_CARDS)
        path.endsWith("/inspect/events") -> ok(CLOCK_INSPECT_EVENTS)
        path.endsWith("/inspect/camera") -> ok(CLOCK_INSPECT_CAMERA)
        path == "time-clock/clocks/$SERIAL/key" -> ok(CLOCK_API_KEY)
        path == "time-clock/employees/query" -> ok(CLOCK_EMPLOYEES_PAGE)
        path == "time-clock/employees/link-suggested" -> ok("""{"linkedCount":2}""")
        path.startsWith("time-clock/employees/") -> ok(CLOCK_LINK_RESULT)
        path == "users/employees" -> ok(CLOCK_SYSTEM_USERS)
        path == PEOPLE_ROUTE -> ok(CLOCK_PEOPLE)
        path.startsWith("$PEOPLE_ROUTE/") && path.endsWith("/cards") -> ok("""{"cardNo":"1002"}""")
        path.startsWith("$PEOPLE_ROUTE/") -> ok("""{"employeeNumber":"0121"}""")
        path.startsWith("time-clock/clocks/$SERIAL/cards/") -> ok("""{"cardNo":"1001"}""")
        path == "time-clock/people/unified" -> ok(CLOCK_UNIFIED)
        path == "time-clock/roster" -> ok(CLOCK_ROSTER)
        path == "time-clock/roster/run" -> ok(CLOCK_ROSTER_RUN)
        path.startsWith("time-clock/roster/employees/") -> ok("""{"employeeNumber":"0127"}""")
        path == "time-clock/removal-categories" -> ok(CLOCK_REMOVAL_CATEGORIES)
        else -> ok("{}")
    }
}

private fun adminApi(api: MockApi) = TimeClockAdminApi(api.client)

// ── Contrato del API ────────────────────────────────────────────────────────

class ClockAdminDashboardApiTest {
    @Test
    fun elEstadoTraeLosEquiposConSusCredencialesYUltimaCorrida() = runTest {
        val api = adminMock()
        val status = adminApi(api).status()
        assertTrue(status.configured)
        val first = status.devices.first()
        assertEquals(SERIAL, first.clockSerial)
        assertEquals("Andén 3 · Entrada de personal", first.name)
        assertTrue(first.countsAttendance)
        assertFalse(first.writeEnabled)
        assertEquals("admin", first.username)
        assertTrue(first.hasCredentials)
        assertTrue(first.lastRun?.ok == true)
        val second = status.devices.last()
        assertFalse(second.countsAttendance)
        assertEquals("connect ECONNREFUSED", second.lastRun?.error)
    }

    @Test
    fun elResumenTraeAlertasPadronYChecadasDeHoy() = runTest {
        val api = adminMock()
        val summary = adminApi(api).summary()
        assertEquals("America/Mexico_City", summary.timezone)
        assertEquals(2, summary.roster.unlinked)
        assertEquals(1, summary.roster.pendingRemovals)
        assertEquals(listOf("UNLINKED", "PENDING_REMOVALS"), summary.alerts.map { it.code })
        val clock = summary.clocks.first()
        assertEquals("ONLINE", clock.connection)
        assertEquals(3, clock.punchesToday)
        assertEquals(2, clock.recentPunches.size)
        assertEquals("FACE", clock.recentPunches.first().method)
        assertEquals("NO_RESPONSE", summary.clocks.last().connection)
    }

    @Test
    fun sincronizarEsUnPostYCortaConElProgreso() = runTest {
        val api = adminMock()
        val progress = adminApi(api).sync()
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/sync", api.last.route)
        assertEquals(120, progress.readCount)
        assertEquals(880, progress.remaining)
    }

    @Test
    fun elAltaMandaSoloLoCapturadoYNoMandaCredencialesVacias() = runTest {
        val api = adminMock()
        val device = adminApi(api).register(RegisterClockInput("192.168.1.150", name = "Bodega", countsAttendance = true))
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/clocks", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("192.168.1.150"), body["url"])
        assertEquals(JsonPrimitive("Bodega"), body["name"])
        assertEquals(JsonPrimitive(true), body["countsAttendance"])
        assertFalse("username" in body.keys, "sin usuario no se manda la clave")
        assertFalse("password" in body.keys)
        assertEquals("MOCK-SERIAL-0003", device.clockSerial)
    }

    @Test
    fun editarSoloMandaLosCambiosYLaBajaEsUnDelete() = runTest {
        val api = adminMock()
        adminApi(api).updateClock(SERIAL, UpdateClockInput(name = "Andén 3", writeEnabled = true))
        assertEquals(HttpMethod.Patch, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("Andén 3"), body["name"])
        assertEquals(JsonPrimitive(true), body["writeEnabled"])
        assertFalse("countsAttendance" in body.keys)

        adminApi(api).retireClock(SERIAL)
        assertEquals(HttpMethod.Delete, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL", api.last.route)
    }

    @Test
    fun laConfiguraciónYElHistorialSeLeenDelEquipo() = runTest {
        val api = adminMock()
        val config = adminApi(api).clockSettings(SERIAL)
        assertEquals("time-clock/clocks/$SERIAL/settings", api.last.route)
        assertEquals("DS-K1T343", config.device.model)
        assertEquals(3, config.hour?.driftSeconds)
        assertEquals(43, config.people?.total)
        assertEquals(40, config.people?.withFace)

        val history = adminApi(api).clockEvents(SERIAL)
        assertEquals("time-clock/clocks/$SERIAL/events", api.last.route)
        assertEquals("50", api.last.url.parameters["limit"])
        assertEquals(2, history.summary.attempts)
        assertEquals(1, history.summary.failCount)
        assertEquals(listOf("MANUAL", "AUTO"), history.events.map { it.trigger })
    }

    @Test
    fun laApiKeySeGeneraYSeMuestraUnaVez() = runTest {
        val api = adminMock()
        val key = adminApi(api).rotateApiKey(SERIAL)
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL/key", api.last.route)
        assertEquals("tmc_live_abc123", key.apiKey)
        assertEquals("tmc_live", key.prefix)
    }

    @Test
    fun laInspecciónLeeTodoDelRelojConSuRangoDeDías() = runTest {
        val api = adminMock()
        val overview = adminApi(api).inspectOverview(SERIAL)
        assertEquals("time-clock/clocks/$SERIAL/inspect/overview", api.last.route)
        assertEquals("DS-K1T343", overview.device.model)
        assertEquals(43, overview.counts.userNumber)

        assertEquals(2, adminApi(api).inspectUsers(SERIAL).people.size)
        assertEquals("1001", adminApi(api).inspectCards(SERIAL).cards.first().cardNo)

        val events = adminApi(api).inspectEvents(SERIAL, days = 7)
        assertEquals("time-clock/clocks/$SERIAL/inspect/events", api.last.route)
        assertEquals("7", api.last.url.parameters["days"])
        assertEquals(75, events.events.first().minor)

        val camera = adminApi(api).inspectCamera(SERIAL)
        assertEquals("time-clock/clocks/$SERIAL/inspect/camera", api.last.route)
        assertEquals("http", camera.playback.mode)
    }
}

class ClockAdminEmployeesApiTest {
    @Test
    fun laTablaDeNumerosMandaFiltrosYLeeVinculoYSugerencia() = runTest {
        val api = adminMock()
        val page = adminApi(api).employees(
            1,
            200,
            mapOf("q" to JsonPrimitive("0121"), "status" to JsonPrimitive("UNLINKED")),
        )
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/employees/query", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive(1), body["page"])
        assertEquals(JsonPrimitive(200), body["limit"])
        val filters = body["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("0121"), filters["q"])
        assertEquals(JsonPrimitive("UNLINKED"), filters["status"])

        assertEquals(3, page.total)
        assertEquals(1, page.summary.linkedCount)
        assertEquals(1, page.summary.registrationSuggestions)
        val row = page.data[1]
        assertNull(row.link)
        assertEquals("HIGH", row.suggestion?.confidence)
        assertEquals(2, missingLinkCount(page.data))
    }

    @Test
    fun vincularDesvincularYSugerenciasUsanSusRutas() = runTest {
        val api = adminMock()
        val linked = adminApi(api).linkEmployee("0127", "u2")
        assertEquals(HttpMethod.Put, api.last.method)
        assertEquals("time-clock/employees/0127", api.last.route)
        assertEquals(JsonPrimitive("u2"), api.last.bodyJson()["userId"])
        assertEquals("Guadalupe Ramírez Rodríguez", linked.link?.name)

        adminApi(api).unlinkEmployee("0127")
        assertEquals(HttpMethod.Delete, api.last.method)
        assertEquals("time-clock/employees/0127", api.last.route)

        val result = adminApi(api).linkSuggested()
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/employees/link-suggested", api.last.route)
        assertEquals(2, result.linkedCount)

        val users = adminApi(api).systemUsers()
        assertEquals("users/employees", api.last.route)
        assertEquals(listOf("u1", "u2", "u3"), users.map { it.id })
        assertFalse(users.last().active)
    }
}

class ClockAdminPeopleAndRosterApiTest {
    @Test
    fun lasPersonasDelRelojSeLeenYSeEscribenConSusRutas() = runTest {
        val api = adminMock()
        val people = adminApi(api).people(SERIAL)
        assertEquals("time-clock/clocks/$SERIAL/people", api.last.route)
        assertEquals(listOf("1001"), people.people.first().cards)

        adminApi(api).createPerson(SERIAL, ClockPersonInput("0200", "Nueva Persona", "female"))
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("0200"), body["employeeNumber"])
        assertEquals(JsonPrimitive("Nueva Persona"), body["name"])
        assertEquals(JsonPrimitive("female"), body["gender"])

        adminApi(api).renamePerson(SERIAL, "0121", "Andrés Chávez")
        assertEquals(HttpMethod.Patch, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL/people/0121", api.last.route)
        assertEquals(JsonPrimitive("Andrés Chávez"), api.last.bodyJson()["name"])

        adminApi(api).removePerson(SERIAL, "0121")
        assertEquals(HttpMethod.Delete, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL/people/0121", api.last.route)

        adminApi(api).addCard(SERIAL, "0121", "1002")
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL/people/0121/cards", api.last.route)
        assertEquals(JsonPrimitive("1002"), api.last.bodyJson()["cardNo"])

        adminApi(api).removeCard(SERIAL, "1001")
        assertEquals(HttpMethod.Delete, api.last.method)
        assertEquals("time-clock/clocks/$SERIAL/cards/1001", api.last.route)
    }

    @Test
    fun laVistaUnificadaJuntaLasPersonasDeTodosLosRelojes() = runTest {
        val api = adminMock()
        val unified = adminApi(api).unifiedPeople()
        assertEquals("time-clock/people/unified", api.last.route)
        assertEquals(2, unified.clocks.size)
        assertEquals("connect ECONNREFUSED", unified.clocks.last().error)
        assertEquals(listOf(SERIAL, "MOCK-SERIAL-0002"), unified.people.last().presentIn)
    }

    @Test
    fun elPadronTraeCorridaPendientesReaparecidosYTodoSeAcciona() = runTest {
        val api = adminMock()
        val roster = adminApi(api).roster()
        assertEquals("time-clock/roster", api.last.route)
        assertEquals("MANUAL", roster.lastRun?.trigger)
        assertEquals(1, roster.pendingRemovals.size)
        assertEquals("0127", roster.pendingRemovals.first().employeeNumber)
        assertEquals(1, roster.reappeared.size)
        assertEquals(listOf("0999"), roster.unlinked.map { it.employeeNumber })

        val result = adminApi(api).runRoster()
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/roster/run", api.last.route)
        assertEquals(1, result.removalPending)

        adminApi(api).applyRemoval("0127", RosterRemovalInput("cat1", "Renuncia voluntaria", notifyUser = true))
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/roster/employees/0127/removal", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("cat1"), body["categoryId"])
        assertEquals(JsonPrimitive("Renuncia voluntaria"), body["reason"])
        assertEquals(JsonPrimitive(true), body["notifyUser"])

        adminApi(api).dismissRemoval("0127")
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals("time-clock/roster/employees/0127/dismiss", api.last.route)

        val categories = adminApi(api).removalCategories()
        assertEquals("time-clock/removal-categories", api.last.route)
        assertEquals(listOf("Renuncia", "Abandono de empleo"), categories.map { it.name })
    }

    @Test
    fun unErrorDelApiLlegaConSuMensajeYSuCodigo() = runTest {
        val api = MockApi { fail(502, "TIME_CLOCK_INVALID_CREDENTIALS", "El reloj rechazó el usuario o la contraseña") }
        val error = assertFailsWith<ApiException> { adminApi(api).sync() }
        assertEquals("TIME_CLOCK_INVALID_CREDENTIALS", error.code)
        assertEquals("El reloj rechazó el usuario o la contraseña", error.message)
    }
}

// ── Reglas puras ────────────────────────────────────────────────────────────

class ClockAdminLabelsTest {
    @Test
    fun laConexionYLaSincronizacionTienenSuEtiqueta() {
        assertEquals("En línea", connectionLabel("ONLINE"))
        assertEquals("Sin conexión", connectionLabel("NO_RESPONSE"))
        assertEquals("Credenciales rechazadas", connectionLabel("PAUSED_CREDENTIALS"))
        assertEquals("Sin leer", connectionLabel("NOT_READ"))
        assertEquals(AttendanceTone.Bad, connectionTone("NO_RESPONSE"))
        assertEquals(AttendanceTone.Good, connectionTone("ONLINE"))

        val synced = TimeClockDevice(clockSerial = "s", syncedAt = "2026-11-18T14:47:39.972Z")
        assertEquals("Sincronizada", deviceSyncLabel(synced))
        assertEquals(AttendanceTone.Good, deviceSyncTone(synced))
        assertEquals("Sincronizando ahora", deviceSyncLabel(synced.copy(inProgress = ClockProgress(readCount = 2))))
        assertEquals("Sincronización pausada por credenciales", deviceSyncLabel(synced.copy(pausedByCredentials = true)))
        assertEquals(
            "El último intento falló",
            deviceSyncLabel(synced.copy(lastRun = ClockRun(ok = false, startedAt = "2026-11-18T14:45:00Z"))),
        )
        assertEquals("Sin sincronizar", deviceSyncLabel(TimeClockDevice(clockSerial = "s")))

        assertEquals("Manual", triggerLabel("MANUAL"))
        assertEquals("Importación", triggerLabel("IMPORT"))
        assertEquals("Rostro", minorLabel(75))
        assertEquals("Reloj sin respuesta", clockAlertText("NO_RESPONSE"))
        assertEquals("UNKNOWN_CODE", clockAlertText("UNKNOWN_CODE"))
    }

    @Test
    fun losFormulariosValidanAntesDeLlamarAlApi() {
        assertNull(validateClockUrl("192.168.1.10"))
        assertNull(validateClockUrl("https://reloj.local"))
        assertEquals("Escribe la dirección del reloj (IP o URL).", validateClockUrl("  "))
        assertTrue(validateClockUrl("ftp://reloj")!!.startsWith("Solo se admite"))
        assertEquals("Escribe un nombre para identificar el reloj.", validateClockName(" "))
        assertTrue(validateClockName("x".repeat(81))!!.startsWith("El nombre admite"))
        assertNull(validateEmployeeNumber("0121"))
        assertTrue(validateEmployeeNumber("12 21")!!.startsWith("Solo letras"))
        assertTrue(validateEmployeeNumber("a".repeat(33))!!.startsWith("Solo letras"))
        assertEquals("Escribe el nombre completo (mínimo 2 caracteres).", validatePersonName("A"))
        assertNull(validateCardNumber("1001"))
        assertEquals("Solo dígitos, hasta 20.", validateCardNumber("10-01"))
        assertEquals("Explica el motivo (mínimo 3 caracteres).", validateRemovalReason(" x "))
        assertNull(validateRemovalReason("Renuncia"))
        assertEquals("Escribe la contraseña del reloj.", validateClockPassword("admin", ""))
        assertEquals("Escribe el usuario del reloj.", validateClockPassword("", "secreta"))
        assertNull(validateClockPassword("", ""))
        assertNull(validateClockPassword("admin", "secreta"))
    }

    @Test
    fun lasDiferenciasSeCuentanYSeComparanSinAcentos() {
        val rows = listOf(
            ClockEmployee("0121", "ANDRES", link = ClockUserRef("u1", "Andrés")),
            ClockEmployee("0127", "GUADA", suggestion = ClockEmployeeSuggestion("u2", "Guadalupe", confidence = "HIGH")),
            ClockEmployee("0999", "NADIE"),
        )
        val assigned = assignmentByUser(rows)
        assertEquals(listOf("0121"), assigned["u1"])
        assertEquals(2, missingLinkCount(rows))
        assertEquals("Linked", clockEmployeeStatus(rows[0]))
        assertEquals("Sugerencia", clockEmployeeStatusLabel(rows[1]))
        assertEquals("Sin vincular", clockEmployeeStatusLabel(rows[2]))

        val users = listOf(
            ClockSystemUser("u1", "Andrés", "0121"),
            ClockSystemUser("u2", "Guadalupe", "0127"),
            ClockSystemUser("u3", "Libre", "0300"),
            ClockSystemUser("u4", "Inactiva", "0400", active = false),
        )
        assertEquals(listOf("u2", "u3"), freePeople(users, assigned).map { it.id }, "una sugerencia no es un vínculo")
        assertTrue(matchesQuery("ANDRÉS Chávez", "andres"))
        assertTrue(matchesQuery("Peña", "pena"))
        assertFalse(matchesQuery("Ana", "beto"))
    }

    @Test
    fun losResumenesSeLeenEnEspanol() {
        val run = RosterRunResult(
            ok = true,
            added = 2,
            removalPending = 1,
            reappeared = 3,
            newCount = 0,
        )
        assertEquals("0 personas en el reloj · 2 nueva(s) al padrón · 1 baja(s) por confirmar · 3 reaparición(es)", rosterRunText(run))
        val status = TimeClockStatus(
            devices = listOf(
                TimeClockDevice(clockSerial = "a", lastRun = ClockRun(ok = true)),
                TimeClockDevice(clockSerial = "b", lastRun = ClockRun(ok = false)),
            ),
        )
        assertEquals("2 relojes · 1 al día · 1 con fallo", devicesSyncSummary(status))
        assertEquals("", devicesSyncSummary(TimeClockStatus()))
    }
}

// ── ViewModels ──────────────────────────────────────────────────────────────

private suspend fun <T> StateFlow<T>.awaitValue(done: (T) -> Boolean): T =
    withContext(Dispatchers.Default) { withTimeout(5_000) { first(done) } }

private suspend fun awaitUntil(condition: () -> Boolean) =
    withContext(Dispatchers.Default) { withTimeout(5_000) { while (!condition()) delay(10) } }

@OptIn(ExperimentalCoroutinesApi::class)
class ClocksAdminViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun elDashboardPideEstadoYResumenJuntos() = runTest {
        val api = adminMock()
        val vm = ClocksAdminViewModel(adminApi(api)) { ZONE }
        val state = vm.state.awaitValue { !it.loading }
        assertEquals(setOf("time-clock/status", "time-clock/summary"), api.requests.map { it.route }.toSet())
        assertEquals(2, state.status?.devices?.size)
        assertEquals(2, state.summary?.roster?.unlinked)
        assertNull(state.error)
    }

    @Test
    fun sincronizarProbarConexionYRecargarActualizanElPanel() = runTest {
        val api = adminMock()
        val vm = ClocksAdminViewModel(adminApi(api)) { ZONE }
        vm.state.awaitValue { !it.loading }

        vm.syncNow()
        val syncing = vm.state.awaitValue { it.notice != null && !it.busy }
        assertTrue(api.requests.any { it.route == "time-clock/sync" && it.method == HttpMethod.Post })
        assertTrue(syncing.notice!!.startsWith("Sincronización"))
        awaitUntil {
            api.requests.count { it.route == "time-clock/status" } >= 2 &&
                api.requests.count { it.route == "time-clock/summary" } >= 2
        }

        vm.testConnection(SERIAL)
        val tested = vm.state.awaitValue { it.connectionChecks[SERIAL]?.testing == false }
        assertTrue(tested.connectionChecks.getValue(SERIAL).ok)
        assertTrue(api.requests.any { it.route.endsWith("/inspect/overview") })
    }

    @Test
    fun darDeBajaElRelojEsUnDeleteYRecargaElDashboard() = runTest {
        val api = adminMock()
        val vm = ClocksAdminViewModel(adminApi(api)) { ZONE }
        vm.state.awaitValue { !it.loading }
        var closed = false
        vm.retireClock(SERIAL) { closed = true }
        val done = vm.state.awaitValue { it.notice != null && !it.busy }
        assertTrue(closed)
        assertTrue(done.notice!!.contains("baja"))
        assertTrue(api.requests.any { it.route == "time-clock/clocks/$SERIAL" && it.method == HttpMethod.Delete })
        awaitUntil {
            api.requests.count { it.route == "time-clock/status" } >= 2 &&
                api.requests.count { it.route == "time-clock/summary" } >= 2
        }
    }

    @Test
    fun laConfiguracionYElHistorialSeCachanParaLaHoja() = runTest {
        val api = adminMock()
        val vm = ClocksAdminViewModel(adminApi(api)) { ZONE }
        vm.state.awaitValue { !it.loading }
        vm.loadSettings(SERIAL)
        val withSettings = vm.state.awaitValue { it.configs[SERIAL]?.data != null }
        assertEquals("DS-K1T343", withSettings.configs.getValue(SERIAL).data?.device?.model)
        vm.loadHistory(SERIAL)
        val withHistory = vm.state.awaitValue { it.history != null }
        assertEquals(2, withHistory.history?.summary?.attempts)
    }
}

class ClockPeopleViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun lasPersonasYLaVistaUnificadaSeLeenAlEntrar() = runTest {
        val api = adminMock()
        val vm = ClockPeopleViewModel(adminApi(api)) { ZONE }
        val state = vm.state.awaitValue { !it.loading && it.people != null }
        assertEquals(SERIAL, state.serial)
        val people = state.people ?: error("sin personas")
        assertEquals(2, people.people.size)
        assertEquals("1001", people.people.first().cards.first())
        assertEquals(2, state.unified?.people?.size)
        assertTrue(api.requests.any { it.route == "time-clock/people/unified" })
    }

    @Test
    fun elAltaMandaLosCamposYLoAvisa() = runTest {
        val api = adminMock()
        val vm = ClockPeopleViewModel(adminApi(api)) { ZONE }
        vm.state.awaitValue { !it.loading && it.people != null }
        var closed = false
        vm.create(ClockPersonInput("0200", "Nueva Persona", "female")) { closed = true }
        val done = vm.state.awaitValue { it.notice != null && !it.busy }
        assertTrue(closed)
        assertTrue(done.notice!!.contains("alta"))
        val create = api.requests.first { it.route == PEOPLE_ROUTE && it.method == HttpMethod.Post }
        val body = create.bodyJson()
        assertEquals(JsonPrimitive("0200"), body["employeeNumber"])
        assertEquals(JsonPrimitive("female"), body["gender"])
        awaitUntil {
            api.requests.count { it.route == PEOPLE_ROUTE } >= 2 &&
                api.requests.count { it.route == "time-clock/people/unified" } >= 2
        }
    }
}

class ClockEmployeesViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun elFiltroViajaAlApiYVincularMandaElUsuario() = runTest {
        val api = adminMock()
        val vm = ClockEmployeesViewModel(adminApi(api)) { ZONE }
        val state = vm.state.awaitValue { !it.loading }
        assertEquals(3, state.rows.size)
        assertEquals(3, state.users.size, "el selector trae a todas las personas activas")

        vm.setStatus("UNLINKED")
        vm.state.awaitValue { !it.loading }
        val request = api.requests.last { it.route == "time-clock/employees/query" }
        assertEquals(JsonPrimitive("UNLINKED"), request.bodyJson()["filters"]!!.jsonObject["status"])

        vm.link("0999", "u1")
        val linked = vm.state.awaitValue { it.savingNumber == null && !it.busy && it.notice != null }
        assertEquals("Vínculo actualizado.", linked.notice)
        val put = api.requests.first { it.route == "time-clock/employees/0999" && it.method == HttpMethod.Put }
        assertEquals(JsonPrimitive("u1"), put.bodyJson()["userId"])
        awaitUntil {
            api.requests.count { it.route == "time-clock/employees/query" } >= 3 &&
                api.requests.count { it.route == "users/employees" } >= 3
        }
    }
}

class ClockRosterViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun elPadronSeLeeYLasAccionesLlevanSuMotivo() = runTest {
        val api = adminMock()
        val vm = ClockRosterViewModel(adminApi(api)) { ZONE }
        val state = vm.state.awaitValue { !it.loading }
        assertEquals(1, state.roster?.pendingRemovals?.size)
        assertEquals(listOf("Renuncia", "Abandono de empleo"), state.categories.map { it.name })

        vm.runRoster()
        val ran = vm.state.awaitValue { it.notice != null && !it.busy }
        assertTrue(ran.notice!!.startsWith("Padrón revisado"))
        assertEquals(1, ran.lastResult?.removalPending)
        awaitUntil {
            api.requests.count { it.route == "time-clock/roster" } >= 2 &&
                api.requests.count { it.route == "time-clock/removal-categories" } >= 2
        }

        vm.applyRemoval("0127", RosterRemovalInput("cat1", "Renuncia voluntaria", notifyUser = true)) {}
        vm.state.awaitValue { it.notice == "Baja aplicada con su motivo." && !it.busy }
        val removal = api.requests.first { it.route == "time-clock/roster/employees/0127/removal" }
        val body = removal.bodyJson()
        assertEquals(JsonPrimitive("cat1"), body["categoryId"])
        assertEquals(JsonPrimitive(true), body["notifyUser"])
        awaitUntil {
            api.requests.count { it.route == "time-clock/roster" } >= 3 &&
                api.requests.count { it.route == "time-clock/removal-categories" } >= 3
        }
    }
}

class ClockInspectViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun laInspeccionLeeTodoEnParaleloYCambiaElRangoDeDias() = runTest {
        val api = adminMock()
        val vm = ClockInspectViewModel(adminApi(api)) { ZONE }
        val state = vm.state.awaitValue { !it.loading && it.overview != null }
        assertEquals(SERIAL, state.serial)
        assertEquals(43, state.overview?.counts?.userNumber)
        assertEquals(2, state.users?.shown)
        assertEquals(2, state.events?.shown)
        assertEquals("http", state.camera?.playback?.mode)
        assertEquals(
            setOf(
                "time-clock/clocks/$SERIAL/inspect/overview",
                "time-clock/clocks/$SERIAL/inspect/users",
                "time-clock/clocks/$SERIAL/inspect/cards",
                "time-clock/clocks/$SERIAL/inspect/events",
                "time-clock/clocks/$SERIAL/inspect/camera",
            ),
            api.requests.map { it.route }.filter { it.contains("/inspect/") }.toSet(),
        )

        vm.setDays(7)
        val updated = vm.state.awaitValue { !it.loading && it.days == 7 }
        assertEquals(7, updated.days)
        awaitUntil {
            api.requests.count { it.route.endsWith("/inspect/events") } == 2 &&
                api.requests.count { it.route.endsWith("/inspect/overview") } == 2 &&
                api.requests.count { it.route.endsWith("/inspect/users") } == 2 &&
                api.requests.count { it.route.endsWith("/inspect/cards") } == 2 &&
                api.requests.count { it.route.endsWith("/inspect/camera") } == 2
        }
        assertEquals("7", api.requests.last { it.route.endsWith("/inspect/events") }.url.parameters["days"])
    }
}
