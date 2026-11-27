package com.geoproof.pro.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.BuildConfig
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.storage.StorageStats
import com.geoproof.pro.ui.components.ConfirmDialog
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.InfoCard
import com.geoproof.pro.ui.components.LabeledValue
import com.geoproof.pro.ui.components.PermissionCard
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.components.openAppSettings
import com.geoproof.pro.ui.components.rememberPermissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DataViewModel(val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val stats = MutableStateFlow<StorageStats?>(null)

    fun backup(uri: android.net.Uri, media: Boolean) = viewModelScope.launch {
        busy.value = "Creating backup…"
        runCatching { c.backup.createBackup(uri, media) { busy.value = "Backing up: $it" } }
            .onSuccess { message.value = "Backup saved" }.onFailure { message.value = "Backup failed: ${it.message}" }
        busy.value = null
    }

    fun restore(uri: android.net.Uri, restoreSettings: Boolean) = viewModelScope.launch {
        busy.value = "Restoring…"
        runCatching { c.backup.restore(uri, restoreSettings) }
            .onSuccess { r -> message.value = "Restored ${r.projects} project(s), ${r.stampTemplates + r.frameTemplates} template(s), ${r.frames} frame(s), ${r.media} file(s)" + if (r.settingsRestored) " and settings" else "" }
            .onFailure { message.value = "Restore failed: ${it.message}" }
        busy.value = null
    }

    fun refresh() = viewModelScope.launch { stats.value = c.library.stats() }
    fun clearCache() = viewModelScope.launch { c.library.clearCache(); refresh(); message.value = "Cache cleared" }
    fun clearOriginals() = viewModelScope.launch { val n = c.library.clearOriginals(); refresh(); message.value = "Removed $n preserved original(s)" }
    fun emptyBin() = viewModelScope.launch {
        val bin = c.db.media().binOlderThan(Long.MAX_VALUE)
        c.library.deleteForever(bin, false); refresh(); message.value = "Recycle bin emptied (${bin.size})"
    }
}

@Composable
private fun Snack(vm: DataViewModel, host: SnackbarHostState) {
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
}

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val vm = appViewModel { DataViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    Snack(vm, host)
    var includeMedia by remember { mutableStateOf(false) }
    var restoreSettings by remember { mutableStateOf(true) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let { u -> vm.backup(u, includeMedia) } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> vm.restore(u, restoreSettings) } }
    Scaffold(topBar = { GpTopBar("Backup & restore", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard {
                Text("Local backup", style = MaterialTheme.typography.titleMedium)
                Text("Creates a ZIP file in a location you choose (device storage, SD card or a cloud folder you pick). Nothing is uploaded by GeoProof.", style = MaterialTheme.typography.bodySmall)
                LabeledValue("Last backup", settings?.lastBackupAt?.let { Formatters.date(it, DateFormatChoice.D_MMM_YYYY) + " " + Formatters.time(it, true, false) } ?: "Never")
            }
            SettingSwitch("Include photos & documents", "Can make the backup very large", includeMedia) { includeMedia = it }
            Button(onClick = { create.launch("GeoProofPro_backup_${System.currentTimeMillis() / 1000}.zip") }, modifier = Modifier.fillMaxWidth()) { Text("Create backup") }
            SectionHeader("Restore", Modifier.padding(start = 0.dp))
            Text("Restoring adds projects, templates, frames and media from the backup to what is already on this device.", style = MaterialTheme.typography.bodySmall)
            SettingSwitch("Also restore settings", checked = restoreSettings) { restoreSettings = it }
            OutlinedButton(onClick = { open.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) { Text("Restore from backup…") }
        }
    }
    busy?.let { ProgressDialog(it, null) }
}

@Composable
fun StorageScreen(onBack: () -> Unit) {
    val vm = appViewModel { DataViewModel(it) }
    val stats by vm.stats.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    Snack(vm, host)
    var confirmOriginals by remember { mutableStateOf(false) }
    var confirmBin by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh() }
    Scaffold(topBar = { GpTopBar("Storage", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard {
                val s = stats
                if (s == null) Text("Calculating…") else {
                    LabeledValue("Photos & documents", Formatters.fileSize(s.media))
                    LabeledValue("Preserved originals", Formatters.fileSize(s.originals))
                    LabeledValue("Thumbnails", Formatters.fileSize(s.thumbs))
                    LabeledValue("Frames & logos", Formatters.fileSize(s.frames))
                    LabeledValue("Temporary work files", Formatters.fileSize(s.work))
                    LabeledValue("Cache", Formatters.fileSize(s.cache))
                    LabeledValue("Total", Formatters.fileSize(s.total))
                    LabeledValue("Free on device", Formatters.fileSize(vm.c.library.freeSpaceBytes()))
                }
            }
            OutlinedButton(onClick = vm::clearCache, modifier = Modifier.fillMaxWidth()) { Text("Clear cache (map tiles, share copies)") }
            OutlinedButton(onClick = { confirmBin = true }, modifier = Modifier.fillMaxWidth()) { Text("Empty recycle bin") }
            OutlinedButton(onClick = { confirmOriginals = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete preserved originals") }
        }
    }
    if (confirmOriginals) ConfirmDialog("Delete originals?", "Unstamped / unframed originals will be removed. Edited photos are kept.", "Delete", true, { confirmOriginals = false }) { vm.clearOriginals() }
    if (confirmBin) ConfirmDialog("Empty recycle bin?", "Items in the recycle bin will be permanently deleted.", "Empty", true, { confirmBin = false }) { vm.emptyBin() }
}

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cam = rememberPermissions(Manifest.permission.CAMERA)
    val loc = rememberPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val fine = rememberPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
    Scaffold(topBar = { GpTopBar("Permissions", onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (cam.granted) InfoCard { Text("Camera: allowed", style = MaterialTheme.typography.titleMedium); Text("Used only while the camera or scanner screen is open.", style = MaterialTheme.typography.bodySmall) }
            else PermissionCard(Icons.Filled.CameraAlt, "Camera", "Needed to take photos and scan documents. Not used in the background.", cam)
            if (loc.granted) InfoCard {
                Text("Location: allowed" + if (!fine.granted) " (approximate only)" else " (precise)", style = MaterialTheme.typography.titleMedium)
                Text("Used only in GPS / Frame camera while the screen is visible. Never in the background, never uploaded by GeoProof.", style = MaterialTheme.typography.bodySmall)
                if (!fine.granted) { Spacer(Modifier.height(8.dp)); Button(onClick = fine.request) { Text("Allow precise location") } }
            } else PermissionCard(Icons.Filled.LocationOn, "Location", "Needed for GPS stamps and geotags. Without it, photos are saved without location — GeoProof never estimates a location.", loc)
            InfoCard {
                Text("Storage", style = MaterialTheme.typography.titleMedium)
                Text("No storage permission is required. GeoProof uses Android's photo picker and file picker for imports, and scoped storage for saving copies to Pictures and Download.", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { context.openAppSettings() }, modifier = Modifier.fillMaxWidth()) { Text("Open system app settings") }
        }
    }
}

@Composable
fun HelpScreen(onBack: () -> Unit) {
    Scaffold(topBar = { GpTopBar("Help & about", onBack, subtitle = "GeoProof Pro ${BuildConfig.VERSION_NAME}") }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HelpCard("Camera", "Normal mode takes plain photos. GPS mode adds a visible stamp and/or EXIF location from your device's real GPS fix — tap the GPS chip to see accuracy and satellites. " +
                "If there is no current fix you can wait, capture without location, or explicitly use the last reported fix. Frame mode shows the selected frame over the live preview; the saved photo matches the preview.")
            HelpCard("GPS stamp", "Settings → Default GPS stamp (or the Stamp chip in the camera) lets you choose one of 8 styles and every field, colour, font, position and logo. Save combinations as templates.")
            HelpCard("Scanner", "Choose a mode (document, ID card, receipt…), capture or import pages. Edges are detected automatically; drag corners to adjust. Apply filters, rotate, straighten and remove shadows. " +
                "Unfinished scans are autosaved and can be resumed. Export PDF (searchable with OCR, optional password), JPG, PNG or TXT.")
            HelpCard("Frames", "25 built-in frames across 12 categories, plus your own PNG/WebP/JPG/SVG frames. The editor supports drag/pinch/rotate on photo, frame, text, logo and watermark layers with undo/redo. " +
                "Save templates and apply them to many photos at once with Batch apply (export as ZIP).")
            HelpCard("Gallery & projects", "Everything you create is stored privately in the app and, if enabled, copied to Pictures/GeoProof Pro or Download/GeoProof Pro. " +
                "Long-press to select several items. Deleted items go to the recycle bin. Projects are optional and can set a default stamp, frame and logo.")
            HelpCard("Privacy", "No account, no ads, no analytics. Location is used only in the foreground. Address lookup and online maps are off by default because they send coordinates to online services. " +
                "Use Share → Remove location to strip GPS metadata from shared copies.")
            HelpCard("Open-source licences", "AndroidX & Jetpack Compose, CameraX, Room, DataStore, ExifInterface (Apache 2.0) · Kotlin & kotlinx (Apache 2.0) · Coil (Apache 2.0) · " +
                "AndroidSVG (Apache 2.0) · PdfBox-Android (Apache 2.0) · Google ML Kit Text Recognition (ML Kit Terms of Service) · Map data © OpenStreetMap contributors (ODbL), only when online maps are enabled.")
        }
    }
}

@Composable
private fun HelpCard(title: String, body: String) {
    InfoCard { Text(title, style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(4.dp)); Text(body, style = MaterialTheme.typography.bodyMedium) }
}
