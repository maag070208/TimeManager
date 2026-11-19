package com.axzydev.checklab

import androidx.compose.ui.window.ComposeUIViewController
import com.axzydev.checklab.core.AppVariant
import com.axzydev.checklab.core.storage.iosPlatformModule
import com.axzydev.checklab.di.initKoin
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController

private var koinStarted = false

/** Valor de `Info.plist` (lo define `Config.xcconfig` o `ConfigAdmin.xcconfig`); vacío = sin configurar. */
private fun plist(key: String): String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String)
        ?.takeIf { it.isNotBlank() && !it.startsWith("$(") }

/** URL del API de esta compilación. */
private fun apiUrl(): String = plist("CHECKLAB_API_URL") ?: "http://localhost:4021/api/v1"

/** La app de clientes nunca muestra el acceso del equipo CheckLab; la interna, sí. */
private fun appVariant(): AppVariant = AppVariant.of(plist("CHECKLAB_APP_VARIANT"))

fun MainViewController(): UIViewController {
    if (!koinStarted) {
        initKoin(apiUrl(), iosPlatformModule, appVariant())
        koinStarted = true
    }
    return ComposeUIViewController { App() }
}
