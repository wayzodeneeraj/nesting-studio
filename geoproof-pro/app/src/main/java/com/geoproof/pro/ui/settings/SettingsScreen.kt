package com.geoproof.pro.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.settings.ResolutionChoice
import com.geoproof.pro.data.settings.StartScreen
import com.geoproof.pro.data.settings.ThemeMode
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.ocr.OcrScript
import com.geoproof.pro.pdf.PageSizeChoice
import com.geoproof.pro.pdf.PdfQuality
import com.geoproof.pro.scanner.ScanFilter
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.SettingItem
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class SettingsViewModel(val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val frameTemplates = c.db.frameTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun update(t: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(t) }
    suspend fun saveLogo(uri: Uri) = c.library.saveLogo(uri)
}

private sealed interface SettingsDialog {
    data class Text(val title: String, val value: String, val apply: (AppSettings, String) -> AppSettings) : SettingsDialog
    data class Choice<T>(val title: String, val options: List<T>, val selected: T, val label: (T) -> String, val apply: (AppSettings, T) -> AppSettings) : SettingsDialog
}

@Composable
fun SettingsScreen(onBack: (() -> Unit)?, onStamp: () -> Unit, onBackup: () -> Unit, onStorage: () -> Unit, onPermissions: () -> Unit, onHelp: () -> Unit, onRecycleBin: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it) }
    val st by vm.settings.collectAsStateWithLifecycle()
    val templates by vm.frameTemplates.collectAsStateWithLifecycle()
    val s = st ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> u?.let { scope.launch { val p = vm.saveLogo(it); vm.update { x -> x.copy(profileLogoPath = p) } } } }
    fun text(title: String, value: String, apply: (AppSettings, String) -> AppSettings) { dialog = SettingsDialog.Text(title, value, apply) }
    fun <T> choice(title: String, options: List<T>, selected: T, label: (T) -> String, apply: (AppSettings, T) -> AppSettings) { dialog = SettingsDialog.Choice(title, options, selected, label, apply) }
    val frameOptions = templates.map { "template:${it.id}" to "Template: ${it.name}" } + BuiltInFrames.all.map { "builtin:${it.key}" to it.name }

    Scaffold(topBar = { GpTopBar("Settings", onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            SectionHeader("Profile & branding (defaults for stamps and frames)")
            SettingItem("Organization name", value = s.profileOrganization.ifBlank { "Not set" }, icon = Icons.Filled.Business) { text("Organization name", s.profileOrganization) { a, v -> a.copy(profileOrganization = v.trim()) } }
            SettingItem("Department", value = s.profileDepartment.ifBlank { "Not set" }, icon = Icons.Filled.Folder) { text("Department", s.profileDepartment) { a, v -> a.copy(profileDepartment = v.trim()) } }
            SettingItem("Your name", value = s.profileUserName.ifBlank { "Not set" }, icon = Icons.Filled.Badge) { text("Your name", s.profileUserName) { a, v -> a.copy(profileUserName = v.trim()) } }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                s.profileLogoPath?.let { FileThumb(File(it), Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Fit); Spacer(Modifier.width(12.dp)) }
                OutlinedButton(onClick = { pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (s.profileLogoPath == null) "Add organization logo" else "Change logo") }
                if (s.profileLogoPath != null) TextButton(onClick = { vm.update { it.copy(profileLogoPath = null) } }) { Text("Remove") }
            }

            SectionHeader("Camera")
            SettingItem("Default camera mode", value = s.defaultCameraMode.label, icon = Icons.Filled.CameraAlt) { choice("Default camera mode", CameraMode.entries, s.defaultCameraMode, { it.label }) { a, v -> a.copy(defaultCameraMode = v) } }
            SettingItem("Open app on", value = s.startScreen.label) { choice("Open app on", StartScreen.entries, s.startScreen, { it.label }) { a, v -> a.copy(startScreen = v) } }
            SettingItem("Default image quality", value = "${s.resolution.label}, JPEG ${s.jpegQuality}") { choice("Resolution", ResolutionChoice.entries, s.resolution, { it.label }) { a, v -> a.copy(resolution = v) } }
            SettingItem("JPEG quality", value = "${s.jpegQuality}") { choice("JPEG quality", listOf(70, 80, 85, 90, 92, 95, 100), s.jpegQuality, { "$it" }) { a, v -> a.copy(jpegQuality = v) } }
            SettingSwitch("Shutter sound", "May be enforced by Android in some regions", s.shutterSound) { v -> vm.update { it.copy(shutterSound = v) } }
            SettingSwitch("Grid lines", checked = s.gridLines) { v -> vm.update { it.copy(gridLines = v) } }

            SectionHeader("GPS stamp & location")
            SettingItem("Default GPS stamp", "Style, fields, colours, logo, templates", icon = Icons.Filled.Tune, value = s.stampConfig.style.label, onClick = onStamp)
            SettingSwitch("Visible GPS stamp", "Draw stamp on GPS-mode photos", s.visibleStamp, icon = Icons.Filled.LocationOn) { v -> vm.update { it.copy(visibleStamp = v) } }
            SettingSwitch("GPS in EXIF metadata", "Off = saved photos contain no GPS metadata", s.exifGps) { v -> vm.update { it.copy(exifGps = v) } }
            SettingSwitch("Address lookup", "Uses the device geocoder over the internet; sends coordinates to that service", s.addressLookup) { v -> vm.update { it.copy(addressLookup = v) } }
            SettingSwitch("Online map thumbnails", "Downloads OpenStreetMap tiles for your location (reveals approximate location to the tile server)", s.onlineMaps, icon = Icons.Filled.Map) { v -> vm.update { it.copy(onlineMaps = v) } }
            if (s.onlineMaps) SettingItem("Map tile server", value = Uri.parse(s.mapTileUrl.replace("{z}/{x}/{y}", "z/x/y")).host ?: "Custom") {
                text("Tile URL template ({z}/{x}/{y})", s.mapTileUrl) { a, v -> a.copy(mapTileUrl = v.trim().takeIf { it.startsWith("https://") && it.contains("{z}") } ?: AppSettings.DEFAULT_TILE_URL) }
            }

            SectionHeader("Formats")
            SettingItem("Date format", value = s.dateFormat.label, icon = Icons.Filled.DateRange) { choice("Date format", DateFormatChoice.entries, s.dateFormat, { "${it.label}  (${it.pattern})" }) { a, v -> a.copy(dateFormat = v) } }
            SettingSwitch("24-hour time", checked = s.use24h) { v -> vm.update { it.copy(use24h = v) } }
            SettingItem("Coordinate format", value = if (s.coordinateFormat == CoordinateFormat.DMS) "DMS" else "Decimal") { choice("Coordinate format", CoordinateFormat.entries, s.coordinateFormat, { it.label }) { a, v -> a.copy(coordinateFormat = v) } }

            SectionHeader("Frames")
            SettingItem("Default photo frame", value = frameOptions.firstOrNull { it.first == s.activeFrameKey }?.second ?: "Custom frame", icon = Icons.Filled.FilterFrames) {
                choice("Default photo frame", frameOptions, frameOptions.firstOrNull { it.first == s.activeFrameKey } ?: frameOptions.first(), { it.second }) { a, v -> a.copy(activeFrameKey = v.first) }
            }

            SectionHeader("Scanner & PDF")
            SettingItem("Default scanner filter", value = s.defaultScanFilter.label, icon = Icons.Filled.DocumentScanner) { choice("Default scanner filter", ScanFilter.entries, s.defaultScanFilter, { it.label }) { a, v -> a.copy(defaultScanFilter = v) } }
            SettingSwitch("Auto-capture documents", "Capture automatically when the outline is stable", s.scanAutoCapture) { v -> vm.update { it.copy(scanAutoCapture = v) } }
            SettingItem("Default PDF quality", value = s.defaultPdfQuality.label, icon = Icons.Filled.PictureAsPdf) { choice("PDF quality", PdfQuality.entries, s.defaultPdfQuality, { it.label }) { a, v -> a.copy(defaultPdfQuality = v) } }
            SettingItem("Default page size", value = s.defaultPageSize.label) { choice("Page size", PageSizeChoice.entries.filter { it != PageSizeChoice.CUSTOM }, s.defaultPageSize, { it.label }) { a, v -> a.copy(defaultPageSize = v) } }
            SettingItem("OCR script", value = s.ocrScript.label, icon = Icons.Filled.TextFields) { choice("OCR script", OcrScript.entries, s.ocrScript, { "${it.label} — ${it.languages}" }) { a, v -> a.copy(ocrScript = v) } }

            SectionHeader("Files & naming")
            val example = FileNamer.build(s.naming, System.currentTimeMillis(), s.sequenceCounter, "Project", "City")
            SettingItem("File name prefix", "Example: $example", value = s.naming.prefix.ifBlank { "None" }) { text("File name prefix", s.naming.prefix) { a, v -> a.copy(naming = a.naming.copy(prefix = FileNamer.sanitize(v))) } }
            SettingSwitch("Include date & time", checked = s.naming.includeDateTime) { v -> vm.update { it.copy(naming = it.naming.copy(includeDateTime = v)) } }
            SettingSwitch("Include project name", checked = s.naming.includeProject) { v -> vm.update { it.copy(naming = it.naming.copy(includeProject = v)) } }
            SettingSwitch("Include sequential number", checked = s.naming.includeSequence) { v -> vm.update { it.copy(naming = it.naming.copy(includeSequence = v)) } }
            SettingSwitch("Include location (city)", "Only when address lookup provided a city", s.naming.includeLocation) { v -> vm.update { it.copy(naming = it.naming.copy(includeLocation = v)) } }
            SettingItem("Reference number prefix", value = s.referencePrefix) { text("Reference prefix", s.referencePrefix) { a, v -> a.copy(referencePrefix = FileNamer.sanitize(v).ifBlank { "GP" }) } }
            SettingSwitch("Keep unmodified originals", "Store the original capture next to stamped / framed photos", s.keepOriginals, icon = Icons.Filled.Image) { v -> vm.update { it.copy(keepOriginals = v) } }
            SettingSwitch("Save copies to device gallery", "Pictures/GeoProof Pro and Download/GeoProof Pro", s.saveToDeviceGallery) { v -> vm.update { it.copy(saveToDeviceGallery = v) } }
            SettingItem("Recycle bin retention", value = if (s.recycleRetentionDays == 0) "Keep until emptied" else "${s.recycleRetentionDays} days") {
                choice("Recycle bin retention", AppSettings.RETENTION_CHOICES, s.recycleRetentionDays, { if (it == 0) "Keep until emptied" else "$it days" }) { a, v -> a.copy(recycleRetentionDays = v) }
            }
            SettingItem("Open recycle bin", onClick = onRecycleBin)

            SectionHeader("Privacy")
            SettingSwitch("Remove location when sharing", "Default for the share dialog", s.stripLocationOnShare, icon = Icons.Filled.Lock) { v -> vm.update { it.copy(stripLocationOnShare = v) } }
            Text("GeoProof Pro has no account, no ads and no analytics. Photos, documents and locations stay on this device unless you share or export them. " +
                "On-device text recognition uses Google ML Kit, which may send anonymous usage/performance metrics to Google (never images or text).",
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingItem("App permissions", "Camera, location — status and explanations", icon = Icons.Filled.Security, onClick = onPermissions)

            SectionHeader("Appearance & language")
            SettingItem("Theme", value = s.themeMode.label, icon = Icons.Filled.DarkMode) { choice("Theme", ThemeMode.entries, s.themeMode, { it.label }) { a, v -> a.copy(themeMode = v) } }
            SettingItem("Language", "The interface is currently available in English. OCR supports Latin and Devanagari scripts.", icon = Icons.Filled.Language, value = "English") {
                if (Build.VERSION.SDK_INT >= 33) runCatching { context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
            }

            SectionHeader("Data")
            SettingItem("Backup & restore", "Projects, templates, frames, settings (optionally media)", icon = Icons.Filled.Backup, onClick = onBackup)
            SettingItem("Storage management", icon = Icons.Filled.Storage, onClick = onStorage)
            SettingItem("Help, user guide & licences", icon = Icons.Filled.Help, onClick = onHelp)
            Spacer(Modifier.height(32.dp))
        }
    }
    when (val d = dialog) {
        is SettingsDialog.Text -> TextInputDialog(d.title, d.value, onDismiss = { dialog = null }) { v -> vm.update { d.apply(it, v) } }
        is SettingsDialog.Choice<*> -> {
            @Suppress("UNCHECKED_CAST") val cd = d as SettingsDialog.Choice<Any?>
            ChoiceDialog(cd.title, cd.options, cd.selected, cd.label, { dialog = null }) { v -> vm.update { cd.apply(it, v) } }
        }
        null -> Unit
    }
}
