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

    /** `platformApp`: la app interna se identifica para que el API acepte el login sin empresa. */
    suspend fun login(request: LoginRequest, platformApp: Boolean = false): LoginResponse =
        apiCall {
            client.post("auth/login") {
                if (platformApp) header(PLATFORM_APP_HEADER, "platform")
                setBody(request)
            }
        }

    suspend fun refresh(refreshToken: String): RefreshResponse =
        apiCall { client.post("auth/refresh") { setBody(RefreshRequest(refreshToken)) } }

    suspend fun me(): Me = apiCall { client.get("auth/me") }

    suspend fun changePassword(currentPassword: String, newPassword: String) =
        apiCallUnit { client.post("auth/change-password") { setBody(ChangePasswordRequest(currentPassword, newPassword)) } }
}

/** Header con el que la app interna pide el login de plataforma (el API lo exige sin empresa). */
const val PLATFORM_APP_HEADER = "X-App-Variant"
