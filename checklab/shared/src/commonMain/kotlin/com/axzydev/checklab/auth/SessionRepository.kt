package com.axzydev.checklab.auth

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.ApiJson
import com.axzydev.checklab.core.network.TokenProvider
import com.axzydev.checklab.core.storage.SecureStore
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
    clientFactory: (TokenProvider) -> HttpClient,
) : TokenProvider {
    val client: HttpClient = clientFactory(this)
    private val api = AuthApi(client)
    private val refreshMutex = Mutex()

    private val _state = MutableStateFlow<SessionState>(SessionState.Restoring)
    val state: StateFlow<SessionState> = _state.asStateFlow()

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
     * Siempre con el código de una empresa. Una cuenta que pide 2FA (equipo
     * CheckLab) no entra: la app es solo para las empresas cliente.
     */
    suspend fun login(tenant: String?, username: String, password: String) {
        ensureServer()
        val slug = tenant?.trim()?.lowercase().orEmpty()
        if (slug.isEmpty()) throw ApiException(400, "TENANT_REQUIRED", "Escribe el código de tu empresa.")
        when (val result = api.login(LoginRequest(username.trim(), password, slug))) {
            is LoginResult.Session -> completeLogin(result.tokens)
            is LoginResult.Challenge -> throw ApiException(403, CLIENT_TOTP, "Esta cuenta necesita verificación en dos pasos desde la web.")
        }
    }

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

    suspend fun changePassword(currentPassword: String, newPassword: String) {
        api.changePassword(currentPassword, newPassword)
        saveMe(api.me())
    }

    fun signOut(notice: String? = null) {
        clearTokens()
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

    /** Solo personas de una empresa cliente; el equipo CheckLab entra desde la web. */
    private fun belongsHere(me: Me): Boolean = !me.isPlatform

    private fun saveMe(me: Me) {
        if (!belongsHere(me)) {
            signOut(PLATFORM_ONLY_WEB)
            throw ApiException(403, WRONG_APP, PLATFORM_ONLY_WEB)
        }
        store.put(KEY_ME, ApiJson.encodeToString(Me.serializer(), me))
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
        /** Reto 2FA para una cuenta de cliente: no lo ofrece la app de clientes. */
        internal const val CLIENT_TOTP = "TOTP_PLATFORM_ONLY"
        /** Una cuenta del equipo CheckLab en la app de clientes. */
        const val WRONG_APP = "PLATFORM_USES_WEB"
        internal const val KEY_ACCESS = "session.access"
        internal const val KEY_REFRESH = "session.refresh"
        internal const val KEY_ME = "session.me"
        internal const val KEY_LAST_TENANT = "session.lastTenant"
        internal const val KEY_LAST_TENANT_NAME = "session.lastTenantName"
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
