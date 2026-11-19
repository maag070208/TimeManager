package com.axzydev.checklab.people

import com.axzydev.checklab.core.network.ApiException
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

// ── Validaciones del formulario de cuenta (mismas reglas que la web) ──────

object FormLimits {
    const val USERNAME_MIN = 3
    const val USERNAME_MAX = 30
    const val PASSWORD_MIN = 12
    const val PASSWORD_MAX = 72
    const val MAX_NAME_LENGTH = 100
    const val EMPLOYEE_NUMBER_MAX = 30
    const val JOB_TITLE_MAX = 100
    const val EMAIL_MAX = 254
}

/** Mensaje de error del API traducido a la clave de campo cuando se puede. */
fun fieldOfDuplicate(code: String?): String? = when (code) {
    "USERNAME_TAKEN" -> "username"
    "EMAIL_TAKEN" -> "email"
    "EMPLOYEE_NUMBER_TAKEN" -> "employeeNumber"
    else -> null
}

fun usernameProblem(value: String): String? {
    val v = value.trim()
    return when {
        v.isEmpty() -> "Escribe el nombre de usuario."
        v.length < FormLimits.USERNAME_MIN -> "Mínimo ${FormLimits.USERNAME_MIN} caracteres."
        v.length > FormLimits.USERNAME_MAX -> "Máximo ${FormLimits.USERNAME_MAX} caracteres."
        else -> null
    }
}

fun passwordProblem(value: String, required: Boolean): String? = when {
    value.isEmpty() -> if (required) "Escribe una contraseña provisional." else null
    value.length < FormLimits.PASSWORD_MIN -> "Mínimo ${FormLimits.PASSWORD_MIN} caracteres."
    value.length > FormLimits.PASSWORD_MAX -> "Máximo ${FormLimits.PASSWORD_MAX} caracteres."
    else -> null
}

fun nameProblem(value: String): String? = when {
    value.trim().isEmpty() -> "Escribe el nombre."
    value.trim().length > FormLimits.MAX_NAME_LENGTH -> "Máximo ${FormLimits.MAX_NAME_LENGTH} caracteres."
    else -> null
}

fun emailProblem(value: String): String? {
    val v = value.trim()
    return when {
        v.isEmpty() -> null
        v.length > FormLimits.EMAIL_MAX -> "Máximo ${FormLimits.EMAIL_MAX} caracteres."
        !isValidEmail(v) -> "Escribe un correo válido."
        else -> null
    }
}

fun employeeNumberProblem(value: String, required: Boolean): String? {
    val v = value.trim()
    return when {
        v.isEmpty() && required -> "Escribe el número de empleado."
        v.length > FormLimits.EMPLOYEE_NUMBER_MAX -> "Máximo ${FormLimits.EMPLOYEE_NUMBER_MAX} caracteres."
        else -> null
    }
}

fun jobTitleProblem(value: String): String? =
    if (value.trim().length > FormLimits.JOB_TITLE_MAX) "Máximo ${FormLimits.JOB_TITLE_MAX} caracteres." else null

fun isValidEmail(value: String?): Boolean {
    val v = value?.trim().orEmpty()
    if (v.isEmpty()) return false
    val at = v.indexOf('@')
    if (at <= 0 || at != v.lastIndexOf('@')) return false
    val domain = v.substring(at + 1)
    return domain.contains('.') && !domain.startsWith('.') && !domain.endsWith('.') && v.none { it.isWhitespace() }
}

/** RFC mexicano: persona física (13) o moral (12), tolera minúsculas. */
fun isValidRfc(value: String?): Boolean {
    val v = value?.trim()?.uppercase().orEmpty()
    if (v.length !in 12..13) return false
    val prefix = if (v.length == 13) 4 else 3
    if (!v.take(prefix).all { it in 'A'..'Z' || it == 'Ñ' || it == '&' }) return false
    if (!v.substring(prefix, prefix + 6).all { it.isDigit() }) return false
    return v.drop(prefix + 6).all { it in 'A'..'Z' || it.isDigit() }
}

fun isValidCurp(value: String?): Boolean {
    val v = value?.trim()?.uppercase().orEmpty()
    if (v.length != 18) return false
    if (!v.take(4).all { it in 'A'..'Z' }) return false
    if (!v.substring(4, 10).all { it.isDigit() }) return false
    return v.drop(10).all { it in 'A'..'Z' || it.isDigit() }
}

fun isValidNss(value: String?): Boolean = value?.trim().orEmpty().let { it.length == 11 && it.all(Char::isDigit) }

fun isValidPhone(value: String?): Boolean {
    val digits = value?.filter(Char::isDigit).orEmpty()
    return digits.length in 10..13
}

fun isValidPostal(value: String?): Boolean = value?.trim().orEmpty().let { it.length == 5 && it.all(Char::isDigit) }

fun rfcProblem(value: String): String? = if (value.isBlank() || isValidRfc(value)) null else "RFC con formato inválido."
fun curpProblem(value: String): String? = if (value.isBlank() || isValidCurp(value)) null else "CURP con formato inválido."
fun nssProblem(value: String): String? = if (value.isBlank() || isValidNss(value)) null else "El NSS debe tener 11 dígitos."
fun phoneProblem(value: String): String? = if (value.isBlank() || isValidPhone(value)) null else "Teléfono de 10 a 13 dígitos."
fun postalProblem(value: String): String? = if (value.isBlank() || isValidPostal(value)) null else "Código postal de 5 dígitos."

/** Usuario sugerido: primernombre.primerapellido, sin acentos ni espacios. */
fun suggestUsername(name: String, paternal: String): String {
    fun slug(value: String) = value.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        .replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u")
        .replace("Á", "a").replace("É", "e").replace("Í", "i").replace("Ó", "o").replace("Ú", "u")
        .replace("ñ", "n").replace("Ñ", "n")
        .lowercase()
        .filter { it in 'a'..'z' || it in '0'..'9' }
    val first = slug(name)
    val last = slug(paternal)
    return if (first.isNotEmpty() && last.isNotEmpty()) "$first.$last" else ""
}

// ── Fechas y zona del cliente ─────────────────────────────────────────────

fun dateKeyInZone(iso: String, timezone: String): String? = runCatching {
    Instant.parse(iso).toLocalDateTime(TimeZone.of(timezone)).date.toString()
}.getOrNull()

fun shiftDateKey(key: String, days: Int): String =
    LocalDate.parse(key).let { if (days >= 0) it.plus(DatePeriod(days = days)) else it.minus(DatePeriod(days = -days)) }.toString()

// ── Historial de la cuenta (familias y totales, como `user-history` web) ──

const val HISTORY_FAMILY_ACCOUNT = "account"
const val HISTORY_FAMILY_OTHER = "other"

fun historyFamily(type: String): String =
    if (type == "USER_DEACTIVATED" || type == "USER_REACTIVATED") HISTORY_FAMILY_ACCOUNT else HISTORY_FAMILY_OTHER

data class HistoryStats(
    val sorted: List<UserHistoryEntry>,
    val account: Int,
    val other: Int,
    val days: Int,
    val newest: UserHistoryEntry?,
    val oldest: UserHistoryEntry?,
)

fun historyStats(entries: List<UserHistoryEntry>, timezone: String): HistoryStats {
    val sorted = entries.sortedByDescending { it.timestamp }
    val days = sorted.mapNotNull { dateKeyInZone(it.timestamp, timezone) }.distinct()
    return HistoryStats(
        sorted = sorted,
        account = sorted.count { historyFamily(it.type) == HISTORY_FAMILY_ACCOUNT },
        other = sorted.count { historyFamily(it.type) == HISTORY_FAMILY_OTHER },
        days = days.size,
        newest = sorted.firstOrNull(),
        oldest = sorted.lastOrNull(),
    )
}

// ── Tablero de expedientes ────────────────────────────────────────────────

const val RECORD_REQUIRED = "REQUIRED"
const val RECORD_INCOMPLETE = "INCOMPLETE"
const val RECORD_COMPLETE = "COMPLETE"

fun recordStatus(row: RecordRow): String = when {
    row.missingRequired.isNotEmpty() -> RECORD_REQUIRED
    row.missingDocuments.isNotEmpty() || row.missingFields.isNotEmpty() -> RECORD_INCOMPLETE
    else -> RECORD_COMPLETE
}

fun recordStatusLabel(status: String): String = when (status) {
    RECORD_REQUIRED -> "Falta obligatorio"
    RECORD_INCOMPLETE -> "Incompleto"
    else -> "Completo"
}

/** Etiqueta en español de los datos personales del expediente (`PROFILE_FIELDS` del API). */
fun profileFieldLabel(key: String): String = when (key) {
    "curp" -> "CURP"
    "rfc" -> "RFC"
    "nss" -> "NSS"
    "birthDate" -> "Fecha de nacimiento"
    "hireDate" -> "Fecha de ingreso"
    "genderId" -> "Género"
    "bloodTypeId" -> "Tipo de sangre"
    "personalPhone" -> "Teléfono personal"
    "streetAddress" -> "Calle"
    "postalCode" -> "Código postal"
    "city" -> "Ciudad"
    "emergencyContactName" -> "Contacto de emergencia"
    "emergencyContactPhone" -> "Teléfono de emergencia"
    else -> key
}

fun discountLabel(type: String): String = when (type) {
    "INFONAVIT" -> "INFONAVIT"
    "IMSS" -> "IMSS"
    "CHILD_SUPPORT" -> "Pensión alimenticia"
    else -> type
}

fun checkinModeLabel(mode: String?): String = when (mode) {
    "WEB" -> "Solo checada web"
    "CLOCK" -> "Solo reloj físico"
    else -> "Híbrido: web y reloj"
}

fun punchTypeLabel(type: String?): String = when (type) {
    "ENTRY" -> "Entrada"
    "LUNCH_START" -> "Salida a comer"
    "LUNCH_END" -> "Regreso de comer"
    "EXIT" -> "Salida"
    else -> "Checada de reloj"
}

fun punchMethodLabel(method: String?): String = when (method) {
    "FACE" -> "Rostro"
    "FINGERPRINT" -> "Huella"
    "CARD" -> "Tarjeta"
    else -> "Otro método"
}

fun punchSourceLabel(source: String): String = when (source) {
    "WEB" -> "Web"
    "APP" -> "App"
    else -> "Reloj"
}

fun punchWorkModeLabel(mode: String?): String = when (mode) {
    "PRESENCIAL" -> "Presencial"
    "HIBRIDO" -> "Híbrido"
    "REMOTO" -> "Remoto"
    "CAMPO" -> "En campo"
    else -> ""
}

fun adjustmentStatusLabel(status: String): String = when (status) {
    "PENDING" -> "Corrección pendiente"
    "APPROVED" -> "Corrección aprobada"
    "REJECTED" -> "Corrección rechazada"
    else -> status
}

// ── Importación masiva (mismo formato de 3 columnas que la plantilla web) ──

data class ImportLine(val row: Int, val name: String, val username: String, val password: String)

const val IMPORT_HEADER = "nombre del empleado"

/**
 * Lee el contenido pegado (CSV/TSV) con el formato de la plantilla de la web:
 * `Nombre del empleado, Nombre de usuario, Contraseña`. La fila 1 es el
 * encabezado, igual que en Excel, aunque no venga.
 */
fun parseImportText(text: String): List<ImportLine> {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return emptyList()
    val header = splitImportLine(lines.first())
    val hasHeader = header.firstOrNull()?.trim()?.lowercase() == IMPORT_HEADER
    val data = if (hasHeader) lines.drop(1) else lines
    return data.mapIndexed { index, line ->
        val cells = splitImportLine(line)
        ImportLine(
            row = index + 2,
            name = cells.getOrNull(0)?.trim().orEmpty(),
            username = cells.getOrNull(1)?.trim().orEmpty(),
            password = cells.getOrNull(2)?.trim().orEmpty(),
        )
    }
}

private fun splitImportLine(line: String): List<String> =
    if ('\t' in line) line.split('\t') else if (';' in line) line.split(';') else line.split(',')

/** Por qué no se puede crear una fila antes de tocar el API (`null` = se puede). */
fun importLineProblem(line: ImportLine): String? = when {
    line.name.isEmpty() || line.username.isEmpty() || line.password.isEmpty() -> "Faltan datos (nombre, usuario o contraseña)."
    usernameProblem(line.username) != null -> usernameProblem(line.username)
    line.password.length < FormLimits.PASSWORD_MIN -> "La contraseña debe tener al menos ${FormLimits.PASSWORD_MIN} caracteres."
    else -> null
}

/** Mensaje legible de un fallo del API al importar una fila. */
fun importErrorMessage(e: ApiException): String = e.message
