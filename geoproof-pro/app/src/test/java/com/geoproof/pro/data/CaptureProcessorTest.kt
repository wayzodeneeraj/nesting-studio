package com.geoproof.pro.data

import androidx.exifinterface.media.ExifInterface
import com.geoproof.pro.TestEnv
import com.geoproof.pro.TestImages
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.storage.CaptureInput
import com.geoproof.pro.data.storage.CaptureProcessor
import com.geoproof.pro.frames.AspectChoice
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.imaging.ExifTools
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class CaptureProcessorTest {
    private val env = TestEnv()
    private val proc = CaptureProcessor(env.library, env.settings)
    @After fun tearDown() = env.close()

    private fun raw() = TestImages.cameraJpeg(File(env.library.captureDir, "raw_${System.nanoTime()}.jpg"))

    private fun capture(mode: CameraMode, stamp: Boolean, exif: Boolean, withFix: Boolean, frame: FrameDocument? = null) = runBlocking {
        env.settings.update { it.copy(visibleStamp = stamp, exifGps = exif, keepOriginals = true, saveToDeviceGallery = false) }
        val s = env.settings.current()
        proc.process(CaptureInput(raw(), mode, s, 1_764_201_600_000L, if (withFix) TestImages.fix() else null, 30f, null, null, "Remark", frameDoc = frame))
    }

    @Test fun normalModeKeepsNoLocation() {
        val m = capture(CameraMode.NORMAL, stamp = true, exif = true, withFix = true)
        assertEquals(MediaType.PHOTO, m.type)
        assertFalse(ExifTools.hasLocation(env.library.file(m.fileName)))
        assertNull(m.latitude)
        assertNull(m.originalFileName) // nothing was modified, so no separate original
        assertEquals("TestMake", ExifInterface(env.library.file(m.fileName).absolutePath).getAttribute(ExifInterface.TAG_MAKE))
    }

    @Test fun gpsModeStampAndExif() {
        val m = capture(CameraMode.GPS, stamp = true, exif = true, withFix = true)
        assertEquals(MediaType.GPS_PHOTO, m.type)
        val f = env.library.file(m.fileName)
        val ll = ExifInterface(f.absolutePath).latLong!!
        assertEquals(18.520430, ll[0], 1e-5)
        assertEquals(18.520430, m.latitude!!, 1e-9)
        assertEquals("gps", m.locationProvider)
        // Upright output: camera EXIF said rotate 90 on a 1600x1200 image.
        assertEquals(1200 to 1600, BitmapIO.bounds(f))
        assertNotNull(m.originalFileName)
        assertTrue(env.library.file(m.originalFileName!!).exists())
        assertNotNull(m.referenceNo)
        assertTrue(env.library.file(m.thumbFileName!!).exists())
    }

    @Test fun gpsModeStampOnlyHasNoExifGps() {
        val m = capture(CameraMode.GPS, stamp = true, exif = false, withFix = true)
        assertFalse(ExifTools.hasLocation(env.library.file(m.fileName)))
        assertFalse(ExifTools.hasLocation(env.library.file(m.originalFileName!!)))
        assertNotNull("visible stamp enabled, so location kept in the private library record", m.latitude)
    }

    @Test fun gpsModeExifOnlyKeepsCameraJpeg() {
        val m = capture(CameraMode.GPS, stamp = false, exif = true, withFix = true)
        val f = env.library.file(m.fileName)
        assertTrue(ExifTools.hasLocation(f))
        assertNull("no pixel change, no separate original", m.originalFileName)
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
    }

    @Test fun gpsModeNeitherStoresNoLocationAnywhere() {
        val m = capture(CameraMode.GPS, stamp = false, exif = false, withFix = true)
        assertFalse(ExifTools.hasLocation(env.library.file(m.fileName)))
        assertNull(m.latitude); assertNull(m.address)
        assertEquals(MediaType.PHOTO, m.type)
    }

    @Test fun gpsModeWithoutFixNeverInventsLocation() {
        val m = capture(CameraMode.GPS, stamp = true, exif = true, withFix = false)
        assertFalse(ExifTools.hasLocation(env.library.file(m.fileName)))
        assertNull(m.latitude); assertNull(m.longitude)
    }

    @Test fun frameModeComposesFrame() {
        val doc = FrameDocument(frameKey = "builtin:photo_instant", aspect = AspectChoice.SQUARE)
        val m = capture(CameraMode.FRAME, stamp = false, exif = false, withFix = true, frame = doc)
        assertEquals(MediaType.FRAMED_PHOTO, m.type)
        val (w, h) = BitmapIO.bounds(env.library.file(m.fileName))
        assertEquals(w, h)
        assertFalse(ExifTools.hasLocation(env.library.file(m.fileName)))
    }

    @Test fun referenceAndSequenceIncrement() {
        val a = capture(CameraMode.NORMAL, false, false, false)
        val b = capture(CameraMode.NORMAL, false, false, false)
        assertTrue(a.referenceNo != b.referenceNo)
        assertTrue(a.displayName != b.displayName)
    }
}
