package com.axzydev.checklab.nom

import com.axzydev.checklab.core.network.ApiJson
import com.axzydev.checklab.core.storage.SecureStore
import kotlinx.serialization.Serializable

/** Lo último que se leyó de Mi jornada, para checar bien aunque la app abra sin red. */
@Serializable
data class WorkdaySnapshot(
    val history: List<MyPunch> = emptyList(),
    val geoEnabled: Boolean = true,
    val lunchEnabled: Boolean = true,
    val canPunch: Boolean = true,
    val punchChannels: List<String> = emptyList(),
    val corrections: List<MyCorrection> = emptyList(),
)

/** Guarda el [WorkdaySnapshot] cifrado y por persona, igual que la cola de checadas. */
class WorkdayCache(private val store: SecureStore, userId: String) {
    private val key = "nom.workday.$userId"

    fun load(): WorkdaySnapshot? =
        store.get(key)?.let { runCatching { ApiJson.decodeFromString(WorkdaySnapshot.serializer(), it) }.getOrNull() }

    fun save(snapshot: WorkdaySnapshot) = store.put(key, ApiJson.encodeToString(WorkdaySnapshot.serializer(), snapshot))
}
