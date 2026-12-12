package com.axzydev.checklab.nom

import com.axzydev.checklab.core.device.DeviceKey
import com.axzydev.checklab.core.device.DeviceKeyException
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.network.ApiJson
import com.axzydev.checklab.core.storage.SecureStore
import kotlinx.serialization.Serializable
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** `POST /nom/me/device`: el teléfono de la persona y si RH le exige checar solo desde él. */
@Serializable
data class DeviceRegistration(
    val required: Boolean = false,
    val device: RegisteredDevice? = null,
    /** Este teléfono ya es de otra persona (409 del API); solo lo sabe la app. */
    val ownedByOther: Boolean = false,
) {
    val active: Boolean get() = device?.status == "ACTIVE"
}

@Serializable
data class RegisteredDevice(val id: String, val status: String, val biometric: Boolean = false)

@Serializable
data class DeviceRegisterRequest(
    val hardwareId: String,
    val publicKey: String,
    val platform: String,
    val model: String? = null,
    val biometric: Boolean,
)

/** Firma del teléfono que acompaña a la checada. */
@Serializable
data class DeviceProof(val id: String, val signature: String)

/** Por qué esta persona no puede checar desde este teléfono. */
sealed class DeviceBlock(val message: String) {
    data object NotBiometric : DeviceBlock("Tu empresa te pide checar con huella o Face ID. Configúralo en tu teléfono y vuelve a abrir la app.")
    data object Pending : DeviceBlock("Tu teléfono está por aprobar. Pide a RH que lo apruebe para poder checar.")
    data object OtherPerson : DeviceBlock("Este teléfono está registrado a otra persona. Checa desde tu propio teléfono.")
    data object Revoked : DeviceBlock("RH dio de baja este teléfono para checar. Pídele que lo vuelva a aprobar.")
    data object Unknown : DeviceBlock("Tu empresa te pide checar desde tu teléfono registrado. Conéctate a internet para registrarlo.")
}

/** Lo que impide checar desde aquí, o `null` si se puede (o RH no lo exige). */
fun blockOfDevice(registration: DeviceRegistration?): DeviceBlock? = when {
    registration == null || !registration.required -> null
    registration.ownedByOther -> DeviceBlock.OtherPerson
    registration.device == null -> DeviceBlock.Unknown
    !registration.device.biometric -> DeviceBlock.NotBiometric
    registration.device.status == "PENDING" -> DeviceBlock.Pending
    registration.device.status == "REVOKED" -> DeviceBlock.Revoked
    else -> null
}

/**
 * Teléfono registrado de la persona. Al abrir la app se registra la llave del
 * teléfono; si RH exige checar solo desde él, cada checada va firmada con huella
 * o Face ID. Lo último que dijo el API se guarda cifrado para checar sin red.
 */
class DeviceBinding(private val api: NomApi, private val key: DeviceKey, private val store: SecureStore) {
    private fun cacheKey(userId: String) = "nom.device.$userId"

    fun cached(userId: String): DeviceRegistration? =
        store.get(cacheKey(userId))?.let { runCatching { ApiJson.decodeFromString(DeviceRegistration.serializer(), it) }.getOrNull() }

    private fun save(userId: String, registration: DeviceRegistration) =
        store.put(cacheKey(userId), ApiJson.encodeToString(DeviceRegistration.serializer(), registration))

    /**
     * Registra (o confirma) este teléfono. Sin red devuelve lo último guardado;
     * cualquier otro rechazo del API se propaga.
     */
    suspend fun register(userId: String): DeviceRegistration? {
        val publicKey = key.publicKey() ?: return cached(userId)
        val identity = key.identity()
        val registration = try {
            api.registerDevice(
                DeviceRegisterRequest(identity.hardwareId, publicKey.base64, identity.platform, identity.model, publicKey.biometric),
            )
        } catch (e: ApiException) {
            when {
                e.isNetwork -> return cached(userId)
                e.code == "DEVICE_BELONGS_TO_OTHER_PERSON" ->
                    DeviceRegistration(required = cached(userId)?.required ?: false, ownedByOther = true)
                else -> throw e
            }
        }
        save(userId, registration)
        return registration
    }

    /**
     * Firma la checada con huella o Face ID. Si cambió la biometría del teléfono,
     * borra la llave y registra una nueva (queda por aprobar) antes de avisar.
     */
    suspend fun sign(userId: String, registration: DeviceRegistration, request: PunchRequest): PunchRequest {
        val device = registration.device ?: throw DeviceKeyException.Unavailable()
        val eventId = request.clientEventId ?: error("clientEventId requerido para firmar")
        val payload = listOf("tm-punch-v1", userId, device.id, eventId, request.type.name).joinToString("\n")
        return try {
            request.copy(device = DeviceProof(device.id, key.sign(payload, "Confirma que eres tú para registrar tu ${request.type.label.lowercase()}")))
        } catch (e: DeviceKeyException.Invalidated) {
            key.reset()
            runCatching { register(userId) }
            throw e
        }
    }
}

/** Id de la checada desde que se crea: la firma lo incluye y el API la registra una sola vez. */
@OptIn(ExperimentalUuidApi::class)
fun newEventId(): String = Uuid.random().toString()
