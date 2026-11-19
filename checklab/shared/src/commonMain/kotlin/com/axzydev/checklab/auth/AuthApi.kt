package com.axzydev.checklab.auth

import com.axzydev.checklab.core.network.apiCall
import com.axzydev.checklab.core.network.apiCallUnit
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class AuthApi(private val client: HttpClient) {
    suspend fun branding(slug: String): Branding =
        apiCall { client.get("auth/branding") { parameter("tenant", slug) } }

    /**
     * `platformApp`: la app interna se identifica para que el API acepte el login
     * sin empresa. La respuesta puede ser la sesión o un reto 2FA (ADMIN/SUPPORT).
     */
    suspend fun login(request: LoginRequest, platformApp: Boolean = false): LoginResult {
        val attempt: LoginAttempt = apiCall {
            client.post("auth/login") {
                if (platformApp) header(PLATFORM_APP_HEADER, "platform")
                setBody(request)
            }
        }
        return attempt.toLoginResult()
    }

    suspend fun totpEnroll(enrollmentToken: String): TotpEnrollResponse =
        apiCall { client.post("auth/totp/enroll") { setBody(TotpEnrollRequest(enrollmentToken)) } }

    suspend fun totpEnrollConfirm(enrollmentToken: String, code: String): TotpConfirmResponse =
        apiCall { client.post("auth/totp/enroll/confirm") { setBody(TotpConfirmRequest(enrollmentToken, code.trim())) } }

    suspend fun totpVerify(challengeToken: String, code: String): LoginResponse =
        apiCall { client.post("auth/totp/verify") { setBody(TotpVerifyRequest(challengeToken, code.trim())) } }

    suspend fun totpDisable(password: String, code: String) =
        apiCallUnit { client.post("auth/totp/disable") { setBody(TotpDisableRequest(password, code.trim())) } }

    suspend fun totpBackupCodes(password: String, code: String): List<String> =
        apiCall<TotpBackupCodesResponse> {
            client.post("auth/totp/backup-codes") { setBody(TotpBackupCodesRequest(password, code.trim())) }
        }.backupCodes

    suspend fun refresh(refreshToken: String): RefreshResponse =
        apiCall { client.post("auth/refresh") { setBody(RefreshRequest(refreshToken)) } }

    suspend fun me(): Me = apiCall { client.get("auth/me") }

    suspend fun changePassword(currentPassword: String, newPassword: String) =
        apiCallUnit { client.post("auth/change-password") { setBody(ChangePasswordRequest(currentPassword, newPassword)) } }
}

/** Header con el que la app interna pide el login de plataforma (el API lo exige sin empresa). */
const val PLATFORM_APP_HEADER = "X-App-Variant"
