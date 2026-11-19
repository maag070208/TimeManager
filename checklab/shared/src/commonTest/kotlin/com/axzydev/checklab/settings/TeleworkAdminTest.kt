package com.axzydev.checklab.settings

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.TELEWORK_REGISTRATIONS
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.client.request.HttpRequestData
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
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val POLICY = """{"teleworkPolicy":"## 1. Horario y distribución de la jornada\nHorario pactado.\n\n## 2. Desconexión digital\nDerecho a la desconexión.\n\n## 3. Riesgos ergonómicos\nRiesgos identificados.\n\n## 4. Equipo de trabajo\nEquipo entregado.\n\n## 5. Lactancia\nFacilidades.\n\n## 6. Reversibilidad a presencial\nProcedimiento.",
"disconnectPolicy":"Sin avisos fuera de la jornada.","equipmentPolicy":"Laptop y silla.","returnToOfficePolicy":"Aviso con 30 días.",
"privacyNotice":"Aviso vigente del cliente.","policyVersion":3,"privacyNoticeVersion":2,"policiesUpdatedAt":"2026-11-10T15:00:00.000Z","remotePunchEnabled":true}"""

private val CHECKLISTS = """[{"id":"c1","registrationId":"05d735e9","userId":"bf195869","userName":"Valeria Ibarra Contreras","kind":"PERIODIC",
"answers":{"1":"YES","2":"NO","3":"YES"},"completedAt":"2026-11-04T16:00:00.000Z"}]"""

private val CONTACTS = """[{"id":"x1","userId":"bf195869","userName":"Valeria Ibarra Contreras","contactedAt":"2026-11-05T02:00:00.000Z",
"channel":"CALL","reason":"Urgencia operativa","notifiedEmployee":true,"createdAt":"2026-11-05T02:00:01.000Z"}]"""

private val PEOPLE = """[{"id":"bf195869","name":"Valeria Ibarra Contreras","employeeNumber":"0143","active":true},
{"id":"u2","name":"Andrés Chávez Álvarez","employeeNumber":"0121","active":true}]"""

private val REGISTERED = """{"id":"r9","userId":"bf195869","userName":"Valeria Ibarra Contreras","mode":"HIBRIDO","status":"ACTIVE",
"homeAddress":"Calle 1","startedAt":"2026-11-18T15:00:00.000Z","endedAt":null,"consentAcceptedAt":null,"lastChecklist":null,"nextPeriodicDueAt":null}"""

private val ENDED = """{"id":"05d735e9","userId":"bf195869","userName":"Valeria Ibarra Contreras","mode":"REMOTO","status":"ENDED",
"homeAddress":"Av. Juárez 201","startedAt":"2026-11-02T15:00:00.000Z","endedAt":"2026-11-18T18:00:00.000Z","consentAcceptedAt":"2026-11-02T15:15:00.000Z","lastChecklist":null,"nextPeriodicDueAt":null}"""

private val CONTACT = """{"id":"x2","userId":"bf195869","userName":"Valeria Ibarra Contreras","contactedAt":"2026-11-18T03:00:00.000Z",
"channel":"MESSAGE","reason":"Cambio de guardia","notifiedEmployee":true,"createdAt":"2026-11-18T03:00:01.000Z"}"""

private fun teleworkMock(): MockApi {
    var policyCalls = 0
    return MockApi { request ->
    when (request.route) {
        "nom/telework/registrations" -> if (request.method == HttpMethod.Post) ok(REGISTERED) else ok(TELEWORK_REGISTRATIONS)
        "nom/telework/registrations/05d735e9" -> ok(ENDED)
        "nom/telework/policy" -> {
            policyCalls++
            ok(POLICY.replace("\"policyVersion\":3", "\"policyVersion\":${2 + policyCalls}"))
        }
        "nom/telework/checklists" -> ok(CHECKLISTS)
        "nom/telework/out-of-hours-contacts" -> if (request.method == HttpMethod.Post) ok(CONTACT) else ok(CONTACTS)
        "users/employees" -> ok(PEOPLE)
        else -> ok("{}")
    }
    }
}

class TeleworkApiTest {
    private val mock = teleworkMock()
    private val api = SettingsApi(mock.client)

    @Test
    fun laPoliticaYLosChecklistsSeLeenDelContratoReal() = runTest {
        val policy = api.teleworkPolicy()
        assertEquals(3, policy.policyVersion)
        assertEquals(2, policy.privacyNoticeVersion)
        assertTrue(policy.teleworkPolicy.orEmpty().contains("Desconexión"))
        val checklists = api.teleworkChecklists()
        assertEquals("PERIODIC", checklists.single().kind)
        assertEquals("NO", checklists.single().answers["2"])
        assertEquals("Valeria Ibarra Contreras", checklists.single().userName)
    }

    @Test
    fun lasComunicacionesFueraDeJornadaSeLeen() = runTest {
        val contact = api.outOfHoursContacts().single()
        assertEquals("CALL", contact.channel)
        assertEquals("Urgencia operativa", contact.reason)
        assertTrue(contact.notifiedEmployee)
    }

    @Test
    fun registrarTeletrabajoSoloMandaLoQueTrae() = runTest {
        val row = api.registerTelework(TeleworkRegistrationInput("bf195869", "HIBRIDO", "Calle 1"))
        assertEquals(HttpMethod.Post, mock.last.method)
        assertEquals("nom/telework/registrations", mock.last.route)
        assertEquals(setOf("userId", "mode", "homeAddress"), mock.last.bodyJson().keys)
        assertEquals(JsonPrimitive("HIBRIDO"), mock.last.bodyJson()["mode"])
        assertEquals("ACTIVE", row.status)
    }

    @Test
    fun laBajaSoloMandaElEstadoTerminado() = runTest {
        val row = api.updateTelework("05d735e9", TeleworkRegistrationUpdate(status = "ENDED"))
        assertEquals(HttpMethod.Patch, mock.last.method)
        assertEquals("nom/telework/registrations/05d735e9", mock.last.route)
        assertEquals(setOf("status"), mock.last.bodyJson().keys)
        assertEquals(JsonPrimitive("ENDED"), mock.last.bodyJson()["status"])
        assertEquals("ENDED", row.status)
    }

    @Test
    fun laComunicacionFueraDeJornadaMandaCanalYMotivo() = runTest {
        api.registerOutOfHoursContact(OutOfHoursContactInput("bf195869", "MESSAGE", "Cambio de guardia"))
        assertEquals("nom/telework/out-of-hours-contacts", mock.last.route)
        assertEquals(setOf("userId", "channel", "reason"), mock.last.bodyJson().keys)
        assertEquals(JsonPrimitive("MESSAGE"), mock.last.bodyJson()["channel"])
    }

    @Test
    fun elDirectorioDePersonasSeLeeParaLosSelectores() = runTest {
        val people = api.people()
        assertEquals(listOf("Valeria Ibarra Contreras", "Andrés Chávez Álvarez"), people.map { it.name })
        assertEquals("true", mock.last.url.parameters["includeInactive"])
    }
}

class TeleworkPolicyRulesTest {
    private val current = TeleworkPolicy(
        teleworkPolicy = "## 1. Horario\n\n## 2. Desconexión\n\n## 3. Riesgos\n\n## 4. Equipo\n\n## 5. Lactancia\n\n## 6. Reversibilidad",
        disconnectPolicy = "Sin avisos.",
        equipmentPolicy = "Laptop.",
        returnToOfficePolicy = "Aviso.",
        privacyNotice = "Aviso de privacidad vigente.",
    )

    @Test
    fun soloViajaLoQueCambioYElAvisoNuncaSeToca() {
        val unchanged = policyUpdateBody(current, TeleworkPolicyForm.from(current))
        assertTrue(unchanged.isEmpty())

        val form = TeleworkPolicyForm.from(current).copy(disconnectPolicy = "Sin avisos fuera de jornada.")
        val body = policyUpdateBody(current, form)
        assertEquals(setOf("disconnectPolicy"), body.keys)
        assertFalse(body.containsKey("privacyNotice"))
    }

    @Test
    fun laPoliticaDebeMencionarLasSeccionesObligatorias() {
        assertNull(teleworkPolicyProblem(current.teleworkPolicy.orEmpty(), current.teleworkPolicy))
        val missing = teleworkPolicyProblem("Solo habla del horario y el equipo.", current.teleworkPolicy)
        assertNotNull(missing)
        assertTrue(missing.contains("desconexión"))
        assertTrue(missing.contains("reversibilidad"))
        val complete = "Horario, Desconexión, Riesgos, Equipo, Lactancia y Reversibilidad a presencial."
        assertNull(teleworkPolicyProblem(complete, current.teleworkPolicy))
    }

    @Test
    fun losPendientesSonLosActivosSinInicialOPeriodicoVencido() {
        val data = TeleworkAdminData(
            registrations = listOf(
                TeleworkRegistration(id = "r1", userName = "A", status = "ACTIVE", lastChecklist = null),
                TeleworkRegistration(
                    id = "r2",
                    userName = "B",
                    status = "ACTIVE",
                    lastChecklist = TeleworkChecklistRef("PERIODIC", "2025-11-01T00:00:00.000Z"),
                    nextPeriodicDueAt = "2026-11-01T00:00:00.000Z",
                ),
                TeleworkRegistration(
                    id = "r3",
                    userName = "C",
                    status = "ACTIVE",
                    lastChecklist = TeleworkChecklistRef("PERIODIC", "2026-11-01T00:00:00.000Z"),
                    nextPeriodicDueAt = "2027-11-01T00:00:00.000Z",
                ),
                TeleworkRegistration(id = "r4", userName = "D", status = "ENDED", lastChecklist = null),
            ),
        )
        val pending = pendingChecklists(data, "2026-11-18")
        assertEquals(listOf("r1", "r2"), pending.map { it.registration.id })
        assertEquals("Sin checklist inicial", pending[0].reason)
        assertTrue(pending[1].reason.startsWith("Revisión periódica vencida"))
    }

    @Test
    fun lasEtiquetasSonLasDeLaWeb() {
        assertEquals("Híbrido", teleworkModeLabel("HIBRIDO"))
        assertEquals("Terminado", teleworkStatusLabel("ENDED"))
        assertEquals("Periódico", checklistKindLabel("PERIODIC"))
        assertEquals("Mensaje", contactChannelLabel("MESSAGE"))
    }
}

/** Espera a que el estado del ViewModel cumpla [done]; el MockEngine responde en otro hilo. */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitState(
    done: (ListState<T>) -> Boolean,
): ListState<T> = withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private fun <T> ListState<T>.settled() = items !is Slot.Loading && !busy

/** Espera a que una recarga termine (el ViewModel no marca `busy` al recargar). */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitItemsReplaced(previous: Slot<T>) =
    awaitState { it.items !== previous }


private fun MockApi.lastWith(method: HttpMethod, route: String): HttpRequestData = requests.last { it.method == method && it.route == route }

@OptIn(ExperimentalCoroutinesApi::class)
class TeleworkAdminViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun laPantallaCargaRegistrosPoliticaChecklistsYContactos() = runTest {
        val mock = teleworkMock()
        val vm = TeleworkAdminViewModel(SettingsApi(mock.client))
        vm.load()
        assertTrue(vm.awaitState { it.settled() }.items is Slot.Ready)
        val data = (vm.state.value.items as Slot.Ready<TeleworkAdminData>).value
        assertEquals(1, data.registrations.size)
        assertEquals(3, data.policy.policyVersion)
        assertEquals(1, data.checklists.size)
        assertEquals(1, data.contacts.size)
    }

    @Test
    fun publicarLaPoliticaAvisaYRecarga() = runTest {
        val mock = teleworkMock()
        val vm = TeleworkAdminViewModel(SettingsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        val previous = vm.state.value.items
        vm.savePolicy(policyUpdateBody(TeleworkPolicy(), TeleworkPolicyForm("x", "", "", "")))
        val after = vm.awaitState { it.notice != null && it.settled() }
        assertEquals("Política publicada; el personal la verá de nuevo.", after.notice)
        assertNotNull(mock.requests.firstOrNull { it.method == HttpMethod.Put && it.route == "nom/telework/policy" })
        vm.awaitItemsReplaced(previous)
    }

    @Test
    fun laBajaDeTeletrabajoHacePatchYRecarga() = runTest {
        val mock = teleworkMock()
        val vm = TeleworkAdminViewModel(SettingsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        val previous = vm.state.value.items
        vm.end("05d735e9")
        val after = vm.awaitState { it.notice != null && it.settled() }
        assertEquals("Baja de teletrabajo registrada; el historial se conserva.", after.notice)
        val patch = mock.lastWith(HttpMethod.Patch, "nom/telework/registrations/05d735e9")
        assertEquals(JsonPrimitive("ENDED"), patch.bodyJson()["status"])
        vm.awaitItemsReplaced(previous)
    }

    @Test
    fun elBuscadorDePersonasFiltraPorNombreYNumero() = runTest {
        val mock = teleworkMock()
        val vm = TeleworkAdminViewModel(SettingsApi(mock.client))
        vm.loadPeople()
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (vm.people.value.isEmpty()) delay(10) } }
        vm.searchPeople("val")
        assertEquals(listOf("bf195869"), vm.matches.value.map { it.id })
        vm.searchPeople("0121")
        assertEquals(listOf("u2"), vm.matches.value.map { it.id })
        vm.searchPeople("v")
        assertTrue(vm.matches.value.isEmpty())
    }
}
