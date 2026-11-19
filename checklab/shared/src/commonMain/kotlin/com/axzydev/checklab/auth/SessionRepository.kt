package com.axzydev.checklab.auth

import com.axzydev.checklab.core.AppVariant
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.ApiJson
import com.axzydev.checklab.core.network.TokenProvider
import com.axzydev.checklab.core.storage.SecureStore
import com.axzydev.checklab.core.tenancy.TenantContext
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SessionState {
    data object Restoring : SessionState
    data class SignedOut(val notice: String? = null) : SessionState
    data class SignedIn(val me: Me) : SessionState
}

/**
 * Dueña de la sesión: tokens y `/auth/me` en el almacén cifrado, refresh con
 * un solo vuelo a la vez y cierre de sesión cuando el servidor la rechaza.
 * El cliente HTTP se construye aquí porque necesita los tokens.
 */
class SessionRepository(
    private val store: SecureStore,
    private val apiUrl: String,
    /** App compilada: decide si se entra con empresa (clientes) o sin ella (equipo CheckLab). */
    val variant: AppVariant = AppVariant.CLIENT,
    clientFactory: (TokenProvider) -> HttpClient,
) : TokenProvider {
    val client: HttpClient = clientFactory(this)
    private val api = AuthApi(client)
    private val refreshMutex = Mutex()

    private val _state = MutableStateFlow<SessionState>(SessionState.Restoring)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Reto 2FA pendiente y sesión aún sin publicar (los códigos de respaldo se muestran una vez). */
    private var pendingChallenge: TotpChallenge? = null
    private var pendingLogin: LoginResponse? = null

    private val _totpEnabled = MutableStateFlow(store.get(KEY_TOTP) == "true")

    /** Si esta cuenta ya activó el segundo factor en este dispositivo (Mi perfil lo muestra). */
    val totpEnabled: StateFlow<Boolean> = _totpEnabled.asStateFlow()

    /** Hoy en la zona de la empresa de la sesión. */
    fun today(): kotlinx.datetime.LocalDate =
        com.axzydev.checklab.core.time.tenantToday((_state.value as? SessionState.SignedIn)?.me?.tenant?.timezone)

    /** Último código de empresa usado: se sugiere al volver al login. */
    val lastTenant: String? get() = store.get(KEY_LAST_TENANT)

    /** Nombre de la última empresa con la que se entró: el login la muestra sin pedir el código. */
    val lastTenantName: String? get() = store.get(KEY_LAST_TENANT_NAME)

    suspend fun restore() {
        if (store.get(KEY_ACCESS) == null) {
            _state.value = SessionState.SignedOut()
            return
        }
        val cached = store.get(KEY_ME)?.let { runCatching { ApiJson.decodeFromString<Me>(it) }.getOrNull() }?.takeIf(::belongsHere)
        if (cached != null) _state.value = SessionState.SignedIn(cached)
        try {
            saveMe(api.me())
        } catch (e: ApiException) {
            when {
                e.code == WRONG_APP -> Unit
                e.isUnauthorized -> signOut(EXPIRED)
                cached == null -> _state.value = SessionState.SignedOut(e.message)
            }
        }
    }

    suspend fun branding(slug: String): Branding {
        ensureServer()
        return api.branding(slug)
    }

    /**
     * App de clientes: siempre con el código de una empresa. App interna: sin
     * empresa (el API solo acepta así a ADMIN/SUPPORT) y avisando que es ella.
     *
     * Devuelve el reto 2FA cuando la cuenta lo necesita (solo plataforma); en
     * ese caso la sesión NO se abre hasta completar `enroll`/`verify`. `null`
     * significa que ya quedó firmada, como siempre.
     */
    suspend fun login(tenant: String?, username: String, password: String): TotpChallenge? {
        ensureServer()
        val slug = tenant?.trim()?.lowercase().orEmpty()
        if (variant == AppVariant.CLIENT && slug.isEmpty()) throw ApiException(400, "TENANT_REQUIRED", "Escribe el código de tu empresa.")
        val request = LoginRequest(username.trim(), password, slug.takeIf { variant == AppVariant.CLIENT })
        return when (val result = api.login(request, platformApp = variant == AppVariant.PLATFORM)) {
            is LoginResult.Session -> {
                completeLogin(result.tokens)
                null
            }
            is LoginResult.Challenge -> {
                if (variant != AppVariant.PLATFORM) throw ApiException(403, CLIENT_TOTP, "Esta cuenta necesita verificación en dos pasos desde la web.")
                pendingChallenge = result.challenge
                pendingLogin = null
                result.challenge
            }
        }
    }

    /** `POST /auth/totp/enroll`: clave y URI del QR para la app de códigos. */
    suspend fun enrollTotp(): TotpEnrollResponse = api.totpEnroll(challengeOf(TotpKind.Enroll).token)

    /** `POST /auth/totp/enroll/confirm`: deja la sesión lista y devuelve los códigos de respaldo. */
    suspend fun confirmTotp(code: String): List<String> {
        val result = api.totpEnrollConfirm(challengeOf(TotpKind.Enroll).token, code)
        pendingLogin = LoginResponse(result.token, result.refreshToken)
        return result.backupCodes
    }

    /** El personal guardó sus códigos: recién aquí se guardan los tokens y se abre la sesión. */
    suspend fun finishTotpLogin() {
        val tokens = pendingLogin ?: return
        pendingLogin = null
        completeLogin(tokens)
        pendingChallenge = null
        setTotpEnabled(true)
    }

    /** `POST /auth/totp/verify`: sesión final con código de la app o de respaldo. */
    suspend fun verifyTotp(code: String) {
        val tokens = api.totpVerify(challengeOf(TotpKind.Verify).token, code)
        pendingChallenge = null
        pendingLogin = null
        completeLogin(tokens)
        setTotpEnabled(true)
    }

    /** Abandona el reto en curso sin abrir sesión. */
    fun cancelTotp() {
        pendingChallenge = null
        pendingLogin = null
    }

    suspend fun disableTotp(password: String, code: String) {
        api.totpDisable(password, code)
        setTotpEnabled(false)
    }

    suspend fun regenerateBackupCodes(password: String, code: String): List<String> = api.totpBackupCodes(password, code)

    private fun challengeOf(kind: TotpKind): TotpChallenge =
        pendingChallenge?.takeIf { it.kind == kind }
            ?: throw ApiException(409, "TOTP_TOKEN_INVALID", "El paso de verificación expiró. Vuelve a iniciar sesión.")

    private suspend fun completeLogin(tokens: LoginResponse) {
        store.put(KEY_ACCESS, tokens.token)
        store.put(KEY_REFRESH, tokens.refreshToken)
        try {
            saveMe(api.me())
        } catch (e: ApiException) {
            clearTokens()
            throw e
        }
    }

    private fun setTotpEnabled(enabled: Boolean) {
        store.put(KEY_TOTP, enabled.toString())
        _totpEnabled.value = enabled
    }

    suspend fun changePassword(currentPassword: String, newPassword: String) {
        api.changePassword(currentPassword, newPassword)
        saveMe(api.me())
    }

    fun signOut(notice: String? = null) {
        clearTokens()
        cancelTotp()
        // El cliente operado por el equipo de CheckLab tampoco sobrevive al cierre.
        store.remove(TenantContext.KEY)
        _state.value = SessionState.SignedOut(notice)
    }

    override fun accessToken(): String? = store.get(KEY_ACCESS)

    override suspend fun refresh(): String? {
        val seen = store.get(KEY_ACCESS)
        return refreshMutex.withLock {
            val current = store.get(KEY_ACCESS)
            if (current != null && current != seen) return@withLock current
            val refreshToken = store.get(KEY_REFRESH) ?: return@withLock null
            try {
                val fresh = api.refresh(refreshToken)
                store.put(KEY_ACCESS, fresh.token)
                store.put(KEY_REFRESH, fresh.refreshToken)
                fresh.token
            } catch (e: ApiException) {
                null
            }
        }
    }

    override suspend fun onSessionExpired() {
        if (_state.value is SessionState.SignedIn) signOut(EXPIRED)
    }

    /** Cada app solo deja pasar a los suyos: clientes con empresa, equipo CheckLab sin ella. */
    private fun belongsHere(me: Me): Boolean = when (variant) {
        AppVariant.CLIENT -> !me.isPlatform
        AppVariant.PLATFORM -> me.isPlatform
    }

    private fun saveMe(me: Me) {
        if (!belongsHere(me)) {
            val message = if (variant == AppVariant.CLIENT) PLATFORM_ONLY_WEB else CLIENT_NOT_ALLOWED
            signOut(message)
            throw ApiException(403, WRONG_APP, message)
        }
        store.put(KEY_ME, ApiJson.encodeToString(Me.serializer(), me))
        me.totpEnabled?.let { setTotpEnabled(it) }
        me.tenant?.let { tenant ->
            store.put(KEY_LAST_TENANT, tenant.slug)
            store.put(KEY_LAST_TENANT_NAME, tenant.name)
        }
        _state.value = SessionState.SignedIn(me)
    }

    private fun clearTokens() {
        store.remove(KEY_ACCESS)
        store.remove(KEY_REFRESH)
        store.remove(KEY_ME)
    }

    private fun ensureServer() {
        if (apiUrl.isBlank()) {
            throw ApiException(0, ApiException.NO_SERVER, "Esta versión de la app no tiene servidor configurado.")
        }
    }

    companion object {
        const val EXPIRED = "Tu sesión expiró. Vuelve a entrar."
        const val PLATFORM_ONLY_WEB = "La app es para las empresas cliente. El equipo de CheckLab entra desde la web."
        const val CLIENT_NOT_ALLOWED = "Esta app es solo para el equipo de CheckLab. Entra con la app CheckLab de tu empresa."
        /** Reto 2FA para una cuenta de cliente: no lo ofrece la app de clientes. */
        internal const val CLIENT_TOTP = "TOTP_PLATFORM_ONLY"
        /** Una cuenta que no corresponde a la app compilada (plataforma en clientes o al revés). */
        const val WRONG_APP = "PLATFORM_USES_WEB"
        internal const val KEY_ACCESS = "session.access"
        internal const val KEY_REFRESH = "session.refresh"
        internal const val KEY_ME = "session.me"
        internal const val KEY_LAST_TENANT = "session.lastTenant"
        internal const val KEY_LAST_TENANT_NAME = "session.lastTenantName"
        internal const val KEY_TOTP = "session.totpEnabled"
    }
}

/** Pantalla raíz que corresponde a cada estado de sesión (guard global). */
enum class Destination { Splash, Login, ChangePassword, Home }

fun destinationFor(state: SessionState): Destination = when (state) {
    SessionState.Restoring -> Destination.Splash
    is SessionState.SignedOut -> Destination.Login
    is SessionState.SignedIn -> when {
        state.me.mustChangePassword -> Destination.ChangePassword
        else -> Destination.Home
    }
}
