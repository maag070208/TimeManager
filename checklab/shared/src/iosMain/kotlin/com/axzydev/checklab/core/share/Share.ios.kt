package com.axzydev.checklab.core.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectGetHeight
import platform.CoreGraphics.CGRectGetWidth
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

/** La vista que está al frente: la raíz de la ventana o lo que esté presentado sobre ella. */
private fun topViewController(): UIViewController? {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    var top = root
    while (true) top = top.presentedViewController ?: break
    return top
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberSharer(): Sharer = remember {
    Sharer { payload ->
        val top = topViewController() ?: return@Sharer false
        runCatching {
            val controller = UIActivityViewController(activityItems = listOf(payload.text), applicationActivities = null)
            controller.popoverPresentationController?.let { popover ->
                val view = top.view
                popover.sourceView = view
                if (view != null) {
                    popover.sourceRect = CGRectMake(CGRectGetWidth(view.bounds) / 2.0, CGRectGetHeight(view.bounds) / 2.0, 0.0, 0.0)
                }
            }
            top.presentViewController(controller, animated = true, completion = null)
            true
        }.getOrDefault(false)
    }
}
