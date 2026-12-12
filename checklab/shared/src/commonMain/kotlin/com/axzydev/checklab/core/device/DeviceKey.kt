package com.axzydev.checklab.core.device

/** Qué teléfono es: `hardwareId` es el mismo para cualquier cuenta que entre en él. */
data class DeviceIdentity(val hardwareId: String, val platform: String, val model: String?)

/** Parte pública de la llave del teléfono (P-256, DER SPKI en Base64). */
data class DevicePublicKey(val base64: String, val biometric: Boolean)

/** Por qué no se pudo firmar la checada con huella o Face ID. */
sealed class DeviceKeyException(message: String) : Exception(message) {
    class Cancelled : DeviceKeyException("Cancelaste la confirmación con huella o Face ID.")
    class NotRecognized : DeviceKeyException("No se reconoció tu huella o tu cara. Vuelve a intentarlo.")
    /** Cambió la huella o el Face ID del teléfono: la llave ya no sirve y hay que registrarla de nuevo. */
    class Invalidated : DeviceKeyException("Cambiaste la huella o el Face ID de tu teléfono.")
    class Unavailable : DeviceKeyException("Configura tu huella o Face ID en el teléfono para checar.")
}

/**
 * Llave del teléfono en el chip seguro (Keystore en Android, Secure Enclave en
 * iOS). Nunca sale del teléfono; si hay huella o Face ID configurada, solo
 * firma después de confirmarla.
 */
interface DeviceKey {
    fun identity(): DeviceIdentity

    /** Crea la llave si falta (o si ahora ya hay huella o Face ID); `null` si el teléfono no puede. */
    fun publicKey(): DevicePublicKey?

    /** Firma con confirmación biométrica; la firma va en Base64 (ECDSA DER). */
    suspend fun sign(payload: String, reason: String): String

    /** Borra la llave para crear otra. */
    fun reset()
}

/** Para pruebas y plataformas sin chip seguro: no hay llave. */
class NoDeviceKey(private val identity: DeviceIdentity = DeviceIdentity("sin-telefono", "ANDROID", null)) : DeviceKey {
    override fun identity() = identity
    override fun publicKey(): DevicePublicKey? = null
    override suspend fun sign(payload: String, reason: String): String = throw DeviceKeyException.Unavailable()
    override fun reset() = Unit
}
