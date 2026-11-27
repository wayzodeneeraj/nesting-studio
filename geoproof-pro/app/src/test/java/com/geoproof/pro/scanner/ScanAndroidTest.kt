package com.geoproof.pro.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.TestImages
import com.geoproof.pro.imaging.BitmapIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanAndroidTest {
    private val dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "scan").apply { mkdirs() }

    /** Photo of an A4-proportioned page in perspective on a dark textured desk. */
    private fun deskPhoto(w: Int = 1600, h: Int = 2000, quad: List<Pair<Float, Float>>): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(70, 52, 40))
        val grain = Paint().apply { color = Color.rgb(85, 64, 48) }
        for (i in 0 until h step 23) c.drawRect(0f, i.toFloat(), w.toFloat(), i + 6f, grain)
        val path = Path().apply { moveTo(quad[0].first, quad[0].second); quad.drop(1).forEach { lineTo(it.first, it.second) }; close() }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(236, 234, 228) })
        // "Text" lines inside the page (drawn roughly following its top edge).
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 40, 50); strokeWidth = 9f }
        for (k in 1..14) {
            val t = k / 16f
            val lx = quad[0].first + (quad[3].first - quad[0].first) * t; val ly = quad[0].second + (quad[3].second - quad[0].second) * t
            val rx = quad[1].first + (quad[2].first - quad[1].first) * t; val ry = quad[1].second + (quad[2].second - quad[1].second) * t
            c.drawLine(lx + (rx - lx) * 0.12f, ly + (ry - ly) * 0.12f, lx + (rx - lx) * 0.8f, ly + (ry - ly) * 0.8f, ink)
        }
        return b
    }

    @Test fun detectsPageOnRealBitmapAndWarpsToPageAspect() {
        // A real A4 sheet (210 x 297) photographed at an angle through a pinhole camera.
        val q = PerspectiveAspectTest.project(210.0, 297.0, rx = 30.0, ry = -12.0, rz = 3.0, z = 420.0, f = 1500.0, imgW = 1600, imgH = 2000)
            .map { it.x.toFloat() to it.y.toFloat() }
        val photo = deskPhoto(quad = q)
        val r = ScanProcessor.detect(photo)
        assertNotNull(r)
        val found = r!!.quad.points().map { it.x * photo.width to it.y * photo.height }
        val diag = hypot(photo.width.toDouble(), photo.height.toDouble())
        found.zip(q).forEach { (a, b) -> assertTrue("corner $a vs $b", hypot((a.first - b.first).toDouble(), (a.second - b.second).toDouble()) / diag < 0.02) }
        val warped = ScanProcessor.warp(photo, r.quad)
        val aspect = warped.height.toFloat() / warped.width
        assertEquals(297f / 210f, aspect, 0.05f) // true A4 proportions recovered from perspective
        // Corners of the corrected page are paper, not desk.
        listOf(10 to 10, warped.width - 10 to 10, 10 to warped.height - 10, warped.width - 10 to warped.height - 10).forEach { (x, y) ->
            assertTrue("corner ($x,$y) should be paper", Color.red(warped.getPixel(x, y)) > 180)
        }
    }

    @Test fun forcedAspectForIdCards() {
        val b = TestImages.photo(1200, 900)
        val out = ScanProcessor.warp(b, NQuad.inset(0.1f), ScanMode.ID_CARD.aspect)
        assertEquals(85.6f / 54f, out.width.toFloat() / out.height, 0.02f)
    }

    @Test fun renderUsesOriginalAndNeverModifiesIt() {
        val src = TestImages.writeJpeg(deskPhoto(1200, 1500, listOf(200f to 150f, 1000f to 180f, 1060f to 1350f, 150f to 1320f)), File(dir, "orig.jpg"))
        val hash = TestImages.sha(src)
        val page = ScanPage("p1", src.absolutePath, quad = NQuad.inset(0.1f), rotation = 90, filter = ScanFilter.BLACK_WHITE)
        val out = ScanProcessor.render(page, ScanMode.DOCUMENT, maxSide = 1000)
        assertTrue("rotated 90° → landscape", out.width > out.height)
        // Black & white filter yields only pure black / white pixels.
        val px = IntArray(out.width * out.height); out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
        assertTrue(px.all { (it and 0xFFFFFF) == 0 || (it and 0xFFFFFF) == 0xFFFFFF })
        assertEquals("original file untouched", hash, TestImages.sha(src))
    }

    @Test fun deskewCorrectionOnRotatedPage() {
        val b = Bitmap.createBitmap(1000, 1300, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE)
        c.rotate(5f, 500f, 650f)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        for (row in 0 until 30) for (word in 0 until 7) c.drawRect(120f + word * 110f, 120f + row * 36f, 200f + word * 110f, 134f + row * 36f, ink)
        val corr = ScanProcessor.estimateSkewCorrection(b)
        assertEquals(-5f, corr, 0.7f)
    }

    @Test fun filtersProduceExpectedChannels() {
        val b = TestImages.photo(300, 200)
        val gray = ScanProcessor.applyFilter(b, ScanFilter.GRAYSCALE, ScanAdjustments())
        for (y in 0 until 200 step 17) for (x in 0 until 300 step 13) {
            val p = gray.getPixel(x, y); assertTrue(Color.red(p) == Color.green(p) && Color.green(p) == Color.blue(p))
        }
        val orig = ScanProcessor.applyFilter(b, ScanFilter.ORIGINAL, ScanAdjustments())
        assertTrue(orig === b)
    }

    @Test fun shadowRemovalFlattensIllumination() {
        // Page with a strong left-to-right shadow gradient and some text.
        val w = 800; val h = 600
        val px = IntArray(w * h) { i -> val x = i % w; val v = (110 + 130 * x / w); ImageOps.argb(255, v, v, v) }
        for (y in 100 until 500 step 40) for (x in 100 until 700) for (t in 0 until 6) px[(y + t) * w + x] = ImageOps.argb(255, 30, 30, 30)
        fun paperStd(p: IntArray): Double {
            val vals = (0 until w * h).filter { val y = it / w; (y - 100) % 40 >= 10 && y in 120..480 }.map { ImageOps.luma(p[it]).toDouble() }
            val m = vals.average(); return kotlin.math.sqrt(vals.sumOf { (it - m) * (it - m) } / vals.size)
        }
        val before = paperStd(px)
        ImageOps.normalizeBackground(px, w, h)
        val after = paperStd(px)
        assertTrue("paper std before=$before after=$after", after < before * 0.35)
    }
}
