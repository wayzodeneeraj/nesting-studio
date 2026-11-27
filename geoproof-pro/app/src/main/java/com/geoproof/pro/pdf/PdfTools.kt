package com.geoproof.pro.pdf

import android.content.Context
import android.graphics.Bitmap
import com.geoproof.pro.imaging.BitmapIO
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** PDF utilities: merge, split, extract pages, protect, compress, inspect. */
class PdfTools(context: Context) {
    init { PDFBoxResourceLoader.init(context.applicationContext) }

    private fun mem() = MemoryUsageSetting.setupMixed(48L * 1024 * 1024)

    fun pageCount(file: File, password: String? = null): Int =
        PDDocument.load(file, password ?: "", mem()).use { it.numberOfPages }

    fun isEncrypted(file: File): Boolean = try {
        PDDocument.load(file, "", mem()).use { it.isEncrypted }
    } catch (e: InvalidPasswordException) { true }

    fun merge(inputs: List<File>, dest: File) {
        require(inputs.size >= 2) { "Select at least two PDFs to merge" }
        val m = PDFMergerUtility()
        inputs.forEach { m.addSource(it) }
        dest.outputStream().buffered().use { out ->
            m.destinationStream = out
            m.mergeDocuments(mem())
        }
    }

    /** Extract 1-based [pages] into a new PDF. */
    fun extract(input: File, pages: List<Int>, dest: File, password: String? = null) {
        PDDocument.load(input, password ?: "", mem()).use { src ->
            src.isAllSecurityToBeRemoved = true
            PDDocument(mem()).use { out ->
                pages.filter { it in 1..src.numberOfPages }.forEach { out.importPage(src.getPage(it - 1)) }
                require(out.numberOfPages > 0) { "No valid pages selected" }
                out.save(dest)
            }
        }
    }

    /** Split into chunks of [pagesPerFile]; returns created files. */
    fun split(input: File, pagesPerFile: Int, destDir: File, baseName: String, password: String? = null): List<File> {
        destDir.mkdirs()
        val created = mutableListOf<File>()
        PDDocument.load(input, password ?: "", mem()).use { src ->
            src.isAllSecurityToBeRemoved = true
            val n = src.numberOfPages
            var start = 1; var part = 1
            while (start <= n) {
                val end = minOf(n, start + pagesPerFile - 1)
                val f = File(destDir, "${baseName}_part$part.pdf")
                PDDocument(mem()).use { out ->
                    for (p in start..end) out.importPage(src.getPage(p - 1))
                    out.save(f)
                }
                created += f
                start = end + 1; part++
            }
        }
        return created
    }

    fun protect(input: File, password: String, dest: File) {
        require(password.isNotEmpty()) { "Password must not be empty" }
        PDDocument.load(input, mem()).use { doc ->
            val policy = StandardProtectionPolicy(password, password, AccessPermission())
            policy.encryptionKeyLength = 256
            doc.protect(policy)
            doc.save(dest)
        }
    }

    fun removePassword(input: File, password: String, dest: File) {
        PDDocument.load(input, password, mem()).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(dest)
        }
    }

    /** Re-encode embedded images at a lower quality / resolution. */
    fun compress(input: File, quality: PdfQuality, dest: File, password: String? = null, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        PDDocument.load(input, password ?: "", mem()).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            val total = doc.numberOfPages
            doc.pages.forEachIndexed { i, page ->
                val res = page.resources ?: return@forEachIndexed
                for (name in res.xObjectNames.toList()) {
                    val xo = res.getXObject(name)
                    if (xo is PDImageXObject) {
                        val bmp: Bitmap = runCatching { xo.image }.getOrNull() ?: continue
                        val scaled = BitmapIO.scaledCopy(bmp, quality.maxSidePx)
                        val opaque = if (scaled.hasAlpha()) flatten(scaled) else scaled
                        val replacement = JPEGFactory.createFromImage(doc, opaque, quality.jpegQuality / 100f)
                        res.put(name, replacement)
                        if (opaque !== scaled) opaque.recycle()
                        scaled.recycle()
                    }
                }
                onProgress(i + 1, total)
            }
            doc.save(dest)
        }
    }

    private fun flatten(b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(android.graphics.Color.WHITE)
        c.drawBitmap(b, 0f, 0f, null)
        return out
    }

    fun extractText(input: File, password: String? = null): String =
        PDDocument.load(input, password ?: "", mem()).use { PDFTextStripper().getText(it) }
}
