package com.axzydev.checklab.core.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerMode
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume

/** La vista que está al frente: la raíz de la ventana o lo que esté presentado sobre ella. */
private fun topViewController(): UIViewController? {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    var top = root
    while (true) top = top.presentedViewController ?: break
    return top
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size <= 0) return ByteArray(0)
    val result = ByteArray(size)
    result.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return result
}

private fun pickedFrom(url: NSURL): PickedFile? {
    val name = url.lastPathComponent ?: "archivo"
    val data = NSData.dataWithContentsOfURL(url) ?: return null
    return PickedFile(name, mimeForFile(name), data.toByteArray(), data.length.toLong())
}

private class DocumentPickerDelegate(
    private val onDone: (PickedFile?) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onDone((didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let { pickedFrom(it) })
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onDone(null)
    }
}

private class PhotoPickerDelegate(
    private val onDone: (PickedFile?) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val result = didFinishPicking.firstOrNull() as? PHPickerResult
        if (result == null) {
            onDone(null)
            return
        }
        val provider = result.itemProvider
        provider.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
            val suggested = provider.suggestedName ?: "foto"
            val name = if (fileExtension(suggested).isEmpty()) "$suggested.jpg" else suggested
            onDone(data?.let { PickedFile(name, mimeForFile(name), it.toByteArray(), it.length.toLong()) })
        }
    }
}

/**
 * Selector de iOS: `UIDocumentPicker` para archivos (.xlsx, PDF) y `PHPicker`
 * para fotos (sin pedir permiso de fototeca).
 */
private class IosFilePicker {
    private var documentDelegate: DocumentPickerDelegate? = null
    private var photoDelegate: PhotoPickerDelegate? = null

    suspend fun pickDocument(): PickedFile? = suspendCancellableCoroutine { continuation ->
        val top = topViewController()
        if (top == null) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        val delegate = DocumentPickerDelegate { file ->
            documentDelegate = null
            if (continuation.isActive) continuation.resume(file)
        }
        documentDelegate = delegate
        val picker = UIDocumentPickerViewController(
            documentTypes = listOf("public.data"),
            inMode = UIDocumentPickerMode.UIDocumentPickerModeOpen,
        )
        picker.delegate = delegate
        top.presentViewController(picker, animated = true, completion = null)
        continuation.invokeOnCancellation { documentDelegate = null }
    }

    suspend fun pickPhoto(): PickedFile? = suspendCancellableCoroutine { continuation ->
        val top = topViewController()
        if (top == null) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        val configuration = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter
            selectionLimit = 1
        }
        val delegate = PhotoPickerDelegate { file ->
            photoDelegate = null
            if (continuation.isActive) continuation.resume(file)
        }
        photoDelegate = delegate
        val picker = PHPickerViewController(configuration = configuration)
        picker.delegate = delegate
        top.presentViewController(picker, animated = true, completion = null)
        continuation.invokeOnCancellation { photoDelegate = null }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberFilePicker(mimeTypes: List<String>, onPicked: (PickedFile?) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onPicked)
    val picker = remember { IosFilePicker() }
    val images = mimeTypes.any { it.startsWith("image/") }
    return remember(picker, images, scope) {
        {
            scope.launch {
                val file = runCatching { if (images) picker.pickPhoto() else picker.pickDocument() }.getOrNull()
                latest(file)
            }
        }
    }
}
