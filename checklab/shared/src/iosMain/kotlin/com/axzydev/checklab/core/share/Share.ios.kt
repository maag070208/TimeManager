package com.axzydev.checklab.core.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectGetHeight
import platform.CoreGraphics.CGRectGetWidth
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToFile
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
private fun presentShareSheet(items: List<*>): Boolean {
    val top = topViewController() ?: return false
    return runCatching {
        val controller = UIActivityViewController(activityItems = items, applicationActivities = null)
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

@Composable
actual fun rememberSharer(): Sharer = remember {
    Sharer { payload -> presentShareSheet(listOf(payload.text)) }
}

@OptIn(ExperimentalForeignApi::class)
private fun ByteArray.toNSData(): NSData? {
    if (isEmpty()) return NSData()
    return usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = size.toULong()) }
}

@Composable
actual fun rememberFileSharer(): FileSharer = remember {
    FileSharer { payload ->
        runCatching {
            val path = NSTemporaryDirectory() + payload.fileName
            val data = payload.bytes.toNSData() ?: return@runCatching false
            if (!data.writeToFile(path, atomically = true)) return@runCatching false
            val url = NSURL.fileURLWithPath(path)
            presentShareSheet(listOf(url))
        }.getOrDefault(false)
    }
}
