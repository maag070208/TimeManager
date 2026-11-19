package com.axzydev.checklab.core.pdf

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** Dibuja el layout con `PdfDocument` (A4 a 72 dpi) y devuelve los bytes del PDF. */
actual fun renderPdf(layout: PdfLayout): ByteArray {
    val document = PdfDocument()
    val text = Paint().apply {
        isAntiAlias = true
        color = Color.BLACK
    }
    val fill = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    try {
        layout.pages.forEachIndexed { index, page ->
            val info = PdfDocument.PageInfo.Builder(layout.width.toInt(), layout.height.toInt(), index + 1).create()
            val pdfPage = document.startPage(info)
            val canvas = pdfPage.canvas
            page.items.forEach { item ->
                when (item) {
                    is PdfRect -> {
                        fill.color = androidColor(item.tone)
                        canvas.drawRect(item.x, item.y, item.x + item.width, item.y + item.height, fill)
                    }
                    is PdfText -> drawText(canvas, text, item)
                }
            }
            document.finishPage(pdfPage)
        }
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        return out.toByteArray()
    } finally {
        document.close()
    }
}

private fun drawText(canvas: Canvas, paint: Paint, item: PdfText) {
    paint.textSize = item.size
    paint.typeface = if (item.bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    paint.color = androidColor(item.tone)
    // La Y del layout es el borde superior de la línea; Android dibuja desde la línea base.
    canvas.drawText(item.text, item.x, item.y + item.size * 0.8f, paint)
}

private fun androidColor(tone: PdfTone): Int = when (tone) {
    PdfTone.Ink -> Color.rgb(17, 26, 43)
    PdfTone.Muted -> Color.rgb(91, 102, 122)
    PdfTone.Line -> Color.rgb(222, 227, 236)
    PdfTone.Paper -> Color.rgb(244, 246, 250)
    PdfTone.White -> Color.WHITE
    PdfTone.Mint -> Color.rgb(14, 159, 110)
    PdfTone.MintSoft -> Color.rgb(226, 245, 236)
    PdfTone.Rose -> Color.rgb(186, 26, 26)
    PdfTone.RoseSoft -> Color.rgb(249, 230, 230)
    PdfTone.Amber -> Color.rgb(163, 90, 0)
}
