package com.axzydev.checklab.core.share

import androidx.compose.runtime.Composable

/**
 * Contenido a compartir con el menú del sistema. Es texto (CSV o resumen): no
 * se escriben archivos ni se piden permisos de almacenamiento.
 */
data class SharePayload(val subject: String, val text: String)

/** Abre el menú de compartir del sistema; `false` si el equipo no tiene con qué. */
fun interface Sharer {
    fun share(payload: SharePayload): Boolean
}

/** Con el menú nativo ya montado (Android: `ACTION_SEND`; iOS: `UIActivityViewController`). */
@Composable
expect fun rememberSharer(): Sharer
