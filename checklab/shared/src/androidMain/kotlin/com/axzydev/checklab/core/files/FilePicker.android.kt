package com.axzydev.checklab.core.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream

/**
 * Selector de documentos del sistema (`OpenDocument`): no pide permisos de
 * almacenamiento y sirve tanto para .xlsx como para imágenes y PDF.
 */
@Composable
actual fun rememberFilePicker(mimeTypes: List<String>, onPicked: (PickedFile?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            latest(null)
            return@rememberLauncherForActivityResult
        }
        latest(runCatching { readPickedFile(context, uri) }.getOrNull())
    }
    return remember(launcher, mimeTypes) {
        { launcher.launch(mimeTypes.ifEmpty { listOf("*/*") }.toTypedArray()) }
    }
}

private fun readPickedFile(context: Context, uri: Uri): PickedFile? {
    val resolver = context.contentResolver
    var name = "archivo"
    var reportedSize = -1L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            name = cursor.getString(0) ?: name
            if (!cursor.isNull(1)) reportedSize = cursor.getLong(1)
        }
    }
    val mime = resolver.getType(uri) ?: mimeForFile(name)
    val cap = MAX_UPLOAD_BYTES.toInt() + 1
    val bytes = resolver.openInputStream(uri)?.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (output.size() < cap) {
            val read = input.read(buffer, 0, minOf(buffer.size, cap - output.size()))
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.toByteArray()
    } ?: return null
    return PickedFile(
        name = name,
        mime = mime,
        bytes = bytes,
        sizeBytes = if (reportedSize >= 0) reportedSize else bytes.size.toLong(),
    )
}
