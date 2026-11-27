package com.geoproof.pro.pdf

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.TestImages
import com.geoproof.pro.ocr.OcrBox
import com.geoproof.pro.ocr.OcrLine
import com.geoproof.pro.ocr.OcrResult
import com.geoproof.pro.ocr.OcrScript
import com.geoproof.pro.ocr.OcrWord
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * PDF generation is verified with desktop Apache PDFBox 3 (an independent parser),
 * and the system `pdftotext` when available. The OCR result used here is a
 * hand-written test fixture — it exercises the text-layer writer, not OCR itself.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dir = File(ctx.cacheDir, "pdf").apply { mkdirs() }
    private val builder = PdfBuilder(ctx)
    private val tools = PdfTools(ctx)

    private fun fixtureOcr(w: Int, h: Int) = OcrResult(
        text = "GeoProof Inspection 2026\nनमस्ते महाराष्ट्र",
        lines = listOf(
            OcrLine("GeoProof Inspection 2026", OcrBox(100f, 100f, 900f, 160f), listOf(
                OcrWord("GeoProof", OcrBox(100f, 100f, 400f, 160f)), OcrWord("Inspection", OcrBox(430f, 100f, 760f, 160f)), OcrWord("2026", OcrBox(790f, 100f, 900f, 160f)))),
            OcrLine("नमस्ते महाराष्ट्र", OcrBox(100f, 220f, 700f, 280f), listOf(OcrWord("नमस्ते", OcrBox(100f, 220f, 330f, 280f)), OcrWord("महाराष्ट्र", OcrBox(360f, 220f, 700f, 280f)))),
        ), imageWidth = w, imageHeight = h, script = OcrScript.DEVANAGARI,
    )

    private fun pages(n: Int, ocr: Boolean): List<PdfPageSource> = (0 until n).map { i ->
        PdfPageSource({ TestImages.photo(1240, 1754) }, if (ocr) fixtureOcr(1240, 1754) else null)
    }

    @Test fun multipageA4WithSearchableTextLayer() {
        val f = File(dir, "searchable.pdf")
        builder.buildToFile(pages(3, ocr = true), PdfOptions(pageSize = PageSizeChoice.A4, quality = PdfQuality.MEDIUM, searchable = true), f)
        Loader.loadPDF(f).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val box = doc.getPage(0).mediaBox
            assertEquals(595.3f, box.width, 1f); assertEquals(841.9f, box.height, 1f)
            val text = PDFTextStripper().getText(doc)
            assertTrue("Latin text extractable: $text", text.contains("GeoProof") && text.contains("Inspection"))
            assertTrue("Devanagari text extractable: $text", text.contains("नमस्ते") && text.contains("महाराष्ट्र"))
            // Page images are JPEG (DCT) encoded.
            val res = doc.getPage(0).resources
            val img = res.xObjectNames.map { res.getXObject(it) }.filterIsInstance<PDImageXObject>().first()
            assertEquals("jpg", img.suffix)
        }
        // Independent check with poppler's pdftotext, if installed.
        val pdftotext = File("/usr/bin/pdftotext")
        if (pdftotext.exists()) {
            val p = ProcessBuilder(pdftotext.absolutePath, f.absolutePath, "-").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText(); p.waitFor()
            assertTrue("pdftotext output: $out", out.contains("GeoProof") && out.contains("नमस्ते"))
        }
    }

    @Test fun nonSearchableHasNoText() {
        val f = File(dir, "plain.pdf")
        builder.buildToFile(pages(1, ocr = true), PdfOptions(searchable = false), f)
        Loader.loadPDF(f).use { assertTrue(PDFTextStripper().getText(it).isBlank()) }
    }

    @Test fun pageSizesAndOrientation() {
        val landscape = listOf(PdfPageSource({ TestImages.photo(1600, 1000) }))
        val f = File(dir, "letter.pdf")
        builder.buildToFile(landscape, PdfOptions(pageSize = PageSizeChoice.LETTER), f)
        Loader.loadPDF(f).use { val b = it.getPage(0).mediaBox; assertEquals(792f, b.width, 1f); assertEquals(612f, b.height, 1f) }
        val c = File(dir, "custom.pdf")
        builder.buildToFile(landscape, PdfOptions(pageSize = PageSizeChoice.CUSTOM, customWidthMm = 100f, customHeightMm = 50f), c)
        Loader.loadPDF(c).use { val b = it.getPage(0).mediaBox; assertEquals(283.5f, b.width, 1f); assertEquals(141.7f, b.height, 1f) }
        val o = File(dir, "orig.pdf")
        builder.buildToFile(listOf(PdfPageSource({ TestImages.photo(1000, 640) }, null, 85.6f to 54f)), PdfOptions(pageSize = PageSizeChoice.ORIGINAL), o)
        Loader.loadPDF(o).use { val b = it.getPage(0).mediaBox; assertEquals(242.6f, b.width, 1f); assertEquals(153.1f, b.height, 1f) }
    }

    @Test fun qualityAffectsSizeAndEstimateIsClose() {
        val sizes = PdfQuality.entries.associateWith { q ->
            val f = File(dir, "q_$q.pdf"); builder.buildToFile(pages(2, false), PdfOptions(quality = q), f); f.length()
        }
        assertTrue(sizes.toString(), sizes[PdfQuality.LOW]!! < sizes[PdfQuality.MEDIUM]!! && sizes[PdfQuality.MEDIUM]!! < sizes[PdfQuality.HIGH]!!)
        val est = builder.estimateSize(pages(2, false), PdfOptions(quality = PdfQuality.MEDIUM))
        val actual = sizes[PdfQuality.MEDIUM]!!
        assertTrue("estimate $est vs actual $actual", est in (actual * 0.6).toLong()..(actual * 1.4).toLong())
    }

    @Test fun passwordProtection() {
        val f = File(dir, "locked.pdf")
        builder.buildToFile(pages(1, false), PdfOptions(password = "s3cret!"), f)
        try { Loader.loadPDF(f).close(); fail("opened without password") } catch (e: InvalidPasswordException) { }
        Loader.loadPDF(f, "s3cret!").use { assertTrue(it.isEncrypted); assertEquals(256, it.encryption.length) }
        assertTrue(tools.isEncrypted(f))
        val un = File(dir, "unlocked.pdf"); tools.removePassword(f, "s3cret!", un)
        Loader.loadPDF(un).use { assertTrue(!it.isEncrypted) }
    }

    @Test fun mergeSplitExtractCompress() {
        val a = File(dir, "a.pdf"); builder.buildToFile(pages(2, true), PdfOptions(quality = PdfQuality.HIGH), a)
        val b = File(dir, "b.pdf"); builder.buildToFile(pages(3, false), PdfOptions(quality = PdfQuality.HIGH), b)
        val m = File(dir, "m.pdf"); tools.merge(listOf(a, b), m)
        assertEquals(5, tools.pageCount(m))
        assertTrue(tools.extractText(m).contains("GeoProof"))
        val parts = tools.split(m, 2, File(dir, "split"), "part")
        assertEquals(listOf(2, 2, 1), parts.map { tools.pageCount(it) })
        val e = File(dir, "e.pdf"); tools.extract(m, com.geoproof.pro.ui.pdf.parsePageRanges("2-3, 5, 99", 5), e)
        assertEquals(3, tools.pageCount(e))
        val c = File(dir, "c.pdf"); tools.compress(m, PdfQuality.LOW, c)
        assertEquals(5, tools.pageCount(c))
        assertTrue("compressed ${c.length()} < ${m.length()}", c.length() < m.length())
    }

    @Test fun pageRangeParser() {
        assertEquals(listOf(1, 2, 3, 5), com.geoproof.pro.ui.pdf.parsePageRanges("1-3,5", 10))
        assertEquals(listOf(3, 4), com.geoproof.pro.ui.pdf.parsePageRanges("4-3, x, 0, 11", 10))
    }

    @Test fun coverageSanitizer() {
        assertEquals("abc", OcrFontCoverage.sanitize("abc"))
        assertEquals("नमस्ते", OcrFontCoverage.sanitize("नमस्ते"))
        assertEquals("a?b", OcrFontCoverage.sanitize("a中b"))
    }

    @Suppress("unused") private fun Bitmap.cleanup() = recycle()
}
