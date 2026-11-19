package com.axzydev.checklab.core.files

import androidx.compose.runtime.Composable

/**
 * Archivo elegido en el selector del sistema. [sizeBytes] es el tamaño real
 * reportado por el sistema: el lector corta la lectura al límite permitido para
 * no cargar en memoria un archivo enorme, y la validación lo rechaza.
 */
class PickedFile(
    val name: String,
    val mime: String,
    val bytes: ByteArray,
    val sizeBytes: Long = bytes.size.toLong(),
)

/** Límite de la importación masiva (`users/import` acepta 10 MB). */
const val MAX_UPLOAD_BYTES = 10L * 1024L * 1024L

/** Límite de documentos del expediente (el API acepta 15 MB). */
const val MAX_DOCUMENT_BYTES = 15L * 1024L * 1024L

val XLSX_MIME_TYPES = listOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    // Algunos proveedores de archivos no reconocen el .xlsx y lo entregan como binario.
    "application/octet-stream",
)

val IMAGE_MIME_TYPES = listOf("image/*")

val DOCUMENT_MIME_TYPES = listOf(
    "application/pdf",
    "image/jpeg",
    "image/png",
    "image/webp",
)

/** Extensión en minúsculas sin el punto; `""` si el nombre no trae. */
fun fileExtension(name: String): String = name.substringAfterLast('.', "").lowercase()

/** Mimetype por extensión, para lo que el sistema no reporta (selector de iOS). */
fun mimeForFile(name: String): String = when (fileExtension(name)) {
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "xls" -> "application/vnd.ms-excel"
    "pdf" -> "application/pdf"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "heic" -> "image/heic"
    else -> "application/octet-stream"
}

/** `2.4 MB`, `850 KB`: etiqueta del tamaño para las pantallas. */
fun humanFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> {
        val tenths = (bytes * 10 + 524288) / (1024 * 1024)
        if (tenths % 10 == 0L) "${tenths / 10} MB" else "${tenths / 10}.${tenths % 10} MB"
    }
    bytes >= 1024L -> "${(bytes + 512) / 1024} KB"
    else -> "$bytes B"
}

/**
 * Abre el selector del sistema y entrega el archivo (o `null` si se cancela).
 * Devuelve la función que abre el selector; `mimeTypes` vacío deja elegir cualquier archivo.
 */
@Composable
expect fun rememberFilePicker(mimeTypes: List<String>, onPicked: (PickedFile?) -> Unit): () -> Unit
