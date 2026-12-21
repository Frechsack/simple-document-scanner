package de.frechsack.simplescanner.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import de.frechsack.simplescanner.R
import de.frechsack.simplescanner.ocr.OcrEngine
import de.frechsack.simplescanner.pdf.ExportPage
import de.frechsack.simplescanner.pdf.PdfExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class DocumentRepository(private val context: Context, db: AppDatabase) {
    private val docs = db.documentDao()
    private val pages = db.pageDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Texterkennung immer nur eine Seite gleichzeitig (Speicher/Akku).
    private val ocrLock = Mutex()

    private val root get() = File(context.filesDir, "documents")
    private fun docDir(id: Long) = File(root, id.toString()).apply { mkdirs() }
    fun imageFile(documentId: Long, fileName: String) = File(File(root, documentId.toString()), fileName)

    // ---- Lesen ----------------------------------------------------------------------------

    fun observeList(query: String): Flow<List<DocumentListItem>> = docs.observeList(query.trim())
    fun observeDocument(id: Long): Flow<DocumentEntity?> = docs.observeDocument(id)
    fun observePages(id: Long): Flow<List<PageEntity>> = pages.observePages(id)

    // ---- Dokumente ------------------------------------------------------------------------

    suspend fun createDocument(): Long {
        val now = System.currentTimeMillis()
        val name = context.getString(R.string.default_document_name, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(now)))
        return docs.insertDocument(DocumentEntity(name = name, createdAt = now, updatedAt = now))
    }

    suspend fun rename(id: Long, name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) docs.rename(id, clean, System.currentTimeMillis())
    }

    suspend fun deleteDocument(id: Long) = withContext(Dispatchers.IO) {
        docs.deleteDocument(id)
        File(root, id.toString()).deleteRecursively()
    }

    // ---- Seiten ---------------------------------------------------------------------------

    /** Übernimmt die vom Scanner gelieferten Bilder und startet die Texterkennung im Hintergrund. */
    suspend fun addPages(documentId: Long, uris: List<Uri>) = withContext(Dispatchers.IO) {
        var position = pages.maxPosition(documentId) + 1
        for (uri in uris) {
            val (name, w, h) = importImage(documentId, uri)
            val id = pages.insert(PageEntity(documentId = documentId, position = position++, fileName = name, width = w, height = h))
            queueOcr(id)
        }
        docs.touch(documentId, System.currentTimeMillis())
    }

    /** Ersetzt das Bild einer Seite (z. B. nach erneutem Scan). */
    suspend fun replacePage(pageId: Long, uri: Uri) = withContext(Dispatchers.IO) {
        val page = pages.getPage(pageId) ?: return@withContext
        val old = imageFile(page.documentId, page.fileName)
        val (name, w, h) = importImage(page.documentId, uri)
        pages.replaceImage(pageId, name, w, h)
        old.delete()
        docs.touch(page.documentId, System.currentTimeMillis())
        queueOcr(pageId)
    }

    /** Dreht das Bild physisch um 90° (verlustarm, JPEG-Qualität 95) und erkennt den Text neu. */
    suspend fun rotatePage(pageId: Long, clockwise: Boolean) = withContext(Dispatchers.IO) {
        val page = pages.getPage(pageId) ?: return@withContext
        val old = imageFile(page.documentId, page.fileName)
        val src = BitmapFactory.decodeFile(old.path) ?: return@withContext
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(if (clockwise) 90f else -90f) }, true)
        val name = newFileName()
        File(docDir(page.documentId), name).outputStream().use { rotated.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val (w, h) = rotated.width to rotated.height
        if (rotated !== src) rotated.recycle()
        src.recycle()
        pages.replaceImage(pageId, name, w, h)
        old.delete()
        docs.touch(page.documentId, System.currentTimeMillis())
        queueOcr(pageId)
    }

    suspend fun deletePage(pageId: Long) = withContext(Dispatchers.IO) {
        val page = pages.getPage(pageId) ?: return@withContext
        pages.delete(pageId)
        imageFile(page.documentId, page.fileName).delete()
        pages.compact(page.documentId)
        docs.touch(page.documentId, System.currentTimeMillis())
    }

    suspend fun reorder(documentId: Long, orderedIds: List<Long>) {
        pages.reorder(orderedIds)
        docs.touch(documentId, System.currentTimeMillis())
    }

    // ---- OCR ------------------------------------------------------------------------------

    private fun queueOcr(pageId: Long) {
        scope.launch { runCatching { ocr(pageId) } }
    }

    /** Beim App-Start: Seiten, deren Erkennung unterbrochen wurde, nachholen. */
    fun resumePendingOcr() {
        scope.launch { pages.getPendingOcrIds().forEach { runCatching { ocr(it) } } }
    }

    private suspend fun ocr(pageId: Long) {
        ocrLock.withLock { ocrLocked(pageId) }
    }

    private suspend fun ocrLocked(pageId: Long) {
        val page = pages.getPage(pageId) ?: return
        if (page.ocrJson != null) return
        val result = OcrEngine.recognize(imageFile(page.documentId, page.fileName))
        // Seite könnte inzwischen gedreht/ersetzt worden sein: dann Ergebnis verwerfen.
        if (pages.getPage(pageId)?.fileName == page.fileName) {
            pages.setOcr(pageId, OcrEngine.toJson(result.words), result.fullText)
        }
    }

    // ---- Export ---------------------------------------------------------------------------

    private val prefs = context.getSharedPreferences("export", Context.MODE_PRIVATE)

    fun loadExportOptions(): ExportOptions = ExportOptions(
        quality = runCatching { PdfQuality.valueOf(prefs.getString("quality", null)!!) }.getOrDefault(PdfQuality.MEDIUM),
        grayscale = prefs.getBoolean("grayscale", false),
    )

    fun loadRecipient(): String = prefs.getString("recipient", "").orEmpty()
    fun saveRecipient(email: String) = prefs.edit().putString("recipient", email.trim()).apply()

    fun saveExportOptions(o: ExportOptions) {
        prefs.edit().putString("quality", o.quality.name).putBoolean("grayscale", o.grayscale).apply()
    }

    /** Grobe Schätzung der PDF-Größe in Bytes, nur aus Dateigrößen und Bildbreiten. */
    suspend fun estimateSize(documentIds: List<Long>, o: ExportOptions): Long = documentIds.sumOf { estimateSize(it, o) }

    suspend fun estimateSize(documentId: Long, o: ExportOptions): Long = withContext(Dispatchers.IO) {
        var total = 0.0
        for (p in pages.getPages(documentId)) {
            val len = imageFile(documentId, p.fileName).length().toDouble()
            val scale = o.quality.dpi?.let { minOf(1.0, PAGE_INCHES * it / p.width) } ?: 1.0
            var f = scale * scale * o.quality.sizeFactor
            if (o.grayscale) f *= 0.7
            total += len * f
        }
        total.toLong()
    }

    /** Erzeugt das durchsuchbare PDF im Cache und liefert die Datei. Fehlende OCR wird vorher nachgeholt. */
    suspend fun exportPdf(documentId: Long, options: ExportOptions): File = exportPdfs(listOf(documentId), options).first()

    /** Exportiert mehrere Dokumente in den Cache (alte Exporte werden gelöscht). Dokumente ohne Seiten werden übersprungen. */
    suspend fun exportPdfs(documentIds: List<Long>, options: ExportOptions): List<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val files = documentIds.mapNotNull { exportOne(it, options, dir) }
        require(files.isNotEmpty()) { context.getString(R.string.error_no_pages) }
        files
    }

    private suspend fun exportOne(documentId: Long, options: ExportOptions, dir: File): File? {
        val doc = docs.getDocument(documentId) ?: error("Document not found")
        pages.getPages(documentId).filter { it.ocrJson == null }.forEach { ocr(it.id) }
        val list = pages.getPages(documentId)
        if (list.isEmpty()) return null

        val baseName = sanitizeFileName(doc.name)
        var target = File(dir, "$baseName.pdf")
        var n = 2
        while (target.exists()) target = File(dir, "$baseName ($n).pdf").also { n++ }
        val reencode = options.quality.dpi != null || options.grayscale
        val temps = mutableListOf<File>()
        try {
            PdfExporter.export(
                pages = list.mapIndexed { i, p ->
                    val original = imageFile(documentId, p.fileName)
                    val image = if (reencode) {
                        File(dir, "tmp_$i.jpg").also { temps += it; compressImage(original, p.width, options, it) }
                    } else original
                    // Seitenmaße und OCR-Boxen beziehen sich auf das Original; das PDF skaliert das Bild auf die Seite.
                    ExportPage(image, p.width, p.height, p.ocrJson?.let(OcrEngine::fromJson).orEmpty())
                },
                target = target,
                title = doc.name,
            )
        } finally {
            temps.forEach { it.delete() }
        }
        return target
    }

    /** Verkleinert das Bild auf die Ziel-dpi, optional in Graustufen, und schreibt es als JPEG. */
    private fun compressImage(src: File, width: Int, o: ExportOptions, out: File) {
        val targetW = o.quality.dpi?.let { minOf(width, (PAGE_INCHES * it).toInt()) } ?: width
        var sample = 1
        while (width / (sample * 2) >= targetW) sample *= 2
        val decoded = BitmapFactory.decodeFile(src.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Image not readable: ${src.name}")
        var bmp = decoded
        if (bmp.width != targetW) {
            bmp = Bitmap.createScaledBitmap(bmp, targetW, (bmp.height.toLong() * targetW / bmp.width).toInt().coerceAtLeast(1), true)
            if (bmp !== decoded) decoded.recycle()
        }
        if (o.grayscale) {
            val gray = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
            Canvas(gray).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, paint) }
            bmp.recycle()
            bmp = gray
        }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, o.quality.jpegQuality, it) }
        bmp.recycle()
    }

    // ---- Helfer ---------------------------------------------------------------------------

    private companion object {
        /** Breite einer A4-Seite in Zoll; das PDF verwendet immer diese Breite. */
        const val PAGE_INCHES = 8.27
    }

    private fun newFileName() = "p_${UUID.randomUUID()}.jpg"

    private fun importImage(documentId: Long, uri: Uri): Triple<String, Int, Int> {
        val name = newFileName()
        val target = File(docDir(documentId), name)
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(target.path, bounds)
        return Triple(name, bounds.outWidth, bounds.outHeight)
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "Scan" }
}
