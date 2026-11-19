package com.axzydev.checklab.clocks

import com.axzydev.checklab.core.time.timeInZone
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

/** Tamaño de página de la tabla en la app (la web ofrece 25/50/100). */
internal const val ATTENDANCE_PAGE_SIZE = 50

/** El API de export no pagina; el tope del controlador es 100. */
internal const val EXPORT_LIMIT = 100

internal val ATTENDANCE_PERIODS = listOf("DAY", "WEEK", "FORTNIGHT", "MONTH")

internal val ATTENDANCE_VIEWS = listOf("ALL", "ON_TIME", "LATE", "ABSENT", "INCIDENTS", "ON_SITE", "WITHOUT_RECORDS")

/** Etiqueta del periodo en la pestaña (como `periodTabs` de la web). */
internal fun periodTabLabel(period: String): String = when (period) {
    "DAY" -> "Hoy"
    "FORTNIGHT" -> "Quincenal"
    "MONTH" -> "Mensual"
    else -> "Semanal"
}

/** Nombre del periodo para títulos y el nombre del CSV. */
internal fun periodName(period: String): String = when (period) {
    "DAY" -> "Diaria"
    "FORTNIGHT" -> "Quincenal"
    "MONTH" -> "Mensual"
    else -> "Semanal"
}

internal fun viewTabLabel(view: String): String = when (view) {
    "ON_TIME" -> "A tiempo"
    "LATE" -> "Retardo"
    "ABSENT" -> "Faltas"
    "INCIDENTS" -> "Con incidencia"
    "ON_SITE" -> "En sitio"
    "WITHOUT_RECORDS" -> "Sin registros"
    else -> "Todos"
}

internal fun statusLabel(status: String): String = when (status) {
    "ATTENDED" -> "Asistió"
    "LATE" -> "Retardo"
    "ABSENCE" -> "Falta"
    "REST" -> "Descanso"
    "PENDING" -> "Pendiente"
    "NO_INFO" -> "Sin horario"
    else -> status
}

internal fun incidentLabel(incident: String?): String? = when (incident) {
    null, "", "NONE" -> null
    "ENTRY_WITHOUT_EXIT" -> "Entrada sin salida"
    "EXIT_WITHOUT_ENTRY" -> "Salida sin entrada"
    "OPEN_ENTRY" -> "En sitio"
    "REMOTE_CONFLICT" -> "Checada web y reloj el mismo día (se usa el reloj)"
    else -> incident
}

/** Día de referencia del periodo anterior ([step] = -1) o siguiente ([step] = 1), como `shiftPeriod` de la web. */
internal fun shiftAttendanceDate(date: String, period: String, step: Int): String {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val shifted = when (period) {
        "DAY" -> day.plus(DatePeriod(days = step))
        "WEEK" -> day.plus(DatePeriod(days = 7 * step))
        "MONTH" -> LocalDate(day.year, day.month, 1).plus(DatePeriod(months = step))
        else -> {
            val first = LocalDate(day.year, day.month, 1)
            if (day.day <= 15) {
                if (step > 0) LocalDate(day.year, day.month, 16) else first.minus(DatePeriod(months = 1)).withDay(16)
            } else {
                if (step > 0) first.plus(DatePeriod(months = 1)) else first
            }
        }
    }
    return shifted.toString()
}

private fun LocalDate.withDay(dayOfMonth: Int) = LocalDate(year, month, dayOfMonth)

/** Mensaje del problema con la fecha de referencia, o `null` si es válida. */
internal fun validateAttendanceDate(value: String): String? = when {
    value.isBlank() -> "Elige la fecha de referencia del periodo."
    runCatching { LocalDate.parse(value) }.isFailure -> "La fecha debe tener el formato AAAA-MM-DD."
    else -> null
}

/** Filtros de la tabla: `period`, `date`, `includeInactive` y, si se usan, vista, departamento y búsqueda. */
internal fun attendanceFilters(
    period: String,
    date: String,
    view: String?,
    departmentId: String,
    query: String,
    includeInactive: Boolean,
): Map<String, JsonPrimitive> = buildMap {
    put("period", JsonPrimitive(period))
    put("date", JsonPrimitive(date))
    put("includeInactive", JsonPrimitive(includeInactive))
    if (view != null) put("view", JsonPrimitive(view))
    if (departmentId.isNotBlank()) put("departmentId", JsonPrimitive(departmentId))
    if (query.isNotBlank()) put("q", JsonPrimitive(query.trim()))
}

/** Filtros del CSV: los de la barra, sin la vista (el export trae todas las sesiones). */
internal fun attendanceBarFilters(
    period: String,
    date: String,
    departmentId: String,
    query: String,
    includeInactive: Boolean,
): Map<String, JsonPrimitive> = attendanceFilters(period, date, null, departmentId, query, includeInactive)

/** Filtros del detalle de un día: una persona y su día. */
internal fun attendanceDayFilters(date: String, employeeId: String): Map<String, JsonPrimitive> = mapOf(
    "period" to JsonPrimitive("DAY"),
    "date" to JsonPrimitive(date),
    "employeeId" to JsonPrimitive(employeeId),
)

private val WEEKDAYS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
private val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

private fun parseDay(dayKey: String): LocalDate? = runCatching { LocalDate.parse(dayKey) }.getOrNull()

/** Día local `YYYY-MM-DD` de un instante en la zona del reporte. */
internal fun dayInZone(iso: String, timezone: String): String? = runCatching {
    Instant.parse(iso).toLocalDateTime(TimeZone.of(timezone)).date.toString()
}.getOrNull()

/** Hora de una checada en la zona del reporte, con `+1` si cae al día siguiente del renglón. */
internal fun clockInDay(iso: String?, dayKey: String, timezone: String): String {
    if (iso == null) return "—"
    val time = timeInZone(iso, timezone) ?: return "—"
    val day = dayInZone(iso, timezone)
    return if (day != null && day > dayKey) "$time +1" else time
}

/** Inicial del día de la semana en español (`lun` → `L`). */
internal fun weekdayLetter(dayKey: String): String = parseDay(dayKey)?.let { WEEKDAYS[it.dayOfWeek.ordinal] } ?: ""

/** Día del mes con dos dígitos (`2026-11-04` → `04`). */
internal fun dayNumber(dayKey: String): String = dayKey.takeLast(2)

/** Fecha corta: `02 nov`. */
internal fun shortDay(dayKey: String): String {
    val day = parseDay(dayKey) ?: return dayKey
    return "${day.day.toString().padStart(2, '0')} ${MONTHS[day.month.ordinal]}"
}

/** Fecha con día de la semana: `lun 02 nov 2026`. */
internal fun longDate(dayKey: String): String {
    val day = parseDay(dayKey) ?: return dayKey
    return "${weekdayLetter(dayKey)} ${shortDay(dayKey)} ${day.year}"
}

/** Rango del periodo tal como lo resolvió el servidor: `Del 02 nov al 08 nov de 2026`. */
internal fun rangeLabel(period: String, days: List<String>): String {
    if (days.isEmpty()) return "—"
    if (period == "DAY" || days.size == 1) return longDate(days.first())
    val year = parseDay(days.last())?.year
    val range = "Del ${shortDay(days.first())} al ${shortDay(days.last())}"
    return if (year == null) range else "$range de $year"
}

/** Día foco: hoy dentro del periodo, o el único día de la vista diaria (como la web). */
internal fun focusIndex(period: String, days: List<String>, today: String): Int =
    if (period == "DAY") (if (days.isEmpty()) -1 else 0) else days.indexOf(today)

internal fun focusIsToday(period: String, days: List<String>, today: String): Boolean {
    val index = focusIndex(period, days, today)
    return index >= 0 && days[index] == today
}

/** Minutos como `H:MM` (para mostrar). */
internal fun workedTime(minutes: Int): String {
    val total = minutes.coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

/** Minutos como `HH:MM` (columnas y CSV, igual que `formatMinutesAsHhMm` de la web). */
internal fun hhmm(minutes: Int): String {
    val total = minutes.coerceAtLeast(0)
    return "${(total / 60).toString().padStart(2, '0')}:${(total % 60).toString().padStart(2, '0')}"
}

internal fun plural(count: Int, one: String, many: String): String = if (count == 1) "1 $one" else "$count $many"

internal enum class AttendanceTone { Good, Warn, Bad, Neutral }

internal data class AttendanceBadge(val text: String, val tone: AttendanceTone)

/** Estado del día foco, la primera condición que aplique (las mismas reglas de la web). */
internal fun focusBadge(day: AttendanceDay, onSite: Boolean): AttendanceBadge = when {
    day.incident == "ENTRY_WITHOUT_EXIT" -> AttendanceBadge("Sin salida", AttendanceTone.Warn)
    day.incident == "EXIT_WITHOUT_ENTRY" -> AttendanceBadge("Sin entrada", AttendanceTone.Bad)
    day.status == "LATE" -> AttendanceBadge("Retardo ${workedTime(day.lateMinutes)}", AttendanceTone.Warn)
    onSite || day.onSite -> AttendanceBadge("En sitio", AttendanceTone.Good)
    day.status == "ATTENDED" -> AttendanceBadge("Turno cerrado", AttendanceTone.Neutral)
    day.status == "ABSENCE" -> AttendanceBadge("Falta", AttendanceTone.Bad)
    day.status == "REST" -> AttendanceBadge("Descanso", AttendanceTone.Neutral)
    day.status == "PENDING" -> AttendanceBadge("Pendiente", AttendanceTone.Neutral)
    else -> AttendanceBadge("Sin registro", AttendanceTone.Neutral)
}

/** Sin día foco (periodos pasados): un distintivo por cada contador con incidencias. */
internal fun counterBadges(row: AttendanceRow): List<AttendanceBadge> = buildList {
    if (row.absences > 0) add(AttendanceBadge(plural(row.absences, "falta", "faltas"), AttendanceTone.Bad))
    if (row.lateDays > 0) add(AttendanceBadge(plural(row.lateDays, "retardo", "retardos"), AttendanceTone.Warn))
    if (row.withoutExit > 0) add(AttendanceBadge(plural(row.withoutExit, "sin salida", "sin salida"), AttendanceTone.Warn))
    if (row.withoutEntry > 0) add(AttendanceBadge(plural(row.withoutEntry, "sin entrada", "sin entrada"), AttendanceTone.Bad))
    if (isEmpty()) {
        add(if (row.hasRecords) AttendanceBadge("Sin incidencias", AttendanceTone.Good) else AttendanceBadge("Sin registros", AttendanceTone.Neutral))
    }
}

private fun csvCell(value: String?): String = "\"" + (value ?: "").replace("\"", "\"\"") + "\""

private fun csvStamp(iso: String?, timezone: String, allDay: Boolean): String {
    if (iso == null) return ""
    val time = timeInZone(iso, timezone) ?: return ""
    if (allDay) return time
    val day = dayInZone(iso, timezone)?.let(::parseDay) ?: return time
    val date = "${day.day.toString().padStart(2, '0')}/${(day.month.ordinal + 1).toString().padStart(2, '0')}/${day.year}"
    return "$date $time"
}

/** CSV real con las mismas columnas que la web, con BOM para que Excel respete los acentos. */
internal fun attendanceCsv(rows: List<AttendanceSessionRow>, timezone: String, allDay: Boolean): String {
    val header = listOf("Fecha", "Empleado", "Departamento", "Puesto", "Entrada", "Salida", "Horas", "Incidencia")
    val lines = rows.map { row ->
        listOf(
            row.date,
            row.employeeName,
            row.departmentName ?: "Sin departamento",
            row.jobTitle.orEmpty(),
            csvStamp(row.entryAt, timezone, allDay),
            csvStamp(row.exitAt, timezone, allDay),
            if (row.entryAt != null && row.exitAt != null) hhmm(row.workedMinutes) else "",
            incidentLabel(row.incident).orEmpty(),
        )
    }
    return "\uFEFF" + (listOf(header) + lines).joinToString("\r\n") { line -> line.joinToString(",") { csvCell(it) } }
}

internal fun csvFileName(period: String, date: String): String = "asistencias-${periodName(period).lowercase()}-$date.csv"

/** Resumen del periodo en texto, para compartir junto con el CSV (el PDF nativo queda pendiente). */
internal fun attendanceSummaryText(
    summary: AttendanceSummary,
    period: String,
    departmentName: String?,
    query: String,
): String = buildString {
    appendLine("Asistencias · ${periodName(period)}")
    appendLine(rangeLabel(period, summary.range.days))
    appendLine("Zona horaria: ${summary.range.timezone}")
    appendLine("Personas: ${summary.people} (${summary.withRecords} con registros, ${summary.withoutRecords} sin registros)")
    appendLine("En sitio ahora: ${summary.onSite}")
    appendLine("Horas totales: ${workedTime(summary.workedMinutes)}")
    val incidents = buildList {
        if (summary.lateDays > 0) add(plural(summary.lateDays, "retardo", "retardos"))
        if (summary.absences > 0) add(plural(summary.absences, "falta", "faltas"))
        if (summary.withoutExit > 0) add(plural(summary.withoutExit, "sin salida", "sin salida"))
        if (summary.withoutEntry > 0) add(plural(summary.withoutEntry, "sin entrada", "sin entrada"))
    }
    appendLine(if (incidents.isEmpty()) "Incidencias: ninguna" else "Incidencias: ${incidents.joinToString(", ")}")
    val filters = buildList {
        if (departmentName != null) add("Departamento: $departmentName")
        if (query.isNotBlank()) add("Búsqueda: ${query.trim()}")
    }
    if (filters.isNotEmpty()) appendLine(filters.joinToString(" · "))
}.trimEnd()
