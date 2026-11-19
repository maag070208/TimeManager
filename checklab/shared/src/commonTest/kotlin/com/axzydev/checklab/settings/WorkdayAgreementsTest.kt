package com.axzydev.checklab.settings

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * Respuestas reales de `GET /nom/record-agreements` recortadas a dos acuerdos:
 * uno esperando la firma de la empresa y otro ya firmado por las dos partes.
 */
private val RECORD_AGREEMENTS = """
[{"id":"r1","tenantId":"t1","userId":"u2","methods":["CLOCK","REMOTE"],"roundingPolicy":"Al minuto","correctionRules":"Reportar en Mi jornada",
"textVersion":2,"acceptedAt":"2026-11-10T15:00:00.000Z","acceptedIp":"187.190.124.87","acceptedHash":"abc123",
"employerAcceptedAt":null,"employerAcceptedIp":null,"employerAcceptedHash":null,
"user":{"name":"Andrés Chávez Álvarez","employeeNumber":"0121"},"createdAt":"2026-11-10T14:00:00.000Z","updatedAt":"2026-11-10T15:00:00.000Z"},
{"id":"r2","tenantId":"t1","userId":"u3","methods":["ACCESS"],"roundingPolicy":null,"correctionRules":null,
"textVersion":1,"acceptedAt":"2026-11-09T16:00:00.000Z","acceptedHash":"def456",
"employerAcceptedAt":"2026-11-10T14:30:00.000Z","employerAcceptedHash":"ghi789",
"user":{"name":"Guadalupe Isabel Ramírez Rodríguez","employeeNumber":"0127"}}]
""".trimIndent()

private val SIGNED = """
{"id":"r1","tenantId":"t1","userId":"u2","methods":["CLOCK","REMOTE"],"roundingPolicy":"Al minuto","correctionRules":"Reportar en Mi jornada",
"textVersion":2,"acceptedAt":"2026-11-10T15:00:00.000Z","acceptedHash":"abc123",
"employerAcceptedAt":"2026-11-10T16:00:00.000Z","employerAcceptedHash":"xyz987","employerAcceptedById":"u1"}
""".trimIndent()

private val PRIVACY_CONSENTS = """
{"notice":"Aviso de privacidad para el personal de Altamira Logística","version":3,"updatedAt":"2026-11-12T18:00:00.000Z",
"accepted":1,"pending":1,
"people":[{"userId":"u2","name":"Andrés Chávez Álvarez","employeeNumber":"0121","acceptedAt":"2026-11-12T19:00:00.000Z"},
{"userId":"u3","name":"Guadalupe Isabel Ramírez Rodríguez","employeeNumber":"0127","acceptedAt":null}]}
""".trimIndent()

private val PRIVACY_TEMPLATE = """
{"template":"Aviso de privacidad para el personal de [Razón social del empleador]\n\n1. Responsable. [Razón social], con domicilio en [domicilio]…"}
""".trimIndent()

/** Aviso de más de 200 caracteres: el mismo mínimo que exige la web. */
private val LONG_NOTICE =
    "Aviso de privacidad para el personal de Altamira Logística. " +
        "Tratamos tus datos personales conforme a la LFPDPPP. ".repeat(4) +
        "Puedes ejercer tus derechos escribiendo a privacidad@altamira-logistica.test."

private val POLICY_SAVED = """
{"privacyNotice":"Aviso de privacidad para el personal de Altamira Logística","policyVersion":2,"privacyNoticeVersion":4,
"policiesUpdatedAt":"2026-11-18T20:00:00.000Z"}
""".trimIndent()

class WorkdayAgreementsApiTest {
    private val client = MockApi { request ->
        when (request.route) {
            "nom/record-agreements" -> ok(RECORD_AGREEMENTS)
            "nom/record-agreements/r1/employer-sign" -> ok(SIGNED)
            "nom/privacy/consents" -> ok(PRIVACY_CONSENTS)
            "nom/privacy/template" -> ok(PRIVACY_TEMPLATE)
            "nom/telework/policy" -> ok(POLICY_SAVED)
            else -> ok("{}")
        }
    }
    private val api = WorkdayAgreementsApi(client.client)

    @Test
    fun losAcuerdosDeMetodoTraenLosMetodosLaVersionYLaFirmaDeLaPersona() = runTest {
        val rows = api.recordAgreements()
        assertEquals(2, rows.size)
        val first = rows[0]
        assertEquals(listOf("CLOCK", "REMOTE"), first.methods)
        assertEquals("Reloj · Web o app", recordMethodsLabel(first.methods))
        assertEquals(2, first.textVersion)
        assertEquals("Andrés Chávez Álvarez", first.user?.name)
        assertNull(first.employerAcceptedAt)
        assertFalse(first.acceptedAt.isNullOrBlank())
        assertFalse(rows[1].employerAcceptedAt.isNullOrBlank())
    }

    @Test
    fun firmarComoEmpresaVaAlEndpointYDevuelveLaFirma() = runTest {
        val signed = api.signRecordAgreement("r1")
        assertEquals(HttpMethod.Post, client.last.method)
        assertEquals("nom/record-agreements/r1/employer-sign", client.last.route)
        assertTrue(client.last.bodyJson().isEmpty())
        assertEquals("2026-11-10T16:00:00.000Z", signed.employerAcceptedAt)
    }

    @Test
    fun elResumenDelAvisoTraeVersionCuentaYPersonas() = runTest {
        val summary = api.privacyConsents()
        assertEquals(3, summary.version)
        assertEquals(1, summary.accepted)
        assertEquals(1, summary.pending)
        assertEquals("2026-11-12T18:00:00.000Z", summary.updatedAt)
        assertEquals(2, summary.people.size)
        assertEquals("0121", summary.people[0].employeeNumber)
        assertNull(summary.people[1].acceptedAt)
    }

    @Test
    fun laPlantillaBaseDelAvisoSeLee() = runTest {
        val template = api.privacyTemplate()
        assertEquals("nom/privacy/template", client.last.route)
        assertTrue(template.template.contains("[Razón social del empleador]"))
    }

    // TeleworkPolicyDto es estricto: publicar el aviso manda solo `privacyNotice`.
    @Test
    fun publicarElAvisoMandaSoloElTextoRecortado() = runTest {
        val saved = api.updatePrivacyNotice("  Aviso de privacidad para el personal de Altamira Logística  ")
        assertEquals(HttpMethod.Put, client.last.method)
        assertEquals("nom/telework/policy", client.last.route)
        assertEquals(setOf("privacyNotice"), client.last.bodyJson().keys)
        assertEquals(
            JsonPrimitive("Aviso de privacidad para el personal de Altamira Logística"),
            client.last.bodyJson()["privacyNotice"],
        )
        assertEquals(4, saved.privacyNoticeVersion)
    }

    @Test
    fun elAvisoPide200CaracteresYUnCambioReal() {
        val vigente = "a".repeat(PRIVACY_NOTICE_MIN)
        assertEquals("El aviso debe tener al menos 200 caracteres.", privacyNoticeProblem("corto", null))
        assertEquals("El aviso no cambió.", privacyNoticeProblem("  $vigente  ", vigente))
        assertNull(privacyNoticeProblem("$vigente con un cambio", vigente))
        assertNull(privacyNoticeProblem(vigente, null))
    }

    @Test
    fun losCorchetesSeAvisanPeroNoBloquean() {
        assertTrue(privacyNoticeHasPlaceholders("Responsable: [Razón social]"))
        assertFalse(privacyNoticeHasPlaceholders("Responsable: Altamira Logística"))
    }
}

private suspend fun <T> ListViewModel<T>.awaitState(done: (ListState<T>) -> Boolean): ListState<T> =
    withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private fun <T> ListState<T>.settled() = items !is Slot.Loading && !busy

private suspend fun awaitRequests(mock: MockApi, count: Int) =
    withContext(Dispatchers.Default) { withTimeout(5_000) { while (mock.requests.size < count) kotlinx.coroutines.delay(10) } }

@OptIn(ExperimentalCoroutinesApi::class)
class WorkdayAgreementsViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun firmarTodosRecorreLosPendientesYAvisa() = runTest {
        val mock = MockApi { request ->
            when (request.route) {
                "nom/record-agreements" -> ok(RECORD_AGREEMENTS)
                else -> ok(SIGNED)
            }
        }
        val vm = RecordAgreementsViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.signAll(listOf("r1", "r2"))
        val saved = vm.awaitState { it.notice != null && it.settled() }
        awaitRequests(mock, 4)
        assertEquals("Firmados 2 acuerdos.", saved.notice)
        assertEquals(
            listOf("nom/record-agreements/r1/employer-sign", "nom/record-agreements/r2/employer-sign"),
            mock.requests.filter { it.method == HttpMethod.Post }.map { it.route },
        )
    }

    @Test
    fun firmarUnoSoloLoDiceEnSingular() = runTest {
        val mock = MockApi { request ->
            when (request.route) {
                "nom/record-agreements" -> ok(RECORD_AGREEMENTS)
                else -> ok(SIGNED)
            }
        }
        val vm = RecordAgreementsViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.sign("r1")
        val saved = vm.awaitState { it.notice != null && it.settled() }
        assertEquals("Firma de la empresa registrada.", saved.notice)
    }

    @Test
    fun guardarUnAvisoCortoNoLlamaAlApiYExplicaPorQue() = runTest {
        val mock = MockApi { ok(PRIVACY_CONSENTS) }
        val vm = PrivacyNoticeAdminViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.save("corto", null)
        val withError = vm.awaitState { it.error != null }
        assertEquals("El aviso debe tener al menos 200 caracteres.", withError.error)
        assertEquals(1, mock.requests.size)
    }

    @Test
    fun publicarElAvisoAvisaYRecargaElResumen() = runTest {
        val mock = MockApi { request ->
            when (request.route) {
                "nom/telework/policy" -> ok(POLICY_SAVED)
                else -> ok(PRIVACY_CONSENTS)
            }
        }
        val vm = PrivacyNoticeAdminViewModel(WorkdayAgreementsApi(mock.client))
        vm.load()
        vm.awaitState { it.settled() }
        vm.save(LONG_NOTICE, null)
        val saved = vm.awaitState { it.notice != null && it.settled() }
        awaitRequests(mock, 3)
        assertEquals("Aviso publicado; cada persona lo verá en Mi jornada.", saved.notice)
        assertNull(saved.error)
    }

    @Test
    fun laPlantillaSeCargaParaLlenarElEditor() = runTest {
        val mock = MockApi { ok(PRIVACY_TEMPLATE) }
        val vm = PrivacyNoticeAdminViewModel(WorkdayAgreementsApi(mock.client))
        vm.loadTemplate()
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (vm.template.value == null) kotlinx.coroutines.delay(10) } }
        assertTrue(vm.template.value!!.contains("[Razón social del empleador]"))
        vm.clearTemplate()
        assertNull(vm.template.value)
    }
}
