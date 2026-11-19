package com.axzydev.checklab.clocks

import com.axzydev.checklab.core.time.dateTimeInZone

/** Códigos de alerta del resumen (`clock-summary.ts`); el orden ya viene del API. */
private val CLOCK_ALERT_TEXT = mapOf(
    "UNLINKED" to "Números del reloj sin vincular a una persona",
    "NO_RESPONSE" to "Reloj sin respuesta",
    "CREDENTIALS" to "El reloj rechazó el usuario o la contraseña",
    "SYNC_ERROR" to "La última sincronización falló",
    "PENDING_REMOVALS" to "Bajas del reloj por confirmar",
    "REAPPEARED" to "Personas dadas de baja que reaparecieron en el reloj",
    "SUSPICIOUS_ROSTER" to "La corrida del padrón salió sospechosa",
)

internal fun clockAlertText(code: String): String = CLOCK_ALERT_TEXT[code] ?: code

internal fun clockAlertTone(severity: String): AttendanceTone = when (severity) {
    "critical" -> AttendanceTone.Bad
    "warning" -> AttendanceTone.Warn
    else -> AttendanceTone.Neutral
}

/** `ConnectionState` del API en palabras. */
internal fun connectionLabel(connection: String): String = when (connection) {
    "ONLINE" -> "En línea"
    "NO_RESPONSE" -> "Sin conexión"
    "PAUSED_CREDENTIALS" -> "Credenciales rechazadas"
    else -> "Sin leer"
}

internal fun connectionTone(connection: String): AttendanceTone = when (connection) {
    "ONLINE" -> AttendanceTone.Good
    "NO_RESPONSE", "PAUSED_CREDENTIALS" -> AttendanceTone.Bad
    else -> AttendanceTone.Neutral
}

/** Estado de la sincronización de un reloj (`clockStatus` de la web). */
internal fun deviceSyncLabel(device: TimeClockDevice): String = when {
    device.pausedByCredentials -> "Sincronización pausada por credenciales"
    device.inProgress != null -> "Sincronizando ahora"
    device.lastRun != null && !device.lastRun.ok -> "El último intento falló"
    device.syncedAt != null -> "Sincronizada"
    else -> "Sin sincronizar"
}

internal fun deviceSyncTone(device: TimeClockDevice): AttendanceTone = when {
    device.pausedByCredentials -> AttendanceTone.Bad
    device.inProgress != null -> AttendanceTone.Neutral
    device.lastRun != null && !device.lastRun.ok -> AttendanceTone.Bad
    device.syncedAt != null -> AttendanceTone.Good
    else -> AttendanceTone.Neutral
}

internal fun triggerLabel(trigger: String): String = when (trigger) {
    "AUTO" -> "Automática"
    "MANUAL" -> "Manual"
    "IMPORT" -> "Importación"
    "REGISTER" -> "Alta del reloj"
    else -> trigger
}

internal fun clockStamp(iso: String?, timezone: String): String =
    iso?.let { dateTimeInZone(it, timezone) } ?: "—"

// ── Validaciones de formularios (los textos del API llegan localizados; estas son las del cliente) ──

internal fun validateClockUrl(value: String): String? {
    val url = value.trim()
    return when {
        url.isEmpty() -> "Escribe la dirección del reloj (IP o URL)."
        url.any { it.isWhitespace() } -> "La dirección no puede llevar espacios."
        url.startsWith("http://") || url.startsWith("https://") || !url.contains("://") -> null
        else -> "Solo se admite http:// o https://."
    }
}

internal fun validateClockName(value: String): String? = when {
    value.isBlank() -> "Escribe un nombre para identificar el reloj."
    value.trim().length > 80 -> "El nombre admite hasta 80 caracteres."
    else -> null
}

internal fun validateEmployeeNumber(value: String): String? {
    val number = value.trim()
    return when {
        number.isEmpty() -> "Escribe el número del reloj."
        !number.matches(Regex("^[0-9A-Za-z]{1,32}$")) -> "Solo letras y números, hasta 32."
        else -> null
    }
}

internal fun validatePersonName(value: String): String? = when {
    value.trim().length < 2 -> "Escribe el nombre completo (mínimo 2 caracteres)."
    value.trim().length > 64 -> "El nombre admite hasta 64 caracteres."
    else -> null
}

internal fun validateCardNumber(value: String): String? = when {
    value.isBlank() -> "Escribe el número de la tarjeta."
    !value.trim().matches(Regex("^[0-9]{1,20}$")) -> "Solo dígitos, hasta 20."
    else -> null
}

internal fun validateRemovalReason(value: String): String? = when {
    value.trim().length < 3 -> "Explica el motivo (mínimo 3 caracteres)."
    value.trim().length > 500 -> "El motivo admite hasta 500 caracteres."
    else -> null
}

/** La contraseña del reloj es write-only: se valida solo si se escribe algo. */
internal fun validateClockPassword(user: String, password: String): String? = when {
    user.isNotBlank() && password.isBlank() -> "Escribe la contraseña del reloj."
    password.isNotBlank() && user.isBlank() -> "Escribe el usuario del reloj."
    else -> null
}

// ── Diferencias: números del reloj ↔ personas del sistema ──────────────────

internal val CLOCK_EMPLOYEE_STATUSES = listOf("LINKED", "UNLINKED", "SUGGESTED")

internal fun employeeStatusLabel(status: String): String = when (status) {
    "LINKED" -> "Vinculados"
    "UNLINKED" -> "Sin vincular"
    "SUGGESTED" -> "Con sugerencia"
    else -> "Todos"
}

internal fun clockEmployeeStatus(row: ClockEmployee): String = when {
    row.link != null -> "Linked"
    row.suggestion != null -> "Suggested"
    else -> "Unlinked"
}

internal fun clockEmployeeStatusLabel(row: ClockEmployee): String = when {
    row.link != null -> "Vinculado"
    row.suggestion != null -> "Sugerencia"
    else -> "Sin vincular"
}

/** A qué números del reloj está asignada cada persona. El esquema permite más de uno. */
internal fun assignmentByUser(rows: List<ClockEmployee>): Map<String, List<String>> = buildMap {
    for (row in rows) {
        val link = row.link ?: continue
        put(link.userId, (get(link.userId) ?: emptyList()) + row.employeeNumber)
    }
}

internal fun missingLinkCount(rows: List<ClockEmployee>): Int = rows.count { it.link == null }

internal fun freePeople(users: List<ClockSystemUser>, assigned: Map<String, List<String>>): List<ClockSystemUser> =
    users.filter { it.active && assigned[it.id].isNullOrEmpty() }

/** Sin acentos ni mayúsculas: el nombre del reloj viene como lo escribió el equipo. */
internal fun normalized(value: String): String = buildString {
    for (char in value.lowercase()) {
        when (char) {
            'á', 'à', 'ä', 'â' -> append('a')
            'é', 'è', 'ë', 'ê' -> append('e')
            'í', 'ì', 'ï', 'î' -> append('i')
            'ó', 'ò', 'ö', 'ô' -> append('o')
            'ú', 'ù', 'ü', 'û' -> append('u')
            'ñ' -> append('n')
            else -> append(char)
        }
    }
}

internal fun matchesQuery(text: String, query: String): Boolean =
    query.isBlank() || normalized(text).contains(normalized(query.trim()))

// ── Inspección ──────────────────────────────────────────────────────────────

/** Código `minor` ISAPI de una checada registrada por el reloj. */
internal fun minorLabel(minor: Int): String = when (minor) {
    75 -> "Rostro"
    38 -> "Huella"
    1 -> "Tarjeta"
    104 -> "Intento no válido"
    else -> "Otro ($minor)"
}

internal val CLOCK_DIAGNOSTIC_DAYS = listOf(1, 2, 7, 30)

internal fun diagnosticDaysLabel(days: Int): String = when (days) {
    1 -> "Hoy"
    2 -> "2 días"
    7 -> "7 días"
    else -> "30 días"
}

/** Resumen legible de una corrida del padrón (`RosterRunResult`). */
internal fun rosterRunText(result: RosterRunResult): String = buildList {
    add(plural(result.newCount, "persona en el reloj", "personas en el reloj"))
    if (result.added > 0) add("${result.added} nueva(s) al padrón")
    if (result.removalPending > 0) add("${result.removalPending} baja(s) por confirmar")
    if (result.cancelled > 0) add("${result.cancelled} baja(s) cancelada(s)")
    if (result.reappeared > 0) add("${result.reappeared} reaparición(es)")
}.joinToString(" · ")

internal fun devicesSyncSummary(status: TimeClockStatus): String = buildString {
    val total = status.devices.size
    if (total == 0) return@buildString
    append(plural(total, "reloj", "relojes"))
    val online = status.devices.count { !it.pausedByCredentials && it.lastRun?.ok == true }
    if (online > 0) append(" · $online al día")
    val failed = status.devices.count { it.lastRun != null && !it.lastRun.ok }
    if (failed > 0) append(" · $failed con fallo")
}

internal fun peopleCountText(people: ClockPeopleList): String =
    "${plural(people.people.size, "persona", "personas")} · ${plural(people.cards.size, "tarjeta", "tarjetas")}"
