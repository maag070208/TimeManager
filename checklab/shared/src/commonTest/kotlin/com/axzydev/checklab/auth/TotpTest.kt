package com.axzydev.checklab.auth

import com.axzydev.checklab.core.AppVariant
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.SystemApi
import com.axzydev.checklab.core.storage.InMemorySecureStore
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val ENROLL_CHALLENGE = """{"totpRequired":"enroll","enrollmentToken":"E1"}"""
private val VERIFY_CHALLENGE = """{"totpRequired":"verify","challengeToken":"C1"}"""
private val PLAIN_LOGIN = """{"token":"A1","refreshToken":"R1"}"""
private val ME_PLATFORM = """{"id":"u3","username":"demo.admin","name":"Demo Admin","role":"ADMIN","tenant":null,
"permissions":{"tenants.view":"ALL"},"totpEnabled":true}"""
private val ENROLL = """{"secret":"JBSWY3DPEHPK3PXP","otpauthUri":"otpauth://totp/CheckLab:demo.admin?secret=JBSWY3DPEHPK3PXP&issuer=CheckLab"}"""
private val BACKUP = """["aaaa-bbbb","cccc-dddd","eeee-ffff","gggg-hhhh","iiii-jjjj","kkkk-llll","mmmm-nnnn","oooo-pppp"]"""
private val CONFIRM = """{"token":"A2","refreshToken":"R2","backupCodes":$BACKUP}"""
private val VERIFIED = """{"token":"A3","refreshToken":"R3"}"""
private val BACKUP_RESPONSE = """{"backupCodes":$BACKUP}"""
private val HEALTH = """{"version":"1.0.0","commit":"abc1234"}"""

private fun totpMock(loginResponse: String = ENROLL_CHALLENGE, disableFails: Boolean = false): MockApi = MockApi { request ->
    when (request.route) {
        "auth/login" -> ok(loginResponse)
        "auth/me" -> ok(ME_PLATFORM)
        "auth/totp/enroll" -> ok(ENROLL)
        "auth/totp/enroll/confirm" -> ok(CONFIRM)
        "auth/totp/verify" -> ok(VERIFIED)
        "auth/totp/disable" ->
            if (disableFails) fail(400, "TOTP_CODE_INVALID", "El código no es válido.") else ok("{}")
        "auth/totp/backup-codes" -> ok(BACKUP_RESPONSE)
        "health" -> ok(HEALTH)
        else -> ok("{}")
    }
}

private class SessionHarness(
    val mock: MockApi,
    val variant: AppVariant = AppVariant.PLATFORM,
    val store: InMemorySecureStore = InMemorySecureStore(),
) {
    val session = SessionRepository(store, "http://api.test/api/v1", variant) { mock.client }
}

private suspend fun awaitUntil(condition: () -> Boolean) =
    withContext(Dispatchers.Default) { withTimeout(5_000) { while (!condition()) delay(10) } }

/** Main de prueba controlado: el ViewModel usa `viewModelScope` y se drena con `advanceUntilIdle`. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun runVmTest(block: suspend TestScope.() -> Unit) = runTest {
    Dispatchers.setMain(StandardTestDispatcher(testScheduler))
    try {
        block()
    } finally {
        Dispatchers.resetMain()
    }
}

class TotpApiTest {
    private val mock = totpMock()
    private val api = AuthApi(mock.client)

    @Test
    fun elLoginDePlataformaMandaSuHeaderYDevuelveElRetoDeAlta() = runTest {
        val result = api.login(LoginRequest("demo.admin", "clave"), platformApp = true)
        assertEquals("platform", mock.last.headers["X-App-Variant"])
        assertEquals(setOf("username", "password"), mock.last.bodyJson().keys)
        val challenge = assertIs<LoginResult.Challenge>(result).challenge
        assertEquals(TotpKind.Enroll, challenge.kind)
        assertEquals("E1", challenge.token)
    }

    @Test
    fun elRetoDeVerificacionSeTraduceConSuToken() = runTest {
        val api = AuthApi(totpMock(VERIFY_CHALLENGE).client)
        val challenge = assertIs<LoginResult.Challenge>(api.login(LoginRequest("demo.admin", "clave"), platformApp = true)).challenge
        assertEquals(TotpKind.Verify, challenge.kind)
        assertEquals("C1", challenge.token)
    }

    @Test
    fun unaSesionNormalNoCambiaParaLosClientes() = runTest {
        val result = AuthApi(totpMock(PLAIN_LOGIN).client).login(LoginRequest("karla", "clave", "altamira"))
        val tokens = assertIs<LoginResult.Session>(result).tokens
        assertEquals("A1", tokens.token)
        assertEquals("R1", tokens.refreshToken)
    }

    @Test
    fun unaRespuestaQueNoEsSesionNiRetoSeAvisaComoErrorDeSoporte() = runTest {
        val raro = AuthApi(MockApi { ok("""{"foo":1}""") }.client)
        val error = assertFailsWith<ApiException> { raro.login(LoginRequest("demo.admin", "clave"), platformApp = true) }
        assertEquals(ApiException.UNEXPECTED_RESPONSE, error.code)
    }

    @Test
    fun losCuerposDeEnrollConfirmVerifyDisableYRespaldosSonLosDelContrato() = runTest {
        val enroll = api.totpEnroll("E1")
        assertEquals("auth/totp/enroll", mock.last.route)
        assertEquals(setOf("enrollmentToken"), mock.last.bodyJson().keys)
        assertEquals("JBSWY3DPEHPK3PXP", enroll.secret)
        assertTrue(enroll.otpauthUri.startsWith("otpauth://totp/"))

        val confirm = api.totpEnrollConfirm("E1", "  123456 ")
        assertEquals("auth/totp/enroll/confirm", mock.last.route)
        assertEquals(setOf("enrollmentToken", "code"), mock.last.bodyJson().keys)
        assertEquals(JsonPrimitive("123456"), mock.last.bodyJson()["code"])
        assertEquals(8, confirm.backupCodes.size)

        val verified = api.totpVerify("C1", "123456")
        assertEquals("auth/totp/verify", mock.last.route)
        assertEquals(setOf("challengeToken", "code"), mock.last.bodyJson().keys)
        assertEquals(JsonPrimitive("C1"), mock.last.bodyJson()["challengeToken"])
        assertEquals("A3", verified.token)

        api.totpDisable("mi-clave", "123456")
        assertEquals("auth/totp/disable", mock.last.route)
        assertEquals(setOf("password", "code"), mock.last.bodyJson().keys)

        val codes = api.totpBackupCodes("mi-clave", "123456")
        assertEquals("auth/totp/backup-codes", mock.last.route)
        assertEquals(setOf("password", "code"), mock.last.bodyJson().keys)
        assertEquals(8, codes.size)
    }
}

class SessionTotpTest {
    @Test
    fun elAltaNoGuardaTokensHastaAceptarLosCodigos() = runTest {
        val h = SessionHarness(totpMock())
        val challenge = assertNotNull(h.session.login(null, "demo.admin", "clave"))
        assertEquals(TotpKind.Enroll, challenge.kind)
        assertNull(h.store.get(SessionRepository.KEY_ACCESS), "sin tokens antes del reto")
        assertTrue(h.session.state.value !is SessionState.SignedIn)

        val enroll = h.session.enrollTotp()
        assertEquals("auth/totp/enroll", h.mock.last.route)
        assertEquals("JBSWY3DPEHPK3PXP", enroll.secret)

        val codes = h.session.confirmTotp("123456")
        assertEquals("auth/totp/enroll/confirm", h.mock.last.route)
        assertEquals(8, codes.size)
        assertNull(h.store.get(SessionRepository.KEY_ACCESS), "los códigos se muestran antes de guardar tokens")
        assertTrue(h.session.state.value !is SessionState.SignedIn)

        h.session.finishTotpLogin()
        assertEquals("A2", h.store.get(SessionRepository.KEY_ACCESS))
        assertEquals("R2", h.store.get(SessionRepository.KEY_REFRESH))
        assertIs<SessionState.SignedIn>(h.session.state.value)
        assertTrue(h.session.totpEnabled.value)
        assertEquals("auth/me", h.mock.last.route)
    }

    @Test
    fun laVerificacionAbreSesionYActivaElEstadoDel2fa() = runTest {
        val h = SessionHarness(totpMock(VERIFY_CHALLENGE))
        val challenge = assertNotNull(h.session.login(null, "demo.admin", "clave"))
        assertEquals(TotpKind.Verify, challenge.kind)
        h.session.verifyTotp("123456")

        assertEquals("auth/totp/verify", h.mock.requests[1].route)
        assertEquals(setOf("challengeToken", "code"), h.mock.requests[1].bodyJson().keys)
        assertEquals("A3", h.store.get(SessionRepository.KEY_ACCESS))
        assertIs<SessionState.SignedIn>(h.session.state.value)
        assertTrue(h.session.totpEnabled.value)
        assertEquals("true", h.store.get(SessionRepository.KEY_TOTP))
    }

    @Test
    fun unRetoEnLaAppDeClientesSeRechaza() = runTest {
        val h = SessionHarness(totpMock(), variant = AppVariant.CLIENT)
        val error = assertFailsWith<ApiException> { h.session.login("altamira", "karla", "clave") }
        assertEquals(SessionRepository.CLIENT_TOTP, error.code)
        assertNull(h.store.get(SessionRepository.KEY_ACCESS))
    }

    @Test
    fun elLoginSinRetoSigueFirmandoComoSiempre() = runTest {
        val h = SessionHarness(totpMock(PLAIN_LOGIN))
        assertNull(h.session.login(null, "demo.admin", "clave"))
        assertEquals("A1", h.store.get(SessionRepository.KEY_ACCESS))
        assertIs<SessionState.SignedIn>(h.session.state.value)
    }

    @Test
    fun desactivarApagaElEstadoYRegenerarDevuelveLosCodigos() = runTest {
        val h = SessionHarness(totpMock(VERIFY_CHALLENGE))
        h.session.login(null, "demo.admin", "clave")
        h.session.verifyTotp("123456")
        assertTrue(h.session.totpEnabled.value)

        h.session.disableTotp("mi-clave", "123456")
        assertEquals("auth/totp/disable", h.mock.last.route)
        assertEquals(setOf("password", "code"), h.mock.last.bodyJson().keys)
        assertTrue(!h.session.totpEnabled.value)

        val codes = h.session.regenerateBackupCodes("mi-clave", "123456")
        assertEquals("auth/totp/backup-codes", h.mock.last.route)
        assertEquals(8, codes.size)
    }

    @Test
    fun elErrorDelApiLlegaConSuMensaje() = runTest {
        val h = SessionHarness(totpMock(VERIFY_CHALLENGE, disableFails = true))
        h.session.login(null, "demo.admin", "clave")
        h.session.verifyTotp("123456")
        val error = assertFailsWith<ApiException> { h.session.disableTotp("mi-clave", "000000") }
        assertEquals(400, error.status)
        assertEquals("El código no es válido.", error.message)
    }
}

class TotpCodeValidationTest {
    @Test
    fun elCodigoDeLaAppSonSeisDigitos() {
        assertNull(totpCodeProblem("123456"))
        assertEquals("Escribe el código de 6 dígitos de tu app.", totpCodeProblem("  "))
        assertEquals("El código son 6 dígitos.", totpCodeProblem("12345"))
        assertEquals("El código son 6 dígitos.", totpCodeProblem("12345a"))
    }

    @Test
    fun elCodigoDeRespaldoTieneElFormatoXxxxGuionXxxx() {
        assertNull(totpCodeProblem("abcd-efgh", backup = true))
        assertNull(totpCodeProblem(" 1234-5678 ", backup = true))
        assertEquals("Escribe uno de tus códigos de respaldo.", totpCodeProblem("", backup = true))
        assertEquals("El código de respaldo tiene el formato xxxx-xxxx.", totpCodeProblem("abcdefgh", backup = true))
    }

    @Test
    fun paraDesactivarSePideContrasenaYCodigo() {
        assertEquals("Escribe tu contraseña.", profileSecurityProblem("", "123456"))
        assertEquals("Escribe tu código de verificación.", profileSecurityProblem("clave", " "))
        assertNull(profileSecurityProblem("clave", "123456"))
        assertNull(profileSecurityProblem("clave", "abcd-efgh"))
        assertEquals("El código son 6 dígitos.", profileSecurityProblem("clave", "12345"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TotpLoginViewModelTest {
    @Test
    fun elAltaPideQrYAlConfirmarMuestraLosOchoCodigosAntesDeEntrar() = runVmTest {
        val h = SessionHarness(totpMock())
        val vm = LoginViewModel(h.session)
        vm.onUsername("demo.admin")
        vm.onPassword("clave")
        vm.submit()
        advanceUntilIdle()
        awaitUntil { vm.state.value.step == LoginStep.TotpEnroll && !vm.state.value.busy }
        assertEquals("JBSWY3DPEHPK3PXP", vm.state.value.totpSecret)
        assertTrue(vm.state.value.totpUri.orEmpty().startsWith("otpauth://"))

        vm.onTotpCode("12345")
        vm.confirmEnrollment()
        advanceUntilIdle()
        assertEquals("El código son 6 dígitos.", vm.state.value.error)
        assertEquals(LoginStep.TotpEnroll, vm.state.value.step)

        vm.onTotpCode("123456")
        vm.confirmEnrollment()
        advanceUntilIdle()
        awaitUntil { vm.state.value.step == LoginStep.TotpBackupCodes }
        assertEquals(8, vm.state.value.backupCodes?.size)
        assertNull(h.store.get(SessionRepository.KEY_ACCESS), "la sesión no se abre hasta aceptar los códigos")

        vm.acknowledgeBackupCodes()
        advanceUntilIdle()
        awaitUntil { h.store.get(SessionRepository.KEY_ACCESS) == "A2" }
        assertIs<SessionState.SignedIn>(h.session.state.value)
    }

    @Test
    fun laVerificacionAceptaCodigoDeRespaldo() = runVmTest {
        val h = SessionHarness(totpMock(VERIFY_CHALLENGE))
        val vm = LoginViewModel(h.session)
        vm.onUsername("demo.admin")
        vm.onPassword("clave")
        vm.submit()
        advanceUntilIdle()
        awaitUntil { vm.state.value.step == LoginStep.TotpVerify && !vm.state.value.busy }

        vm.toggleBackupCode()
        assertTrue(vm.state.value.useBackupCode)
        vm.onTotpCode("abcd-efgh")
        vm.verifyTotp()
        advanceUntilIdle()
        awaitUntil { h.store.get(SessionRepository.KEY_ACCESS) == "A3" }
        val verifyRequest = h.mock.requests.first { it.route == "auth/totp/verify" }
        assertEquals(JsonPrimitive("abcd-efgh"), verifyRequest.bodyJson()["code"])
        assertTrue(h.session.totpEnabled.value)
    }

    @Test
    fun cancelarElRetoVuelveAUsuarioYContrasenaSinSesion() = runVmTest {
        val h = SessionHarness(totpMock(VERIFY_CHALLENGE))
        val vm = LoginViewModel(h.session)
        vm.onUsername("demo.admin")
        vm.onPassword("clave")
        vm.submit()
        advanceUntilIdle()
        awaitUntil { vm.state.value.step == LoginStep.TotpVerify }

        vm.cancelTotp()
        assertEquals(LoginStep.Credentials, vm.state.value.step)
        assertNull(vm.state.value.totpKind)
        assertTrue(vm.state.value.error == null)
        assertNull(h.store.get(SessionRepository.KEY_ACCESS))
        assertFailsWith<ApiException> { h.session.verifyTotp("123456") }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSecurityTest {
    private suspend fun signedInHarness(disableFails: Boolean = false): SessionHarness {
        val h = SessionHarness(totpMock(VERIFY_CHALLENGE, disableFails))
        h.session.login(null, "demo.admin", "clave")
        h.session.verifyTotp("123456")
        return h
    }

    @Test
    fun regenerarMuestraLosCodigosUnaSolaVez() = runVmTest {
        val h = signedInHarness()
        val vm = ProfileViewModel(h.session, SystemApi(h.mock.client))
        awaitUntil { vm.state.value.apiVersion != null }
        vm.onSecurityPassword("mi-clave")
        vm.onSecurityCode("123456")
        vm.regenerateBackupCodes()
        awaitUntil { vm.state.value.backupCodes != null && !vm.state.value.totpBusy }
        assertEquals(8, vm.state.value.backupCodes?.size)
        assertEquals("Códigos regenerados. Guárdalos: no se vuelven a mostrar.", vm.state.value.totpNotice)
        assertEquals("", vm.state.value.securityPassword)
        assertEquals("", vm.state.value.securityCode)
        vm.dismissBackupCodes()
        assertNull(vm.state.value.backupCodes)
    }

    @Test
    fun desactivarAvisaYApagaElEstado() = runVmTest {
        val h = signedInHarness()
        val vm = ProfileViewModel(h.session, SystemApi(h.mock.client))
        awaitUntil { vm.state.value.apiVersion != null }
        assertTrue(vm.totpEnabled.value)
        vm.onSecurityPassword("mi-clave")
        vm.onSecurityCode("123456")
        vm.disableTotp()
        awaitUntil { vm.state.value.totpNotice != null && !vm.state.value.totpBusy }
        assertEquals("La verificación en dos pasos quedó desactivada.", vm.state.value.totpNotice)
        assertTrue(!vm.totpEnabled.value)
    }

    @Test
    fun sinContrasenaNoSeLlamaAlApi() = runVmTest {
        val h = signedInHarness()
        val vm = ProfileViewModel(h.session, SystemApi(h.mock.client))
        awaitUntil { vm.state.value.apiVersion != null }
        val before = h.mock.requests.size
        vm.onSecurityCode("123456")
        vm.disableTotp()
        advanceUntilIdle()
        assertEquals("Escribe tu contraseña.", vm.state.value.totpError)
        assertEquals(before, h.mock.requests.size)
    }

    @Test
    fun elErrorDelApiSeMuestraEnSeguridad() = runVmTest {
        val h = signedInHarness(disableFails = true)
        val vm = ProfileViewModel(h.session, SystemApi(h.mock.client))
        awaitUntil { vm.state.value.apiVersion != null }
        vm.onSecurityPassword("mi-clave")
        vm.onSecurityCode("000000")
        vm.disableTotp()
        awaitUntil { vm.state.value.totpError != null && !vm.state.value.totpBusy }
        assertEquals("El código no es válido.", vm.state.value.totpError)
        assertTrue(vm.totpEnabled.value)
    }
}
