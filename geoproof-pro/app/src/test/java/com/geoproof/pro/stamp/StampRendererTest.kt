package com.geoproof.pro.stamp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.geoproof.pro.TestImages
import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.location.AddressInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StampRendererTest {
    private val formats = StampFormats(DateFormatChoice.DD_MM_YYYY, true, CoordinateFormat.DECIMAL)
    private fun data(fix: Boolean, address: Boolean = true, mock: Boolean = false) = StampData(
        timestamp = 1_764_201_600_000L, fix = if (fix) TestImages.fix(mock = mock) else null,
        address = if (address) AddressInfo("12 Test Road, Pune, Maharashtra 411001, India", "Pune", "Maharashtra", "India", "411001") else null,
        bearingDeg = 45f, projectName = "Bridge", organization = "Org", remarks = "Check", referenceNo = "GP-2026-0001", logo = null, map = null,
    )

    @Test fun noFixNeverShowsCoordinates() {
        val lines = StampRenderer.buildLines(StampConfig(), data(fix = false), formats)
        val text = lines.joinToString("\n") { it.value }
        assertTrue(text.contains("Location unavailable"))
        assertFalse("must not contain coordinates", text.contains("18.52") || text.contains("73.85"))
        assertFalse("no accuracy/altitude without a fix", lines.any { it.label == "Accuracy" || it.label == "Altitude" })
    }

    @Test fun fixShowsExactCoordinatesAndSource() {
        val lines = StampRenderer.buildLines(StampConfig(), data(fix = true), formats)
        val text = lines.joinToString("\n") { it.value }
        assertTrue(text.contains("18.520430°") && text.contains("73.856743°"))
        assertTrue(text.contains("±4.5 m (GPS)"))
        assertTrue(lines.filter { it.value.contains("18.520430") }.all { it.fromGps })
        assertTrue(lines.first { it.label == "Project" }.fromGps.not())
    }

    @Test fun mockLocationIsFlagged() {
        val lines = StampRenderer.buildLines(StampConfig(), data(fix = true, mock = true), formats)
        assertTrue(lines.any { it.warn && it.value.contains("mock", ignoreCase = true) })
    }

    @Test fun missingAddressIsLabelledNotGuessed() {
        val lines = StampRenderer.buildLines(StampConfig(), data(fix = true, address = false), formats)
        assertTrue(lines.any { it.value == "Address unavailable" })
    }

    @Test fun everyStyleAndPositionStaysInsideImage() {
        for (style in StampStyle.entries) for (pos in StampPosition.entries) for ((w, h) in listOf(1200 to 1600, 1600 to 1200)) {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cfg = StampConfig.preset(style).copy(position = pos)
            val r = StampRenderer.draw(Canvas(b), w, h, cfg, data(fix = true), formats)
            assertTrue("$style $pos rect $r outside ${w}x$h", r.left >= 0f && r.top >= 0f && r.right <= w && r.bottom <= h)
            assertTrue("$style $pos empty", r.width() > 50 && r.height() > 30)
        }
    }

    @Test fun previewAndOutputAreProportional() {
        val cfg = StampConfig.preset(StampStyle.ENGINEERING).copy(position = StampPosition.BOTTOM_RIGHT)
        val small = StampRenderer.draw(Canvas(Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)), 600, 800, cfg, data(true), formats)
        val big = StampRenderer.draw(Canvas(Bitmap.createBitmap(1800, 2400, Bitmap.Config.ARGB_8888)), 1800, 2400, cfg, data(true), formats)
        assertEquals(small.left * 3, big.left, 6f)
        assertEquals(small.top * 3, big.top, 12f)
        assertEquals(small.width() * 3, big.width(), 6f)
        assertTrue(abs(small.height() * 3 - big.height()) / big.height() < 0.05f)
    }

    @Test fun stampChangesPixelsOnlyInsideItsArea() {
        val photo = TestImages.photo(1200, 1600, Color.rgb(10, 200, 10))
        val before = photo.copy(Bitmap.Config.ARGB_8888, false)
        val out = StampRenderer.stampBitmap(photo.copy(Bitmap.Config.ARGB_8888, true), StampConfig(), data(true), formats)
        assertEquals(before.getPixel(600, 100), out.getPixel(600, 100)) // top of image untouched (stamp at bottom-left)
        var changed = 0
        for (y in 1300 until 1580 step 10) for (x in 40 until 700 step 10) if (before.getPixel(x, y) != out.getPixel(x, y)) changed++
        assertTrue("stamp should draw over the photo ($changed)", changed > 200)
    }
}
