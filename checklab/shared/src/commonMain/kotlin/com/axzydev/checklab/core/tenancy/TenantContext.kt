package com.axzydev.checklab.core.tenancy

import com.axzydev.checklab.core.network.ApiJson
import com.axzydev.checklab.core.storage.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** Cliente que el equipo de CheckLab eligió operar: lo mínimo para la barra y el API. */
@Serializable
data class TenantSummary(
    val id: String,
    val slug: String,
    val name: String,
    val status: String? = null,
    val planName: String? = null,
)

/**
 * Cliente "operado" por el equipo de CheckLab (solo app interna). Se guarda
 * cifrado como la sesión y viaja como `X-Tenant-Id` en cada petición; el API
 * lo usa para resolver datos y permisos del cliente elegido.
 */
class TenantContext(private val store: SecureStore) {
    private val _selected = MutableStateFlow(load())
    val selected: StateFlow<TenantSummary?> = _selected.asStateFlow()

    fun select(tenant: TenantSummary?) {
        if (tenant == null) {
            store.remove(KEY)
        } else {
            store.put(KEY, ApiJson.encodeToString(TenantSummary.serializer(), tenant))
        }
        _selected.value = tenant
    }

    fun clear() = select(null)

    private fun load(): TenantSummary? =
        store.get(KEY)?.let { runCatching { ApiJson.decodeFromString(TenantSummary.serializer(), it) }.getOrNull() }

    companion object {
        const val KEY = "platform.tenant"
    }
}
