package com.geoproof.pro.data.settings

import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.NamingRule
import com.geoproof.pro.ocr.OcrScript
import com.geoproof.pro.pdf.PageSizeChoice
import com.geoproof.pro.pdf.PdfQuality
import com.geoproof.pro.scanner.ScanFilter
import com.geoproof.pro.stamp.StampConfig
import kotlinx.serialization.Serializable

@Serializable enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }

@Serializable enum class StartScreen(val label: String) { HOME("Home"), CAMERA("Camera"), SCANNER("Scanner") }

@Serializable enum class CameraMode(val label: String) { NORMAL("Normal"), GPS("GPS"), FRAME("Frame") }

@Serializable
enum class ResolutionChoice(val label: String, val longSide: Int) {
    MAX("Maximum available", Int.MAX_VALUE),
    HIGH("High (≈12 MP)", 4032),
    MEDIUM("Medium (≈8 MP)", 3264),
    STANDARD("Standard (≈5 MP)", 2592),
    LOW("Low (≈2 MP)", 1600),
}

@Serializable enum class CaptureAspect(val label: String, val ratio: Float) { RATIO_4_3("4:3", 4f / 3f), RATIO_16_9("16:9", 16f / 9f) }

@Serializable enum class FlashChoice(val label: String) { OFF("Off"), AUTO("Auto"), ON("On"), TORCH("Torch") }

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val startScreen: StartScreen = StartScreen.HOME,
    // Camera
    val defaultCameraMode: CameraMode = CameraMode.NORMAL,
    val resolution: ResolutionChoice = ResolutionChoice.HIGH,
    val captureAspect: CaptureAspect = CaptureAspect.RATIO_4_3,
    val jpegQuality: Int = 92,
    val maximizeQuality: Boolean = true,
    val gridLines: Boolean = false,
    val shutterSound: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val timerSeconds: Int = 0,
    val flash: FlashChoice = FlashChoice.OFF,
    // GPS & stamp
    val visibleStamp: Boolean = true,
    val exifGps: Boolean = true,
    val stampConfig: StampConfig = StampConfig(),
    val stampRemarks: String = "",
    val addressLookup: Boolean = false,
    val onlineMaps: Boolean = false,
    val mapTileUrl: String = DEFAULT_TILE_URL,
    // Frames
    val activeFrameKey: String = "builtin:corporate_navy",
    // Scanner & PDF
    val defaultScanFilter: ScanFilter = ScanFilter.DOCUMENT_CLEAN,
    val scanAutoCapture: Boolean = false,
    val defaultPdfQuality: PdfQuality = PdfQuality.MEDIUM,
    val defaultPageSize: PageSizeChoice = PageSizeChoice.A4,
    val ocrScript: OcrScript = OcrScript.LATIN,
    // Formats
    val dateFormat: DateFormatChoice = DateFormatChoice.DD_MM_YYYY,
    val use24h: Boolean = true,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DECIMAL,
    // Files
    val naming: NamingRule = NamingRule(),
    val sequenceCounter: Int = 1,
    val referencePrefix: String = "GP",
    val referenceCounter: Int = 1,
    val keepOriginals: Boolean = true,
    val saveToDeviceGallery: Boolean = true,
    val stripLocationOnShare: Boolean = false,
    val recycleRetentionDays: Int = 30,
    val galleryGrid: Boolean = true,
    // Profile / branding defaults
    val profileOrganization: String = "",
    val profileDepartment: String = "",
    val profileUserName: String = "",
    val profileLogoPath: String? = null,
    val activeProjectId: Long? = null,
    // Misc
    val onboardingDone: Boolean = false,
    val lastBackupAt: Long? = null,
) {
    companion object {
        const val DEFAULT_TILE_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        val RETENTION_CHOICES = listOf(0, 7, 15, 30, 60, 90)
    }
}
