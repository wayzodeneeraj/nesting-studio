package com.geoproof.pro.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.geoproof.pro.GeoProofApp
import com.geoproof.pro.TestImages
import com.geoproof.pro.container
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.settings.ThemeMode
import com.geoproof.pro.ui.camera.CameraScreen
import com.geoproof.pro.ui.frames.FrameEditorScreen
import com.geoproof.pro.ui.frames.FramesScreen
import com.geoproof.pro.ui.gallery.GalleryCategory
import com.geoproof.pro.ui.gallery.GalleryScreen
import com.geoproof.pro.ui.home.HomeScreen
import com.geoproof.pro.ui.pdf.PdfToolsScreen
import com.geoproof.pro.ui.settings.SettingsScreen
import com.geoproof.pro.ui.stamp.StampEditorScreen
import com.geoproof.pro.ui.theme.GeoProofTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders real screens with real ViewModels (Robolectric, native graphics) and
 * saves screenshots to app/build/screenshots for visual review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = GeoProofApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
class UiScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Draw the activity's view tree into a bitmap (software rendering under Robolectric). */
    private fun shot(name: String) {
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(theme: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) = rule.setContent { GeoProofTheme(theme, content) }

    private fun seedLibrary() = runBlocking {
        val lib = rule.activity.container.library
        listOf(MediaType.GPS_PHOTO, MediaType.FRAMED_PHOTO, MediaType.PHOTO, MediaType.SCAN).forEachIndexed { i, t ->
            val f = lib.newFile(lib.mediaDir, "jpg")
            TestImages.writeJpeg(TestImages.photo(800, 600, android.graphics.Color.rgb(40 + i * 40, 120, 160 - i * 30)), f)
            lib.register(MediaEntity(type = t, displayName = "Sample ${i + 1}", fileName = lib.rel(f), mimeType = "image/jpeg", sizeBytes = 0,
                createdAt = System.currentTimeMillis() - i * 60_000L, modifiedAt = 0, latitude = if (t == MediaType.GPS_PHOTO) 18.52 else null, longitude = if (t == MediaType.GPS_PHOTO) 73.85 else null), exportToGallery = false)
        }
    }

    @Test fun homeShowsFourPrimaryDestinationsAndModes() {
        seedLibrary()
        show { HomeScreen({}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
        listOf("Camera", "Scanner", "Frames", "Gallery", "Normal", "GPS", "Frame", "Projects", "Templates", "Help").forEach { rule.onNodeWithText(it, useUnmergedTree = true).assertExists() }
        rule.waitUntil(5000) { runCatching { rule.onNodeWithText("Recent").assertExists() }.isSuccess }
        shot("01_home")
    }

    @Test fun homeDarkTheme() {
        show(ThemeMode.DARK) { HomeScreen({}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
        rule.onNodeWithText("Capture now").assertExists()
        shot("02_home_dark")
    }

    @Test fun cameraWithoutPermissionShowsExplanationAndFallback() {
        show(ThemeMode.DARK) { CameraScreen(CameraMode.GPS, {}, {}, {}, {}, {}) }
        rule.onNodeWithText("Camera access needed").assertExists()
        rule.onNodeWithText("Import from gallery instead").assertExists()
        shot("03_camera_permission_denied")
    }

    @Test fun stampEditorShowsStylesAndSampleNotice() {
        show { StampEditorScreen(onBack = {}) }
        rule.onNodeWithText("Engineering site inspection").assertExists()
        rule.onNodeWithText("Preview uses sample values", substring = true).assertExists()
        shot("04_stamp_editor")
        rule.onNodeWithText("Map style").performClick()
        rule.waitForIdle()
        shot("05_stamp_editor_map_style")
    }

    @Test fun framesLibraryShowsBuiltInFrames() {
        show { FramesScreen({ _, _, _ -> }, {}, {}, { _, _ -> }) }
        rule.onNodeWithText("Corporate Banner").assertExists()
        rule.onNodeWithText("Frame a photo", useUnmergedTree = true).assertExists()
        shot("06_frames_library")
    }

    @Test fun frameEditorWithSamplePhoto() {
        show { FrameEditorScreen(-1, -1, "builtin:ind_inspection", null, {}, {}) }
        rule.waitUntil(5000) { runCatching { rule.onNodeWithText("Sample photo", substring = true).assertExists() }.isSuccess }
        shot("07_frame_editor")
    }

    @Test fun galleryListsItems() {
        seedLibrary()
        show { GalleryScreen(GalleryCategory.ALL, null, { _, _ -> }, {}, {}, {}) }
        rule.waitUntil(5000) { runCatching { rule.onNodeWithText("4 item(s)").assertExists() }.isSuccess }
        rule.onNodeWithText("GPS photos").assertExists()
        repeat(10) { Thread.sleep(100); rule.mainClock.advanceTimeBy(100); rule.waitForIdle() } // let Coil finish loading thumbnails
        shot("08_gallery")
    }

    @Test fun settingsShowsPrivacyAndGeotagControls() {
        show { SettingsScreen(null, {}, {}, {}, {}, {}, {}) }
        rule.onNodeWithText("GPS in EXIF metadata").assertExists()
        rule.onNodeWithText("Visible GPS stamp").assertExists()
        shot("09_settings")
    }

    @Test fun pdfToolsScreen() {
        show { PdfToolsScreen(onBack = {}) }
        rule.onNodeWithText("Add from device").assertExists()
        shot("10_pdf_tools")
    }
}
