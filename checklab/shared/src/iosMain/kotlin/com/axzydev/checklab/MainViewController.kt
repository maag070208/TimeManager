package com.axzydev.checklab

import androidx.compose.ui.window.ComposeUIViewController
import com.axzydev.checklab.core.storage.iosPlatformModule
import com.axzydev.checklab.di.initKoin
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController

private var koinStarted = false

/** Valor de `Info.plist` (lo define `Config.xcconfig`); vacío = sin configurar. */
private fun plist(key: String): String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String)
        ?.takeIf { it.isNotBlank() && !it.startsWith("$(") }

/** URL del API de esta compilación. */
private fun apiUrl(): String = plist("CHECKLAB_API_URL") ?: "http://localhost:4021/api/v1"

fun MainViewController(): UIViewController {
    if (!koinStarted) {
        initKoin(apiUrl(), iosPlatformModule)
        koinStarted = true
    }
    return ComposeUIViewController { App() }
}
