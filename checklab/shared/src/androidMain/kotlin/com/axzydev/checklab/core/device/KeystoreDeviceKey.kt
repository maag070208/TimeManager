package com.axzydev.checklab.core.device

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Llave P-256 en el Android Keystore. Con huella configurada (Android 9+) la
 * llave exige la huella en cada firma y se invalida si se agrega otra huella.
 * Sin huella queda una llave sin biometría: sirve a quien RH no le exige el
 * teléfono, y se cambia por una biométrica en cuanto haya huella.
 */
class KeystoreDeviceKey(private val app: Application) : DeviceKey {
    private val prefs = app.getSharedPreferences("checklab.device", Context.MODE_PRIVATE)
    @Volatile private var activity: Activity? = null

    init {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) { activity = a }
            override fun onActivityPaused(a: Activity) { if (activity === a) activity = null }
            override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
            override fun onActivityStarted(a: Activity) = Unit
            override fun onActivityStopped(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }

    private val keyStore: KeyStore get() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    @SuppressLint("HardwareIds")
    override fun identity() = DeviceIdentity(
        hardwareId = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID) ?: "android-desconocido",
        platform = "ANDROID",
        model = listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" "),
    )

    override fun publicKey(): DevicePublicKey? {
        if (!keyStore.containsAlias(ALIAS)) {
            // Primero con huella; si el teléfono no tiene, una llave sin biometría.
            if (!generate(biometric = true) && !generate(biometric = false)) return null
        } else if (!prefs.getBoolean(BIOMETRIC, false) && biometricReady()) {
            generate(biometric = true)
        }
        val certificate = keyStore.getCertificate(ALIAS) ?: return null
        return DevicePublicKey(Base64.encodeToString(certificate.publicKey.encoded, Base64.NO_WRAP), prefs.getBoolean(BIOMETRIC, false))
    }

    /** Hay huella fuerte configurada (Android 10+; antes no se puede saber sin intentarlo). */
    private fun biometricReady(): Boolean {
        val manager = app.getSystemService(android.hardware.biometrics.BiometricManager::class.java) ?: return false
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                manager.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG) == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                @Suppress("DEPRECATION") (manager.canAuthenticate() == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS)
            else -> false
        }
    }

    private fun generate(biometric: Boolean): Boolean {
        if (biometric && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .apply {
                    if (biometric) {
                        setUserAuthenticationRequired(true)
                        setInvalidatedByBiometricEnrollment(true)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                        }
                    }
                }
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).apply { initialize(spec) }.generateKeyPair()
            prefs.edit().putBoolean(BIOMETRIC, biometric).apply()
        }.isSuccess
    }

    override suspend fun sign(payload: String, reason: String): String {
        val key = keyStore.getKey(ALIAS, null) as? PrivateKey ?: throw DeviceKeyException.Unavailable()
        val signature = Signature.getInstance("SHA256withECDSA")
        try {
            signature.initSign(key)
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw DeviceKeyException.Invalidated()
        }
        if (!prefs.getBoolean(BIOMETRIC, false)) {
            signature.update(payload.toByteArray())
            return Base64.encodeToString(signature.sign(), Base64.NO_WRAP)
        }
        val unlocked = authenticate(signature, reason)
        unlocked.update(payload.toByteArray())
        return Base64.encodeToString(unlocked.sign(), Base64.NO_WRAP)
    }

    private suspend fun authenticate(signature: Signature, reason: String): Signature {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) throw DeviceKeyException.Unavailable()
        val host = activity ?: throw DeviceKeyException.Unavailable()
        return suspendCancellableCoroutine { cont ->
            val cancel = CancellationSignal()
            cont.invokeOnCancellation { cancel.cancel() }
            val prompt = BiometricPrompt.Builder(host)
                .setTitle("Confirma que eres tú")
                .setSubtitle(reason)
                .setNegativeButton("Cancelar", host.mainExecutor) { _, _ -> if (cont.isActive) cont.resumeWithException(DeviceKeyException.Cancelled()) }
                .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG) }
                .build()
            prompt.authenticate(
                BiometricPrompt.CryptoObject(signature),
                cancel,
                host.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val unlocked = result.cryptoObject?.signature
                        if (!cont.isActive) return
                        if (unlocked != null) cont.resume(unlocked) else cont.resumeWithException(DeviceKeyException.NotRecognized())
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (!cont.isActive) return
                        val error = when (errorCode) {
                            BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> DeviceKeyException.Cancelled()
                            BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS, BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT, BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE -> DeviceKeyException.Unavailable()
                            else -> DeviceKeyException.NotRecognized()
                        }
                        cont.resumeWithException(error)
                    }
                },
            )
        }
    }

    override fun reset() {
        runCatching { keyStore.deleteEntry(ALIAS) }
        prefs.edit().remove(BIOMETRIC).apply()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "checklab.device"
        const val BIOMETRIC = "biometric"
    }
}
