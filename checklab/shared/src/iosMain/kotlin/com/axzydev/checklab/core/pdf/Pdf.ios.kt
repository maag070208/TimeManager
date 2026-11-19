package com.axzydev.checklab.core.pdf

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextSetFillColorWithColor
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSAttributedString
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPage
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.drawAtPoint

/** Dibuja el layout con `UIGraphicsPDFRenderer` (contexto PDF de UIKit) y devuelve los bytes. */
@OptIn(ExperimentalForeignApi::class)
actual fun renderPdf(layout: PdfLayout): ByteArray {
    val data = NSMutableData()
    UIGraphicsBeginPDFContextToData(
        data,
        CGRectMake(0.0, 0.0, layout.width.toDouble(), layout.height.toDouble()),
        null,
    )
    layout.pages.forEach { page ->
        UIGraphicsBeginPDFPage()
        val context = UIGraphicsGetCurrentContext()
        page.items.forEach { item ->
            when (item) {
                is PdfRect -> {
                    if (context != null) {
                        CGContextSetFillColorWithColor(context, uiColor(item.tone).CGColor)
                        CGContextFillRect(
                            context,
                            CGRectMake(item.x.toDouble(), item.y.toDouble(), item.width.toDouble(), item.height.toDouble()),
                        )
                    }
                }
                is PdfText -> {
                    val font = if (item.bold) {
                        UIFont.boldSystemFontOfSize(item.size.toDouble())
                    } else {
                        UIFont.systemFontOfSize(item.size.toDouble())
                    }
                    val attributes: Map<Any?, *> = mapOf<Any?, Any?>(
                        NSFontAttributeName to font,
                        NSForegroundColorAttributeName to uiColor(item.tone),
                    )
                    val text = NSAttributedString.create(string = item.text, attributes = attributes)
                    text.drawAtPoint(CGPointMake(item.x.toDouble(), item.y.toDouble()))
                }
            }
        }
    }
    UIGraphicsEndPDFContext()
    return data.toByteArray()
}

private fun uiColor(tone: PdfTone): UIColor = when (tone) {
    PdfTone.Ink -> UIColor.colorWithRed(0.067, 0.102, 0.169, 1.0)
    PdfTone.Muted -> UIColor.colorWithRed(0.357, 0.4, 0.478, 1.0)
    PdfTone.Line -> UIColor.colorWithRed(0.871, 0.89, 0.925, 1.0)
    PdfTone.Paper -> UIColor.colorWithRed(0.957, 0.965, 0.98, 1.0)
    PdfTone.White -> UIColor.whiteColor
    PdfTone.Mint -> UIColor.colorWithRed(0.055, 0.624, 0.431, 1.0)
    PdfTone.MintSoft -> UIColor.colorWithRed(0.886, 0.961, 0.925, 1.0)
    PdfTone.Rose -> UIColor.colorWithRed(0.729, 0.102, 0.102, 1.0)
    PdfTone.RoseSoft -> UIColor.colorWithRed(0.976, 0.902, 0.902, 1.0)
    PdfTone.Amber -> UIColor.colorWithRed(0.639, 0.353, 0.0, 1.0)
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val pointer = bytes?.reinterpret<ByteVar>() ?: return ByteArray(0)
    return pointer.readBytes(length.toInt())
}
