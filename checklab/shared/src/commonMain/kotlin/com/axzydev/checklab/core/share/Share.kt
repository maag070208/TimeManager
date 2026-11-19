package com.axzydev.checklab.core.share

import androidx.compose.runtime.Composable

/**
 * Contenido a compartir con el menú del sistema. Es texto (CSV o resumen): no
 * se escriben archivos ni se piden permisos de almacenamiento.
 */
data class SharePayload(val subject: String, val text: String)

/** Archivo a compartir (p. ej. el PDF de Asistencias): bytes + nombre + tipo MIME. */
data class FileSharePayload(val fileName: String, val bytes: ByteArray, val mimeType: String, val subject: String)

/** Abre el menú de compartir del sistema; `false` si el equipo no tiene con qué. */
fun interface Sharer {
    fun share(payload: SharePayload): Boolean
}

/** Comparte un archivo con el menú del sistema; `false` si no se pudo guardar/abrir. */
fun interface FileSharer {
    fun share(payload: FileSharePayload): Boolean
}

/** Con el menú nativo ya montado (Android: `ACTION_SEND`; iOS: `UIActivityViewController`). */
@Composable
expect fun rememberSharer(): Sharer

/** Igual que [rememberSharer] pero adjunta un archivo real (caché privada / temporal). */
@Composable
expect fun rememberFileSharer(): FileSharer
