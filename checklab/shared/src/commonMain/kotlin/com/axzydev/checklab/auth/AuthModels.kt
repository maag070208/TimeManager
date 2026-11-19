package com.axzydev.checklab.auth

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.SupportCode
import kotlinx.serialization.Serializable

/** Contrato de `api/src/modules/auth/models/dto/auth.dto.ts`. */
@Serializable
data class LoginRequest(val username: String, val password: String, val tenant: String? = null)

@Serializable
data class LoginResponse(val token: String, val refreshToken: String)

/** Paso del reto 2FA: dar de alta el segundo factor o verificarlo al entrar. */
enum class TotpKind { Enroll, Verify }

/** Reto 2FA pendiente; el token solo sirve para el endpoint de su tipo. */
data class TotpChallenge(val kind: TotpKind, val token: String)

/**
 * Respuesta cruda de `POST /auth/login`: tokens, o el reto 2FA en lugar de la
 * sesión (`totpRequired` + su token). El API nunca manda las dos cosas.
 */
@Serializable
internal data class LoginAttempt(
    val token: String? = null,
    val refreshToken: String? = null,
    val totpRequired: String? = null,
    val enrollmentToken: String? = null,
    val challengeToken: String? = null,
)

sealed interface LoginResult {
    data class Session(val tokens: LoginResponse) : LoginResult
    data class Challenge(val challenge: TotpChallenge) : LoginResult
}

/** Traduce la respuesta del login; una mezcla inesperada se muestra como error de soporte. */
internal fun LoginAttempt.toLoginResult(): LoginResult = when {
    totpRequired == "enroll" && enrollmentToken != null -> LoginResult.Challenge(TotpChallenge(TotpKind.Enroll, enrollmentToken))
    totpRequired == "verify" && challengeToken != null -> LoginResult.Challenge(TotpChallenge(TotpKind.Verify, challengeToken))
    token != null && refreshToken != null -> LoginResult.Session(LoginResponse(token, refreshToken))
    else -> throw ApiException(200, ApiException.UNEXPECTED_RESPONSE, SupportCode.message(SupportCode.UNEXPECTED), SupportCode.UNEXPECTED)
}

@Serializable
data class TotpEnrollRequest(val enrollmentToken: String)

/** `POST /auth/totp/enroll`: la clave para la app de códigos y su URI `otpauth://` para el QR. */
@Serializable
data class TotpEnrollResponse(val secret: String, val otpauthUri: String)

@Serializable
data class TotpConfirmRequest(val enrollmentToken: String, val code: String)

/** `POST /auth/totp/enroll/confirm`: sesión ya confirmada + códigos de respaldo (una sola vez). */
@Serializable
data class TotpConfirmResponse(val token: String, val refreshToken: String, val backupCodes: List<String> = emptyList())

@Serializable
data class TotpVerifyRequest(val challengeToken: String, val code: String)

@Serializable
data class TotpDisableRequest(val password: String, val code: String)

@Serializable
data class TotpBackupCodesRequest(val password: String, val code: String)

@Serializable
data class TotpBackupCodesResponse(val backupCodes: List<String> = emptyList())

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class RefreshResponse(val token: String, val refreshToken: String)

@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

/** `GET /auth/branding?tenant=<slug>`: `name == null` si el cliente no existe. */
@Serializable
data class Branding(
    val slug: String? = null,
    val name: String? = null,
    val brandColor: String? = null,
)

@Serializable
data class TenantInfo(
    val id: String,
    val slug: String,
    val name: String,
    val timezone: String,
    val weekStartDay: Int = 1,
    val disabledModules: List<String> = emptyList(),
    /** Canales de checada contratados: `WEB`, `APP`, `CLOCK` (`/auth/me`). */
    val punchChannels: List<String> = emptyList(),
    val brandColor: String? = null,
)

@Serializable
data class Department(val id: String, val name: String)

/** `GET /auth/me`: la sesión con permisos efectivos (solo los distintos de NONE). */
@Serializable
data class Me(
    val id: String,
    val username: String,
    val name: String,
    val email: String? = null,
    val role: String,
    val roles: List<String> = emptyList(),
    val mustChangePassword: Boolean = false,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val department: Department? = null,
    val tenant: TenantInfo? = null,
    val photoUrl: String? = null,
    val permissions: Map<String, PermissionScope> = emptyMap(),
    val language: String = "es",
    /** `null` si el API no informa el estado del 2FA (cuentas de cliente). */
    val totpEnabled: Boolean? = null,
) {
    val isPlatform: Boolean get() = tenant == null
    val firstName: String get() = name.substringBefore(' ')

    fun can(permission: String): Boolean = permissions.containsKey(permission)

    /** Personal de a pie: del cliente y sin más permiso que ver su asistencia (como `HomePage` en la web). */
    val isWorker: Boolean get() = tenant != null && can("attendance.view") && permissions.keys.all { it == "attendance.view" }
    fun scope(permission: String): PermissionScope = permissions[permission] ?: PermissionScope.NONE
}

@Serializable
enum class PermissionScope { NONE, OWN, AREA, ALL }
