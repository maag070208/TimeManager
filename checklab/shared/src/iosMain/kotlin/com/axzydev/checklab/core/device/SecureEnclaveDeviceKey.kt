package com.axzydev.checklab.core.device

import com.axzydev.checklab.core.storage.SecureStore
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFErrorGetCode
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.create
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import platform.Security.SecAccessControlCreateWithFlags
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecKeyCopyExternalRepresentation
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyCreateSignature
import platform.Security.SecKeyRef
import platform.Security.errSecSuccess
import platform.Security.kSecAccessControlBiometryCurrentSet
import platform.Security.kSecAccessControlPrivateKeyUsage
import platform.Security.kSecAttrAccessControl
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrIsPermanent
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecAttrTokenID
import platform.Security.kSecAttrTokenIDSecureEnclave
import platform.Security.kSecClass
import platform.Security.kSecClassKey
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256
import platform.Security.kSecPrivateKeyAttrs
import platform.Security.kSecReturnRef
import platform.Security.kSecUseAuthenticationContext
import platform.posix.uname
import platform.posix.utsname

/**
 * Llave P-256 en el Secure Enclave (en el simulador, en el llavero). Con Face ID
 * o Touch ID configurado, solo firma tras confirmarlo y deja de servir si cambia
 * la biometría del teléfono. El `hardwareId` vive en el llavero de este
 * dispositivo: sobrevive a reinstalar la app.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class SecureEnclaveDeviceKey(private val store: SecureStore) : DeviceKey {
    private val tag = "com.axzydev.checklab.device".encodeToByteArray().toNSData()

    override fun identity(): DeviceIdentity {
        val hardwareId = store.get(HARDWARE_ID) ?: NSUUID().UUIDString.also { store.put(HARDWARE_ID, it) }
        return DeviceIdentity(hardwareId, "IOS", machine())
    }

    override fun publicKey(): DevicePublicKey? {
        val biometricNow = biometryAvailable()
        var key = findKey(null)
        if (key != null && store.get(BIOMETRIC) != "1" && biometricNow) {
            CFRelease(key)
            reset()
            key = null
        }
        if (key == null) key = create(biometricNow) ?: (if (biometricNow) create(false) else null) ?: return null
        val publicKey = SecKeyCopyPublicKey(key)
        CFRelease(key)
        publicKey ?: return null
        val raw = SecKeyCopyExternalRepresentation(publicKey, null)
        CFRelease(publicKey)
        val bytes = (CFBridgingRelease(raw) as? NSData)?.toByteArray() ?: return null
        return DevicePublicKey((SPKI_P256_HEADER + bytes).toNSData().base64EncodedStringWithOptions(0u), store.get(BIOMETRIC) == "1")
    }

    override suspend fun sign(payload: String, reason: String): String = withContext(Dispatchers.IO) {
        val biometric = store.get(BIOMETRIC) == "1"
        val context = LAContext().apply { localizedReason = reason }
        if (biometric) {
            // Una huella o cara nueva cambia el estado del dominio biométrico: la llave ya no es de fiar.
            context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)
            val state = context.evaluatedPolicyDomainState?.base64EncodedStringWithOptions(0u)
            if (state == null) throw DeviceKeyException.Unavailable()
            if (state != store.get(DOMAIN_STATE)) throw DeviceKeyException.Invalidated()
        }
        val key = findKey(context) ?: throw DeviceKeyException.Invalidated()
        memScoped {
            val error = alloc<CFErrorRefVar>()
            val data = CFBridgingRetain(payload.encodeToByteArray().toNSData()) as CFDataRef?
            val signature = SecKeyCreateSignature(key, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, data, error.ptr)
            CFRelease(data)
            CFRelease(key)
            if (signature == null) {
                val code = error.value?.let { CFErrorGetCode(it) } ?: 0L
                error.value?.let { CFRelease(it) }
                throw when (code) {
                    -128L, -2L, -4L, -9L -> DeviceKeyException.Cancelled()
                    -25300L -> DeviceKeyException.Invalidated()
                    -5L, -6L, -7L -> DeviceKeyException.Unavailable()
                    else -> DeviceKeyException.NotRecognized()
                }
            }
            (CFBridgingRelease(signature) as NSData).base64EncodedStringWithOptions(0u)
        }
    }

    override fun reset() {
        val query = dict {
            add(kSecClass, kSecClassKey)
            add(kSecAttrApplicationTag, CFBridgingRetain(tag), retained = true)
        }
        SecItemDelete(query)
        CFRelease(query)
        store.remove(BIOMETRIC)
        store.remove(DOMAIN_STATE)
    }

    private fun biometryAvailable(): Boolean = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)

    private fun findKey(context: LAContext?): SecKeyRef? = memScoped {
        val query = dict {
            add(kSecClass, kSecClassKey)
            add(kSecAttrApplicationTag, CFBridgingRetain(tag), retained = true)
            add(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
            add(kSecReturnRef, kCFBooleanTrue)
            if (context != null) add(kSecUseAuthenticationContext, CFBridgingRetain(context), retained = true)
        }
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        CFRelease(query)
        if (status == errSecSuccess) result.value as SecKeyRef? else null
    }

    /** En el Secure Enclave; si no hay (simulador), en el llavero con el mismo candado. */
    private fun create(biometric: Boolean): SecKeyRef? = createIn(biometric, enclave = true) ?: createIn(biometric, enclave = false)

    private fun createIn(biometric: Boolean, enclave: Boolean): SecKeyRef? {
        val flags = (if (enclave) kSecAccessControlPrivateKeyUsage else 0u) or (if (biometric) kSecAccessControlBiometryCurrentSet else 0u)
        val access = SecAccessControlCreateWithFlags(null, kSecAttrAccessibleWhenUnlockedThisDeviceOnly, flags, null) ?: return null
        val privateAttrs = dict {
            add(kSecAttrIsPermanent, kCFBooleanTrue)
            add(kSecAttrApplicationTag, CFBridgingRetain(tag), retained = true)
            add(kSecAttrAccessControl, access, retained = true)
        }
        val attrs = dict {
            add(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
            add(kSecAttrKeySizeInBits, CFBridgingRetain(NSNumber(int = 256)), retained = true)
            if (enclave) add(kSecAttrTokenID, kSecAttrTokenIDSecureEnclave)
            add(kSecPrivateKeyAttrs, privateAttrs, retained = true)
        }
        val key = SecKeyCreateRandomKey(attrs, null)
        CFRelease(attrs)
        if (key != null) {
            store.put(BIOMETRIC, if (biometric) "1" else "0")
            if (biometric) {
                val context = LAContext()
                context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)
                context.evaluatedPolicyDomainState?.base64EncodedStringWithOptions(0u)?.let { store.put(DOMAIN_STATE, it) }
            }
        }
        return key
    }

    private class DictBuilder(val ref: CFMutableDictionaryRef) {
        fun add(key: CFTypeRef?, value: CFTypeRef?, retained: Boolean = false) {
            CFDictionaryAddValue(ref, key, value)
            if (retained && value != null) CFRelease(value)
        }
    }

    private fun dict(build: DictBuilder.() -> Unit): CFMutableDictionaryRef {
        val ref = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)!!
        DictBuilder(ref).build()
        return ref
    }

    private fun machine(): String = memScoped {
        val info = alloc<utsname>()
        uname(info.ptr)
        info.machine.toKString()
    }

    private companion object {
        const val HARDWARE_ID = "device.hardwareId"
        const val BIOMETRIC = "device.biometric"
        const val DOMAIN_STATE = "device.domainState"

        /** Cabecera DER SPKI de una llave pública EC P-256 sin comprimir (65 bytes). */
        val SPKI_P256_HEADER = byteArrayOf(
            0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x02, 0x01,
            0x06, 0x08, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00,
        )
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray = bytes?.readBytes(length.toInt()) ?: ByteArray(0)
