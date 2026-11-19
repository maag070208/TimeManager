package com.axzydev.checklab.clocks

import com.axzydev.checklab.core.pdf.PdfDayRow
import com.axzydev.checklab.core.pdf.PdfMetric
import com.axzydev.checklab.core.pdf.PdfPerson
import com.axzydev.checklab.core.pdf.PdfReport
import com.axzydev.checklab.core.time.dateTimeInZone
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Arma el contenido del PDF del periodo con los mismos filtros de la pantalla:
 * encabezado (cliente, periodo, vista), una persona con sus días (entradas,
 * comida, regreso, salida, horas y estado), totales y pie. Es puro: las pruebas
 * comparan lo que se va a dibujar sin pasar por el motor nativo.
 */
internal fun attendancePdfReport(
    rows: List<AttendanceRow>,
    summary: AttendanceSummary,
    period: String,
    view: String,
    client: String,
    generatedAt: String,
    truncatedNote: String? = null,
): PdfReport {
    val people = rows
        .sortedBy { normalized(it.employeeName) }
        .map { row ->
            val days = row.days
                .filter { it.status != "PENDING" && it.status != "NO_INFO" }
                .map { day ->
                    PdfDayRow(
                        label = "${weekdayLetter(day.date)} ${shortDay(day.date)}",
                        entry = pdfClock(day.entryAt, day.date, summary.range.timezone),
                        lunchStart = pdfClock(day.lunchStartAt, day.date, summary.range.timezone),
                        lunchEnd = pdfClock(day.lunchEndAt, day.date, summary.range.timezone),
                        exit = pdfClock(day.exitAt, day.date, summary.range.timezone),
                        hours = if (day.workedMinutes > 0) workedTime(day.workedMinutes) else "—",
                        state = focusBadge(day, row.onSite).text,
                    )
                }
            PdfPerson(
                name = row.employeeName,
                detail = attendancePdfDetail(row),
                days = days,
                summary = "Sin registros en el periodo · trabajado ${workedTime(row.workedMinutes)}",
            )
        }
    val incidents = summary.lateDays + summary.absences + summary.withoutExit + summary.withoutEntry
    return PdfReport(
        title = "Reporte de Asistencias",
        client = client,
        period = rangeLabel(period, summary.range.days),
        view = viewTabLabel(view),
        timezone = summary.range.timezone,
        generatedAt = generatedAt,
        metrics = listOf(
            PdfMetric("Personas", "${summary.people}"),
            PdfMetric("Con registros", "${summary.withRecords}"),
            PdfMetric("Sin registros", "${summary.withoutRecords}"),
            PdfMetric("En sitio", "${summary.onSite}"),
            PdfMetric("Horas", workedTime(summary.workedMinutes)),
            PdfMetric("Incidencias", "$incidents"),
        ),
        people = people,
        footer = "CheckLab · Asistencias · $client",
        note = truncatedNote,
    )
}

private fun pdfClock(iso: String?, dayKey: String, timezone: String): String =
    if (iso == null) "—" else clockInDay(iso, dayKey, timezone)

private fun attendancePdfDetail(row: AttendanceRow): String = buildList {
    row.employeeNumber?.let { add("#$it") }
    add(row.departmentName ?: "Sin departamento")
    row.jobTitle?.let { add(it) }
    if (!row.active) add("Baja")
    if (!row.linked) add("Sin vincular")
}.joinToString(" · ")

internal fun attendancePdfFileName(period: String, date: String): String =
    "asistencias-${periodName(period).lowercase()}-$date.pdf"

/** Fecha de generación legible en la zona del cliente (`2026-11-19 08:14`). */
internal fun pdfGeneratedAt(timezone: String, now: Instant = Clock.System.now()): String =
    dateTimeInZone(now.toString(), timezone) ?: now.toString()
