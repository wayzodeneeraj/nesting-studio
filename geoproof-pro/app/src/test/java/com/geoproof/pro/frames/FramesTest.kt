package com.geoproof.pro.frames

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import com.geoproof.pro.TestEnv
import com.geoproof.pro.TestImages
import com.geoproof.pro.data.settings.AppSettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FramesTest {
    private val env = TestEnv()
    private val store = CustomFrameStore(env.context, env.db, env.library)
    @After fun tearDown() = env.close()

    private val values = mapOf(DynamicField.ORGANIZATION to "Org", DynamicField.DATE to "27/11/2026", DynamicField.EVENT to "Event", DynamicField.LOGO to "logo")

    @Test fun atLeastTwentyOriginalFramesCoveringAllCategories() {
        assertTrue(BuiltInFrames.all.size >= 20)
        val cats = BuiltInFrames.all.map { it.category }.toSet()
        FrameCategory.entries.filter { it != FrameCategory.CUSTOM }.forEach { assertTrue("missing $it", it in cats) }
        assertEquals(BuiltInFrames.all.size, BuiltInFrames.all.map { it.key }.toSet().size)
    }

    @Test fun everyBuiltInFrameRendersInPortraitLandscapeAndSquare() {
        val photo = TestImages.photo(800, 600)
        for (f in BuiltInFrames.all) for (aspect in listOf(AspectChoice.PORTRAIT_4_5, AspectChoice.LANDSCAPE_4_3, AspectChoice.SQUARE)) {
            val doc = FrameDocument(frameKey = "builtin:${f.key}", aspect = aspect)
            val out = FrameCompositor.renderToBitmap(doc, photo, values, FrameResources(logo = TestImages.photo(120, 120)), maxSide = 1200)
            assertEquals("${f.key} $aspect ratio", aspect.ratio!!, out.width.toFloat() / out.height, 0.01f)
            val pr = FrameCompositor.photoRect(doc, out.width, out.height, values, FrameResources())
            assertTrue("${f.key} $aspect photo rect $pr", pr.left >= 0 && pr.top >= 0 && pr.right <= out.width && pr.bottom <= out.height)
            assertTrue("${f.key} $aspect photo area too small", pr.width() * pr.height() >= out.width * out.height * 0.15f)
        }
    }

    @Test fun livePreviewGeometryMatchesOutput() {
        for (f in BuiltInFrames.all) {
            val doc = FrameDocument(frameKey = "builtin:${f.key}", aspect = AspectChoice.PORTRAIT_3_4)
            val preview = FrameCompositor.photoRect(doc, 540, 720, values, FrameResources())
            val output = FrameCompositor.photoRect(doc, 2160, 2880, values, FrameResources())
            assertEquals(f.key, preview.left * 4, output.left, 4f)
            assertEquals(f.key, preview.top * 4, output.top, 4f)
            assertEquals(f.key, preview.width() * 4, output.width(), 6f)
            assertEquals(f.key, preview.height() * 4, output.height(), 6f)
        }
    }

    private fun pngFrame(): File {
        val b = Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888) // transparent by default
        val c = Canvas(b)
        val red = Paint().apply { color = Color.RED }
        c.drawRect(0f, 0f, 400f, 40f, red); c.drawRect(0f, 460f, 400f, 500f, red); c.drawRect(0f, 0f, 40f, 500f, red); c.drawRect(360f, 0f, 400f, 500f, red)
        return File(env.context.cacheDir, "frame.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun transparentPngFrameShowsPhotoThroughTransparency() = runBlocking {
        val asset = store.import(Uri.fromFile(pngFrame()), "Red border")
        assertTrue(asset.hasTransparency)
        assertEquals("image/png", asset.mimeType)
        val src = store.load(asset)
        val doc = FrameDocument(frameKey = "custom:${asset.id}", customMode = CustomFrameMode.OVERLAY)
        val green = Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val res = FrameResources(src)
        val (w, h) = FrameCompositor.canvasSize(doc, 400, 500, res)
        assertEquals(400f / 500f, w.toFloat() / h, 0.01f) // canvas follows the frame's own aspect
        val out = FrameCompositor.renderToBitmap(doc, green, emptyMap(), res)
        val centre = out.getPixel(out.width / 2, out.height / 2)
        val border = out.getPixel(out.width / 2, (out.height * 0.02f).toInt())
        assertEquals(Color.GREEN, centre)
        assertTrue("border should be red, was ${Integer.toHexString(border)}", Color.red(border) > 200 && Color.green(border) < 60)
    }

    @Test fun svgFrameRendersSafely() = runBlocking {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" width="100" height="100">
            <script>alert('x')</script>
            <image href="https://example.com/remote.png" x="0" y="0" width="10" height="10"/>
            <rect x="0" y="0" width="100" height="100" fill="none" stroke="#0000FF" stroke-width="16"/></svg>"""
        val f = File(env.context.cacheDir, "frame.svg").apply { writeText(svg) }
        val asset = store.import(Uri.fromFile(f), "SVG")
        assertEquals("image/svg+xml", asset.mimeType)
        val res = FrameResources(store.load(asset))
        val doc = FrameDocument(frameKey = "custom:${asset.id}")
        val out = FrameCompositor.renderToBitmap(doc, Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }, emptyMap(), res)
        val edge = out.getPixel(out.width / 2, 10)
        assertTrue("edge should be blue, was ${Integer.toHexString(edge)}", Color.blue(edge) > 200 && Color.green(edge) < 80)
        assertEquals(Color.GREEN, out.getPixel(out.width / 2, out.height / 2))
    }

    @Test fun rejectsUnsupportedFormats() = runBlocking {
        val f = File(env.context.cacheDir, "notes.txt").apply { writeText("hello") }
        val r = runCatching { store.import(Uri.fromFile(f), "x") }
        assertTrue(r.isFailure)
    }

    @Test fun customFrameManagement() = runBlocking {
        val a = store.import(Uri.fromFile(pngFrame()), "Mine")
        store.rename(a, "Renamed")
        val d = store.duplicate(env.db.frameAssets().get(a.id)!!)
        assertEquals(2, env.db.frameAssets().all().size)
        assertTrue(env.library.file(d.filePath).exists() && d.filePath != a.filePath)
        store.delete(d)
        assertEquals(listOf("Renamed"), env.db.frameAssets().all().map { it.name })
    }

    @Test fun fieldResolverNeverInventsLocation() {
        val m = FieldResolver.resolve(FrameDocument(), AppSettings(profileOrganization = "Org"), null, PhotoMeta(1_764_201_600_000L))
        assertFalse(m.containsKey(DynamicField.LATITUDE)); assertFalse(m.containsKey(DynamicField.LONGITUDE)); assertFalse(m.containsKey(DynamicField.LOCATION))
        assertEquals("Org", m[DynamicField.ORGANIZATION])
        val withLoc = FieldResolver.resolve(FrameDocument(), AppSettings(), null, PhotoMeta(0L, 18.5, 73.8))
        assertEquals("18.500000°", withLoc[DynamicField.LATITUDE])
        val typed = FieldResolver.resolve(FrameDocument(values = FieldValues(organization = "Typed")), AppSettings(profileOrganization = "Org"), null, PhotoMeta(0L))
        assertEquals("Typed", typed[DynamicField.ORGANIZATION])
    }

    @Test fun watermarkAndLogoLayersDraw() {
        val doc = FrameDocument(frameKey = "none", watermark = WatermarkConfig(WatermarkMode.TEXT, "CONFIDENTIAL", opacity = 1f, color = 0xFFFF0000, tiled = true),
            logo = LogoConfig(enabled = true, anchor = Anchor.TOP_LEFT))
        val logo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val photo = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val out = FrameCompositor.renderToBitmap(doc, photo, emptyMap(), FrameResources(logo = logo), 1000)
        val lb = FrameCompositor.logoBounds(1080f, 1080f, logo, doc.logo)
        assertEquals(Color.BLUE, out.getPixel(lb.centerX().toInt(), lb.centerY().toInt()))
        var red = 0
        for (y in 0 until out.height step 7) for (x in 0 until out.width step 7) { val p = out.getPixel(x, y); if (Color.red(p) > 200 && Color.green(p) < 80) red++ }
        assertTrue("tiled watermark pixels: $red", red > 100)
    }

    @Test fun renderNeverPaintsOutsideItsBounds() {
        // Regression: frame backgrounds used drawColor(), which filled the whole canvas clip.
        val big = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val c = Canvas(big)
        c.translate(100f, 100f)
        for (f in BuiltInFrames.all) FrameCompositor.render(c, 300, 400, FrameDocument(frameKey = "builtin:${f.key}"), null, values, FrameResources())
        assertEquals(Color.MAGENTA, big.getPixel(50, 50))
        assertEquals(Color.MAGENTA, big.getPixel(500, 300))
        assertEquals(Color.MAGENTA, big.getPixel(200, 700))
    }

    @Test fun templateSerializationRoundTrip() {
        val doc = FrameDocument(frameKey = "builtin:cert_gold", aspect = AspectChoice.LANDSCAPE_4_3, values = FieldValues(event = "Expo"), photoTransform = LayerTransform(0.1f, -0.2f, 1.5f, 12f))
        val json = com.geoproof.pro.core.AppJson.encodeToString(FrameDocument.serializer(), doc)
        assertEquals(doc, com.geoproof.pro.core.AppJson.decodeFromString(FrameDocument.serializer(), json))
    }

    @Suppress("unused") private fun near(a: Float, b: Float) = abs(a - b) < 1f
}
