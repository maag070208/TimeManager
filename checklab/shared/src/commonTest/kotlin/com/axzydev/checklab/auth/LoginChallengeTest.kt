package com.axzydev.checklab.auth

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.storage.InMemorySecureStore
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val ENROLL_CHALLENGE = """{"totpRequired":"enroll","enrollmentToken":"E1"}"""
private const val VERIFY_CHALLENGE = """{"totpRequired":"verify","challengeToken":"C1"}"""
private const val PLAIN_LOGIN = """{"token":"A1","refreshToken":"R1"}"""

private fun loginMock(response: String) = MockApi { request ->
    when (request.route) {
        "auth/login" -> ok(response)
        else -> ok("{}")
    }
}

class LoginChallengeTest {
    @Test
    fun elRetoDeAltaSeTraduceConSuToken() = runTest {
        val challenge = assertIs<LoginResult.Challenge>(AuthApi(loginMock(ENROLL_CHALLENGE).client).login(LoginRequest("a", "b", "acme"))).challenge
        assertEquals(TotpKind.Enroll, challenge.kind)
        assertEquals("E1", challenge.token)
    }

    @Test
    fun elRetoDeVerificacionSeTraduceConSuToken() = runTest {
        val challenge = assertIs<LoginResult.Challenge>(AuthApi(loginMock(VERIFY_CHALLENGE).client).login(LoginRequest("a", "b", "acme"))).challenge
        assertEquals(TotpKind.Verify, challenge.kind)
        assertEquals("C1", challenge.token)
    }

    @Test
    fun unaSesionNormalTraeSusTokens() = runTest {
        val tokens = assertIs<LoginResult.Session>(AuthApi(loginMock(PLAIN_LOGIN).client).login(LoginRequest("karla", "clave", "altamira"))).tokens
        assertEquals("A1", tokens.token)
        assertEquals("R1", tokens.refreshToken)
    }

    @Test
    fun unaRespuestaQueNoEsSesionNiRetoSeAvisaComoErrorDeSoporte() = runTest {
        val error = assertFailsWith<ApiException> { AuthApi(MockApi { ok("""{"foo":1}""") }.client).login(LoginRequest("a", "b", "acme")) }
        assertEquals(ApiException.UNEXPECTED_RESPONSE, error.code)
    }

    @Test
    fun unaCuentaCon2faNoEntraALaApp() = runTest {
        val store = InMemorySecureStore()
        val session = SessionRepository(store, "http://api.test/api/v1") { loginMock(ENROLL_CHALLENGE).client }
        val error = assertFailsWith<ApiException> { session.login("altamira", "karla", "clave") }
        assertEquals(SessionRepository.CLIENT_TOTP, error.code)
        assertNull(store.get(SessionRepository.KEY_ACCESS))
    }
}
