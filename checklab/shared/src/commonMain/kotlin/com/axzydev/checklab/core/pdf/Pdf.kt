package com.axzydev.checklab.core.pdf

/**
 * PDF del reporte de Asistencias: la app arma un modelo de páginas/renglones en
 * `commonMain` (puro y testeable) y cada plataforma lo dibuja con su motor
 * nativo (`android.graphics.pdf.PdfDocument` / `UIGraphicsPDFRenderer`).
 */

enum class PdfTone { Ink, Muted, Line, Paper, White, Mint, MintSoft, Rose, RoseSoft, Amber }

enum class PdfAlign { Left, Center, Right }

sealed interface PdfItem

/** Texto con la Y como borde superior de la línea (cada motor ajusta su línea base). */
data class PdfText(
    val text: String,
    val x: Float,
    val y: Float,
    val size: Float,
    val bold: Boolean = false,
    val tone: PdfTone = PdfTone.Ink,
    val align: PdfAlign = PdfAlign.Left,
) : PdfItem

data class PdfRect(val x: Float, val y: Float, val width: Float, val height: Float, val tone: PdfTone) : PdfItem

data class PdfPage(val items: List<PdfItem>)

data class PdfLayout(val width: Float, val height: Float, val pages: List<PdfPage>)

data class PdfMetric(val label: String, val value: String)

/** Un día del periodo dentro de un renglón de persona. */
data class PdfDayRow(
    val label: String,
    val entry: String,
    val lunchStart: String,
    val lunchEnd: String,
    val exit: String,
    val hours: String,
    val state: String,
)

/** Una persona del reporte con los días que se van a imprimir. */
data class PdfPerson(val name: String, val detail: String, val days: List<PdfDayRow>, val summary: String)

data class PdfReport(
    val title: String,
    val client: String,
    val period: String,
    val view: String,
    val timezone: String,
    val generatedAt: String,
    val metrics: List<PdfMetric>,
    val people: List<PdfPerson>,
    val footer: String,
    val note: String? = null,
)

/** Dibuja el layout con el motor de la plataforma y devuelve los bytes del PDF. */
expect fun renderPdf(layout: PdfLayout): ByteArray

object PdfGeometry {
    const val WIDTH = 595f
    const val HEIGHT = 842f
    const val MARGIN = 28f
    const val CONTENT = WIDTH - 2 * MARGIN
    const val FOOTER_Y = HEIGHT - 30f
}

private const val DATE_X = 28f
private const val ENTRY_X = 148f
private const val LUNCH_START_X = 210f
private const val LUNCH_END_X = 276f
private const val EXIT_X = 338f
private const val HOURS_X = 400f
private const val STATE_X = 448f
private const val RIGHT_EDGE = 567f

private const val DAY_ROW_HEIGHT = 13f
private const val PERSON_ROW_HEIGHT = 17f

/** Ancho aproximado del texto (sin medir la fuente real, suficiente para alinear). */
internal fun pdfTextWidth(text: String, size: Float, bold: Boolean): Float =
    text.length * size * (if (bold) 0.56f else 0.5f)

/** Recorta con puntos suspensivos lo que no cabe en [maxWidth] a ese tamaño. */
internal fun truncatePdfText(text: String, maxWidth: Float, size: Float, bold: Boolean = false): String {
    if (pdfTextWidth(text, size, bold) <= maxWidth) return text
    var cut = text.length
    while (cut > 1 && pdfTextWidth(text.take(cut) + "…", size, bold) > maxWidth) cut -= 1
    return text.take(cut).trimEnd() + "…"
}

private fun rightAligned(text: String, size: Float, bold: Boolean): Float =
    RIGHT_EDGE - pdfTextWidth(text, size, bold)

/** Arma el layout completo: encabezado, tabla por persona/día, totales y pie con paginación. */
fun pdfLayout(report: PdfReport): PdfLayout {
    val pages = mutableListOf<List<PdfItem>>()
    var items = mutableListOf<PdfItem>()
    var y = 0f
    var pageNumber = 0

    fun text(
        value: String,
        x: Float,
        top: Float,
        size: Float,
        bold: Boolean = false,
        tone: PdfTone = PdfTone.Ink,
        align: PdfAlign = PdfAlign.Left,
        maxWidth: Float = PdfGeometry.CONTENT,
    ) {
        val fitted = if (align == PdfAlign.Left) truncatePdfText(value, maxWidth, size, bold) else value
        val left = when (align) {
            PdfAlign.Left -> x
            PdfAlign.Right -> x - pdfTextWidth(fitted, size, bold)
            PdfAlign.Center -> x - pdfTextWidth(fitted, size, bold) / 2f
        }
        items += PdfText(fitted, left, top, size, bold, tone)
    }

    fun rect(x: Float, top: Float, width: Float, height: Float, tone: PdfTone) {
        items += PdfRect(x, top, width, height, tone)
    }

    fun pageHeader(first: Boolean) {
        if (first) {
            rect(0f, 0f, PdfGeometry.WIDTH, 70f, PdfTone.Ink)
            text(report.title, PdfGeometry.MARGIN, 20f, 15f, bold = true, tone = PdfTone.White, maxWidth = 360f)
            text("Cliente: ${report.client}", PdfGeometry.MARGIN, 43f, 8.5f, tone = PdfTone.White, maxWidth = 360f)
            text("Periodo: ${report.period}", PdfGeometry.MARGIN, 55f, 8f, tone = PdfTone.White)
            text("Vista: ${report.view}", 556f, 43f, 8f, tone = PdfTone.White, align = PdfAlign.Right)
            rect(0f, 70f, PdfGeometry.WIDTH, 20f, PdfTone.MintSoft)
            text("Zona horaria: ${report.timezone}", PdfGeometry.MARGIN, 75f, 7f, tone = PdfTone.Muted)
            text("Generado: ${report.generatedAt}", 556f, 75f, 7f, tone = PdfTone.Muted, align = PdfAlign.Right)

            val metricsTop = 98f
            if (report.metrics.isNotEmpty()) {
                val boxWidth = PdfGeometry.CONTENT / report.metrics.size
                report.metrics.forEachIndexed { index, metric ->
                    val x = PdfGeometry.MARGIN + index * boxWidth
                    rect(x, metricsTop, boxWidth - 4f, 30f, PdfTone.Paper)
                    text(metric.label.uppercase(), x + 6f, metricsTop + 5f, 6f, bold = true, tone = PdfTone.Muted, maxWidth = boxWidth - 14f)
                    text(metric.value, x + 6f, metricsTop + 13f, 11f, bold = true, maxWidth = boxWidth - 14f)
                }
            }
            y = 136f
        } else {
            rect(0f, 0f, PdfGeometry.WIDTH, 34f, PdfTone.Ink)
            text(report.title, PdfGeometry.MARGIN, 12f, 10f, bold = true, tone = PdfTone.White, maxWidth = 340f)
            text("Periodo: ${report.period}", 556f, 14f, 7.5f, tone = PdfTone.White, align = PdfAlign.Right)
            y = 44f
        }
        rect(0f, y, PdfGeometry.CONTENT, 15f, PdfTone.Line)
        val headerTop = y + 4f
        text("Persona / día", DATE_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted, maxWidth = 118f)
        text("Entrada", ENTRY_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted)
        text("Sal. comer", LUNCH_START_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted)
        text("Regreso", LUNCH_END_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted)
        text("Salida", EXIT_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted)
        text("Horas", HOURS_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted)
        text("Estado", STATE_X, headerTop, 6.5f, bold = true, tone = PdfTone.Muted)
        y += 17f
    }

    fun newPage() {
        pages += items
        items = mutableListOf()
        pageNumber += 1
        pageHeader(first = false)
    }

    fun ensureSpace(height: Float) {
        if (y + height > PdfGeometry.FOOTER_Y - 10f) newPage()
    }

    pageHeader(first = true)
    report.people.forEach { person ->
        ensureSpace(PERSON_ROW_HEIGHT + DAY_ROW_HEIGHT)
        rect(0f, y, PdfGeometry.CONTENT, PERSON_ROW_HEIGHT, PdfTone.Paper)
        text(person.name, PdfGeometry.MARGIN, y + 3f, 8.5f, bold = true, maxWidth = 300f)
        if (person.detail.isNotBlank()) {
            text(person.detail, 556f, y + 4f, 7f, tone = PdfTone.Muted, align = PdfAlign.Right)
        }
        y += PERSON_ROW_HEIGHT
        if (person.days.isEmpty()) {
            ensureSpace(DAY_ROW_HEIGHT)
            text(person.summary, PdfGeometry.MARGIN, y + 2f, 7.5f, tone = PdfTone.Muted, maxWidth = 480f)
            y += DAY_ROW_HEIGHT
        } else {
            person.days.forEach { day ->
                ensureSpace(DAY_ROW_HEIGHT)
                text(day.label, DATE_X, y + 2f, 7.5f, maxWidth = 118f)
                text(day.entry, ENTRY_X, y + 2f, 7.5f)
                text(day.lunchStart, LUNCH_START_X, y + 2f, 7.5f)
                text(day.lunchEnd, LUNCH_END_X, y + 2f, 7.5f)
                text(day.exit, EXIT_X, y + 2f, 7.5f)
                text(day.hours, HOURS_X, y + 2f, 7.5f, bold = true)
                text(day.state, STATE_X, y + 2f, 7.5f, tone = PdfTone.Muted, maxWidth = 118f)
                y += DAY_ROW_HEIGHT
            }
        }
        y += 4f
    }
    report.note?.let { note ->
        ensureSpace(18f)
        text(note, PdfGeometry.MARGIN, y + 2f, 7f, tone = PdfTone.Muted, maxWidth = PdfGeometry.CONTENT)
        y += 14f
    }
    pages += items

    val totalPages = pages.size
    val finished = pages.mapIndexed { index, pageItems ->
        val footer = buildList {
            addAll(pageItems)
            add(PdfRect(0f, PdfGeometry.FOOTER_Y, PdfGeometry.WIDTH, 0.8f, PdfTone.Line))
            add(PdfText(report.footer, PdfGeometry.MARGIN, PdfGeometry.FOOTER_Y + 8f, 7f, false, PdfTone.Muted))
            val pageLabel = "Página ${index + 1} de $totalPages"
            add(
                PdfText(
                    pageLabel,
                    rightAligned(pageLabel, 7f, false),
                    PdfGeometry.FOOTER_Y + 8f,
                    7f,
                    false,
                    PdfTone.Muted,
                ),
            )
        }
        PdfPage(footer)
    }
    return PdfLayout(PdfGeometry.WIDTH, PdfGeometry.HEIGHT, finished)
}
