package com.geoproof.pro.pdf

import android.content.Context
import android.graphics.Bitmap
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.ocr.OcrResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.OutputStream
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

data class PdfOptions(
    val pageSize: PageSizeChoice = PageSizeChoice.A4,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val marginMm: Float = 0f,
    val quality: PdfQuality = PdfQuality.MEDIUM,
    val searchable: Boolean = true,
    val password: String? = null,
    val title: String? = null,
    val author: String? = null,
)

/** A page source; [load] is called once, lazily, so only one page bitmap is in memory at a time. */
class PdfPageSource(
    val load: () -> Bitmap,
    val ocr: OcrResult? = null,
    val physicalMm: Pair<Float, Float>? = null,
)

class PdfBuilder(context: Context) {
    private val appContext = context.applicationContext

    init { PDFBoxResourceLoader.init(appContext) }

    private fun loadFont(doc: PDDocument): PDFont =
        appContext.assets.open("fonts/GeoProofOcrLayer.ttf").use { PDType0Font.load(doc, it, false) }

    /** Page rectangle in PDF points for an image of [imgW] x [imgH]. */
    fun pageRect(o: PdfOptions, imgW: Int, imgH: Int, physicalMm: Pair<Float, Float>?): PDRectangle {
        val landscape = imgW > imgH
        val (wmm, hmm) = when (o.pageSize) {
            PageSizeChoice.ORIGINAL -> {
                if (physicalMm != null) {
                    val a = max(physicalMm.first, physicalMm.second); val b = min(physicalMm.first, physicalMm.second)
                    if (landscape) a to b else b to a
                } else (imgW / 200f * 25.4f) to (imgH / 200f * 25.4f)
            }
            PageSizeChoice.CUSTOM -> o.customWidthMm.coerceIn(20f, 2000f) to o.customHeightMm.coerceIn(20f, 2000f)
            else -> {
                val a = o.pageSize.widthMm; val b = o.pageSize.heightMm
                if (landscape) b to a else a to b
            }
        }
        val extra = if (o.pageSize == PageSizeChoice.ORIGINAL) 2 * o.marginMm else 0f
        return PDRectangle(mmToPt(wmm + extra), mmToPt(hmm + extra))
    }

    private fun prepare(bitmap: Bitmap, q: PdfQuality): Bitmap = BitmapIO.scaledCopy(bitmap, q.maxSidePx)

    /**
     * Writes a PDF to [out]. Pages are embedded as JPEG at the chosen quality; when
     * [PdfOptions.searchable] is set and OCR exists, an invisible, aligned text layer
     * (render mode 3) is added so the PDF can be searched and text selected.
     */
    fun build(
        pages: List<PdfPageSource>,
        options: PdfOptions,
        out: OutputStream,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) {
        require(pages.isNotEmpty()) { "No pages to export" }
        PDDocument(MemoryUsageSetting.setupMixed(48L * 1024 * 1024)).use { doc ->
            doc.documentInformation.apply {
                title = options.title ?: "GeoProof document"
                creator = "GeoProof Pro"
                producer = "GeoProof Pro (PdfBox-Android)"
                options.author?.takeIf { it.isNotBlank() }?.let { author = it }
                creationDate = Calendar.getInstance()
            }
            val font = if (options.searchable && pages.any { it.ocr != null }) loadFont(doc) else null
            pages.forEachIndexed { index, src ->
                if (isCancelled()) throw InterruptedException("Export cancelled")
                val original = src.load()
                val bmp = prepare(original, options.quality)
                if (bmp !== original) original.recycle()
                val rect = pageRect(options, bmp.width, bmp.height, src.physicalMm)
                val page = PDPage(rect)
                doc.addPage(page)
                val image = JPEGFactory.createFromImage(doc, bmp, options.quality.jpegQuality / 100f)
                val margin = if (options.pageSize == PageSizeChoice.ORIGINAL) mmToPt(options.marginMm) else mmToPt(options.marginMm)
                val availW = rect.width - 2 * margin; val availH = rect.height - 2 * margin
                val s = min(availW / bmp.width, availH / bmp.height)
                val dw = bmp.width * s; val dh = bmp.height * s
                val x0 = (rect.width - dw) / 2f; val y0 = (rect.height - dh) / 2f
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(image, x0, y0, dw, dh)
                    val ocr = src.ocr
                    if (font != null && ocr != null && ocr.imageWidth > 0) {
                        writeTextLayer(cs, font, ocr, x0, y0, dw / ocr.imageWidth, dh / ocr.imageHeight)
                    }
                }
                bmp.recycle()
                onProgress(index + 1, pages.size)
            }
            options.password?.takeIf { it.isNotEmpty() }?.let { pw ->
                val policy = StandardProtectionPolicy(pw, pw, AccessPermission())
                policy.encryptionKeyLength = 256
                doc.protect(policy)
            }
            doc.save(out)
        }
    }

    private fun writeTextLayer(cs: PDPageContentStream, font: PDFont, ocr: OcrResult, x0: Float, y0: Float, sx: Float, sy: Float) {
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (line in ocr.lines) {
            val words = line.words.ifEmpty { listOf(com.geoproof.pro.ocr.OcrWord(line.text, line.box)) }
            for (w in words) {
                val text = OcrFontCoverage.sanitize(w.text)
                if (text.isBlank()) continue
                val fontSize = max(1f, w.box.height * sy)
                val natural = font.getStringWidth(text) / 1000f * fontSize
                if (natural <= 0f) continue
                val target = max(1f, w.box.width * sx)
                val x = x0 + w.box.left * sx
                val baseline = y0 + (ocr.imageHeight - w.box.bottom) * sy + 0.2f * fontSize
                cs.setFont(font, fontSize)
                cs.setHorizontalScaling((target / natural * 100f).coerceIn(1f, 1000f))
                cs.setTextMatrix(Matrix.getTranslateInstance(x, baseline))
                cs.showText(text)
            }
        }
        cs.endText()
    }

    /**
     * Estimated output size: encodes up to [sample] pages at the chosen settings and
     * extrapolates. Always presented to users as an estimate.
     */
    fun estimateSize(pages: List<PdfPageSource>, options: PdfOptions, sample: Int = 3): Long {
        if (pages.isEmpty()) return 0
        val idx = if (pages.size <= sample) pages.indices.toList() else listOf(0, pages.size / 2, pages.size - 1)
        var total = 0L
        for (i in idx) {
            val original = pages[i].load()
            val bmp = prepare(original, options.quality)
            if (bmp !== original) original.recycle()
            total += BitmapIO.jpegBytes(bmp, options.quality.jpegQuality).size
            bmp.recycle()
        }
        val textLayer = pages.sumOf { p -> (p.ocr?.text?.length ?: 0) * 12L }
        return total / idx.size * pages.size + textLayer + 12_000L + if (pages.any { it.ocr != null } && options.searchable) 14_000L else 0L
    }

    fun buildToFile(pages: List<PdfPageSource>, options: PdfOptions, dest: File, onProgress: (Int, Int) -> Unit = { _, _ -> }, isCancelled: () -> Boolean = { false }) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        try {
            tmp.outputStream().buffered().use { build(pages, options, it, onProgress, isCancelled) }
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, true); tmp.delete() }
        } finally { tmp.delete() }
    }
}
