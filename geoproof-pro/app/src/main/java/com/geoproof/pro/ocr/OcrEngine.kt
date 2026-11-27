package com.geoproof.pro.ocr

import android.graphics.Bitmap
import com.geoproof.pro.imaging.BitmapIO
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/**
 * On-device OCR with Google ML Kit's *bundled* text recognition models (Latin
 * and Devanagari), which ship inside the APK and work offline. Images never
 * leave the device. Results are real recogniser output — never simulated.
 */
class OcrEngine {
    private var latin: TextRecognizer? = null
    private var devanagari: TextRecognizer? = null

    private fun client(script: OcrScript): TextRecognizer = when (script) {
        OcrScript.LATIN -> latin ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { latin = it }
        OcrScript.DEVANAGARI -> devanagari ?: TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()).also { devanagari = it }
    }

    /** Recognise text; word boxes are returned in the coordinate space of [bitmap]. */
    suspend fun recognize(bitmap: Bitmap, script: OcrScript): OcrResult {
        val maxSide = 2600
        val scaled = BitmapIO.scaledCopy(bitmap, maxSide)
        val f = bitmap.width.toFloat() / scaled.width
        try {
            val text = process(client(script), InputImage.fromBitmap(scaled, 0))
            return toResult(text, f, bitmap.width, bitmap.height, script)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private suspend fun process(client: TextRecognizer, image: InputImage): Text = suspendCancellableCoroutine { cont ->
        client.process(image)
            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
    }

    private fun toResult(text: Text, f: Float, w: Int, h: Int, script: OcrScript): OcrResult {
        val lines = text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val lb = line.boundingBox ?: return@mapNotNull null
                val words = line.elements.mapNotNull { el ->
                    val b = el.boundingBox ?: return@mapNotNull null
                    OcrWord(el.text, OcrBox(b.left * f, b.top * f, b.right * f, b.bottom * f))
                }
                OcrLine(line.text, OcrBox(lb.left * f, lb.top * f, lb.right * f, lb.bottom * f), words)
            }
        }
        return OcrResult(text.text, lines, w, h, script)
    }

    /** Total recognised characters — used to pick the right way up when auto-rotating. */
    suspend fun textScore(bitmap: Bitmap, script: OcrScript): Int {
        val small = BitmapIO.scaledCopy(bitmap, 1400)
        return try {
            val t = process(client(script), InputImage.fromBitmap(small, 0))
            t.textBlocks.sumOf { b -> b.lines.sumOf { l -> l.elements.sumOf { e -> max(0, e.text.count { it.isLetterOrDigit() }) } } }
        } catch (e: Exception) { 0 } finally { if (small !== bitmap) small.recycle() }
    }

    fun close() {
        latin?.close(); devanagari?.close(); latin = null; devanagari = null
    }
}
