package de.frechsack.simplescanner.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import de.frechsack.simplescanner.ocr.OcrWord
import java.io.File

/** Eine Seite für den Export: Bilddatei, Pixelmaße und OCR-Wörter. */
class ExportPage(val imageFile: File, val width: Int, val height: Int, val words: List<OcrWord>)

object PdfExporter {
    /** Seitenbreite in PDF-Punkten (A4); die Höhe richtet sich nach dem Seitenverhältnis des Scans. */
    private const val PAGE_WIDTH = 595.28f

    fun export(pages: List<ExportPage>, target: File, title: String) {
        PDDocument().use { doc ->
            doc.documentInformation.title = title
            doc.documentInformation.creator = "Simple Document Scanner"
            val font = PDType1Font.HELVETICA

            for (p in pages) {
                val scale = PAGE_WIDTH / p.width
                val pageH = p.height * scale
                val page = PDPage(PDRectangle(PAGE_WIDTH, pageH))
                doc.addPage(page)

                // JPEG wird unverändert eingebettet (keine erneute Kompression).
                val image = PDImageXObject.createFromFile(p.imageFile.path, doc)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(image, 0f, 0f, PAGE_WIDTH, pageH)
                    drawInvisibleText(cs, font, p.words, scale, pageH)
                }
            }
            doc.save(target)
        }
    }

    /**
     * Unsichtbare Textebene (Rendermodus 3): jedes Wort wird so skaliert,
     * dass es exakt die Box des erkannten Worts ausfüllt.
     */
    private fun drawInvisibleText(cs: PDPageContentStream, font: PDFont, words: List<OcrWord>, scale: Float, pageH: Float) {
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (w in words) {
            val text = sanitize(font, w.text)
            if (text.isEmpty()) continue
            val boxW = (w.right - w.left) * scale
            val boxH = (w.bottom - w.top) * scale
            if (boxW <= 0f || boxH <= 0f) continue

            val fontSize = boxH * 0.85f
            val natural = font.getStringWidth(text) / 1000f * fontSize
            if (natural <= 0f) continue
            val sx = boxW / natural

            val x = w.left * scale
            // Grundlinie etwas oberhalb der Unterkante der Box (Unterlängen).
            val y = pageH - w.bottom * scale + boxH * 0.18f

            cs.setFont(font, fontSize)
            cs.setTextMatrix(Matrix(sx, 0f, 0f, 1f, x, y))
            cs.showText(text)
        }
        cs.endText()
    }

    /** Standard-Helvetica kann nur WinAnsi; nicht darstellbare Zeichen werden ersetzt. */
    private fun sanitize(font: PDFont, text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            val c = when (ch) {
                '\u2018', '\u2019' -> '\''
                '\u201C', '\u201D', '\u201E' -> '"'
                '\u2013', '\u2014' -> '-'
                '\u00A0' -> ' '
                else -> ch
            }
            try {
                font.encode(c.toString())
                sb.append(c)
            } catch (_: Exception) {
                sb.append('?')
            }
        }
        return sb.toString().trim()
    }
}
