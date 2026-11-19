package com.axzydev.checklab.nom

/** Motivo de una corrección de checada; el que pide hora muestra el ajuste de hora. */
enum class CorrectionReason(val label: String, val asksTime: Boolean) {
    WRONG_TIME("La hora no es correcta", true),
    WRONG_TYPE("Checé otra cosa (no era este paso)", false),
    NOT_ME("Yo no hice esta checada", false),
    OTHER("Otro motivo", false),
}

private const val LAST_MINUTE = 23 * 60 + 59

/** Mueve la hora propuesta sin salir del mismo día (00:00–23:59). */
fun shiftMinutes(minutes: Int, delta: Int): Int = (minutes + delta).coerceIn(0, LAST_MINUTE)

/** Minutos desde la medianoche → `HH:mm`. */
fun formatMinutes(minutes: Int): String =
    "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"

/** Texto que llega a RH: el motivo elegido más el comentario, si lo hay. */
fun correctionMessage(reason: CorrectionReason, detail: String): String =
    listOf(reason.label, detail.trim()).filter { it.isNotEmpty() }.joinToString(". ")

/**
 * ¿Se puede enviar? La hora equivocada pide una hora distinta; "Otro motivo"
 * pide explicar (el API exige 5 caracteres en el motivo); el resto basta con elegirlo.
 */
fun correctionReady(reason: CorrectionReason, originalMinutes: Int, proposedMinutes: Int, detail: String): Boolean = when (reason) {
    CorrectionReason.WRONG_TIME -> proposedMinutes != originalMinutes
    CorrectionReason.OTHER -> detail.trim().length >= 5
    else -> true
}
