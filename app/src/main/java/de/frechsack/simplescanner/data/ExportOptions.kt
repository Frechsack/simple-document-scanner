package de.frechsack.simplescanner.data

/** Qualitätsstufen für den PDF-Export. [dpi] bezieht sich auf die A4-Seitenbreite (8,27 Zoll). */
enum class PdfQuality(val dpi: Int?, val jpegQuality: Int, val sizeFactor: Float) {
    ORIGINAL(null, 90, 1.0f),
    HIGH(200, 85, 0.70f),
    MEDIUM(150, 75, 0.50f),
    SMALL(100, 60, 0.38f),
}

data class ExportOptions(val quality: PdfQuality = PdfQuality.MEDIUM, val grayscale: Boolean = false)
