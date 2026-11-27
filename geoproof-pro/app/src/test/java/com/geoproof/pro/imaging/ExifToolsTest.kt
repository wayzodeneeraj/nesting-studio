package com.geoproof.pro.imaging

import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.TestImages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExifToolsTest {
    private val dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "exif").apply { mkdirs() }

    private fun jpeg(name: String) = TestImages.writeJpeg(TestImages.photo(400, 300), File(dir, name))

    @Test fun writesGpsWhenEnabled() {
        val f = jpeg("gps.jpg")
        val src = ExifInterface(TestImages.cameraJpeg(File(dir, "src.jpg")).absolutePath)
        ExifTools.writeOutputExif(f, src, ExifTools.OutputExif(1_764_201_600_000L, TestImages.fix(), 90f, writeGps = true, description = "Remark"))
        val e = ExifInterface(f.absolutePath)
        val ll = e.latLong
        assertNotNull(ll)
        assertEquals(18.520430, ll!![0], 1e-5)
        assertEquals(73.856743, ll[1], 1e-5)
        assertEquals("GPS", e.getAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD))
        assertEquals("T", e.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF))
        assertEquals("TestMake", e.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals(ExifInterface.ORIENTATION_NORMAL, e.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertEquals("GeoProof Pro", e.getAttribute(ExifInterface.TAG_SOFTWARE))
    }

    @Test fun noGpsWhenDisabledEvenWithFix() {
        val f = jpeg("nogps.jpg")
        ExifTools.writeOutputExif(f, null, ExifTools.OutputExif(1_764_201_600_000L, TestImages.fix(), 90f, writeGps = false))
        assertFalse(ExifTools.hasLocation(f))
        assertNull(ExifInterface(f.absolutePath).latLong)
    }

    @Test fun noGpsWithoutFix() {
        val f = jpeg("nofix.jpg")
        ExifTools.writeOutputExif(f, null, ExifTools.OutputExif(1_764_201_600_000L, null, null, writeGps = true))
        assertFalse(ExifTools.hasLocation(f))
    }

    @Test fun stripLocationRemovesAllGpsTags() {
        val f = jpeg("strip.jpg")
        ExifTools.writeOutputExif(f, null, ExifTools.OutputExif(1_764_201_600_000L, TestImages.fix(), 10f, writeGps = true))
        assertTrue(ExifTools.hasLocation(f))
        assertTrue(ExifTools.stripLocation(f))
        val e = ExifInterface(f.absolutePath)
        ExifTools.LOCATION_TAGS.forEach { assertNull("$it should be removed", e.getAttribute(it)) }
    }

    @Test fun stripSensitiveRemovesIdentifiers() {
        val f = jpeg("sens.jpg")
        ExifInterface(f.absolutePath).apply {
            setAttribute(ExifInterface.TAG_BODY_SERIAL_NUMBER, "SN123"); setAttribute(ExifInterface.TAG_CAMERA_OWNER_NAME, "Owner")
            setAttribute(ExifInterface.TAG_ARTIST, "Someone"); setGpsInfo(android.location.Location("gps").apply { latitude = 1.0; longitude = 2.0 }); saveAttributes()
        }
        assertTrue(ExifTools.stripSensitive(f))
        val e = ExifInterface(f.absolutePath)
        assertNull(e.getAttribute(ExifInterface.TAG_BODY_SERIAL_NUMBER))
        assertNull(e.getAttribute(ExifInterface.TAG_CAMERA_OWNER_NAME))
        assertNull(e.getAttribute(ExifInterface.TAG_ARTIST))
        assertNull(e.latLong)
    }

    @Test fun decodeAppliesExifOrientation() {
        val f = TestImages.cameraJpeg(File(dir, "rot.jpg"), 800, 600, ExifInterface.ORIENTATION_ROTATE_90)
        val b = BitmapIO.decodeFile(f)
        assertEquals(600, b.width); assertEquals(800, b.height)
        assertEquals(600 to 800, BitmapIO.boundsOriented(f))
    }

    @Test fun decodeRespectsPixelBudget() {
        val f = TestImages.writeJpeg(TestImages.photo(4000, 3000), File(dir, "big.jpg"))
        val b = BitmapIO.decodeFile(f, maxPixels = 3_000_000L)
        assertTrue("${b.width}x${b.height}", b.width.toLong() * b.height <= 3_000_000L)
        assertEquals(4f / 3f, b.width.toFloat() / b.height, 0.01f)
    }
}

@RunWith(RobolectricTestRunner::class)
class ExifDateTest {
    @Test fun parsesDateTimeOriginalWithOffset() {
        val f = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "date.jpg")
        TestImages.writeJpeg(TestImages.photo(50, 50), f)
        ExifInterface(f.absolutePath).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:11:27 10:30:00"); setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+05:30"); saveAttributes()
        }
        assertEquals(1_795_755_600_000L, ExifTools.readDateTime(ExifInterface(f.absolutePath)))
    }
}
