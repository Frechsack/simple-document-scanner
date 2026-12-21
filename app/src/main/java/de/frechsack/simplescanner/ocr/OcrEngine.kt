package de.frechsack.simplescanner.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max

/** Ein erkanntes Wort mit Rahmen in Pixelkoordinaten des gespeicherten Seitenbilds (Ursprung oben links). */
data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

data class OcrResult(val words: List<OcrWord>, val fullText: String)

object OcrEngine {
    /** Längere Kante, bis zu der das Bild für die Erkennung verkleinert wird (spart Speicher). */
    private const val MAX_EDGE = 3200

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognize(imageFile: File): OcrResult {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imageFile.path, bounds)
        val fullW = bounds.outWidth
        val fullH = bounds.outHeight
        require(fullW > 0 && fullH > 0) { "Image not readable: ${imageFile.name}" }

        var sample = 1
        while (max(fullW, fullH) / sample > MAX_EDGE) sample *= 2
        val bitmap: Bitmap = BitmapFactory.decodeFile(
            imageFile.path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: error("Image not readable: ${imageFile.name}")

        try {
            val scaleX = fullW.toFloat() / bitmap.width
            val scaleY = fullH.toFloat() / bitmap.height
            val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val words = buildList {
                for (block in text.textBlocks) for (line in block.lines) for (el in line.elements) {
                    val box = el.boundingBox ?: continue
                    if (el.text.isBlank()) continue
                    add(
                        OcrWord(
                            el.text,
                            (box.left * scaleX).toInt(),
                            (box.top * scaleY).toInt(),
                            (box.right * scaleX).toInt(),
                            (box.bottom * scaleY).toInt(),
                        ),
                    )
                }
            }
            return OcrResult(words, text.text)
        } finally {
            bitmap.recycle()
        }
    }

    fun toJson(words: List<OcrWord>): String = JSONArray().also { arr ->
        words.forEach { w ->
            arr.put(JSONObject().put("t", w.text).put("l", w.left).put("o", w.top).put("r", w.right).put("b", w.bottom))
        }
    }.toString()

    fun fromJson(json: String): List<OcrWord> {
        val arr = JSONArray(json)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            OcrWord(o.getString("t"), o.getInt("l"), o.getInt("o"), o.getInt("r"), o.getInt("b"))
        }
    }
}
