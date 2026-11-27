package com.geoproof.pro.ui.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.LocationDisabled
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.FrameAssetEntity
import com.geoproof.pro.data.db.FrameTemplateEntity
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.settings.CaptureAspect
import com.geoproof.pro.data.settings.ResolutionChoice
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.location.AddressInfo
import com.geoproof.pro.location.LocationState
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.LabeledValue
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.SettingItem
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.SliderRow
import com.geoproof.pro.ui.components.openLocationSettings
import com.geoproof.pro.ui.frames.FramePreview
import com.geoproof.pro.ui.theme.GpColors

data class GpsChipInfo(val text: String, val color: Color, val icon: androidx.compose.ui.graphics.vector.ImageVector)

fun gpsChip(state: LocationState, permitted: Boolean): GpsChipInfo = when {
    !permitted -> GpsChipInfo("Location not allowed", Color(0xFFE57373), Icons.Filled.LocationDisabled)
    state is LocationState.ProviderDisabled -> GpsChipInfo("Location off", Color(0xFFE57373), Icons.Filled.GpsOff)
    state is LocationState.Fixed && state.isCurrent -> GpsChipInfo(
        buildString {
            append(state.fix.accuracyM?.let { Formatters.accuracy(it) } ?: "Fix")
            if (state.satellitesUsed > 0) append(" · ${state.satellitesUsed} sat")
            if (state.approximateOnly) append(" · approx.")
        }, GpColors.Success, Icons.Filled.GpsFixed)
    state is LocationState.Fixed -> GpsChipInfo("Weak fix ${state.fix.accuracyM?.let { Formatters.accuracy(it) } ?: ""}", GpColors.Warning, Icons.Filled.GpsNotFixed)
    state is LocationState.Searching -> GpsChipInfo("Searching… ${state.satellitesUsed}/${state.satellitesVisible} sat", GpColors.Warning, Icons.Filled.GpsNotFixed)
    else -> GpsChipInfo("GPS idle", Color.Gray, Icons.Filled.GpsNotFixed)
}

@Composable
fun GpsChip(info: GpsChipInfo, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).border(1.dp, info.color.copy(alpha = 0.8f), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(info.icon, null, tint = info.color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(info.text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun GpsDetailsSheet(
    state: LocationState, permitted: Boolean, address: AddressInfo?, addressStatus: String?, heading: Float?, settings: AppSettings,
    onRequestPermission: () -> Unit, onEnableAddress: (Boolean) -> Unit, onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text("GPS status", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text("Values below come directly from your device's location services. GeoProof never estimates or invents coordinates.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            when {
                !permitted -> { Text("Location permission is not granted. Photos will be captured without location."); Spacer(Modifier.height(8.dp)); Button(onClick = onRequestPermission) { Text("Allow location") } }
                state is LocationState.ProviderDisabled -> { Text("Device location is switched off."); Spacer(Modifier.height(8.dp)); Button(onClick = { context.openLocationSettings() }) { Text("Open location settings") } }
                else -> {
                    val fix = (state as? LocationState.Fixed)?.fix ?: (state as? LocationState.Searching)?.lastKnown
                    val status = when (state) {
                        is LocationState.Fixed -> if (state.isCurrent) "Current fix" else "Fix too old or inaccurate for stamping"
                        is LocationState.Searching -> "Searching for satellites (${state.satellitesUsed} used / ${state.satellitesVisible} visible)"
                        else -> "Idle"
                    }
                    LabeledValue("Status", status)
                    if (fix != null) {
                        LabeledValue("Latitude", Formatters.latitude(fix.latitude, settings.coordinateFormat))
                        LabeledValue("Longitude", Formatters.longitude(fix.longitude, settings.coordinateFormat))
                        LabeledValue("Accuracy", fix.accuracyM?.let { Formatters.accuracy(it) } ?: "Not reported")
                        LabeledValue("Altitude", fix.altitudeM?.let { Formatters.altitude(it) } ?: "Not available")
                        LabeledValue("Provider", fix.provider.uppercase())
                        LabeledValue("Fix time", Formatters.time(fix.timeMillis, settings.use24h))
                        if (state is LocationState.Fixed) LabeledValue("Fix age", Formatters.ageDescription(state.ageMillis))
                        if (state is LocationState.Fixed && state.approximateOnly) LabeledValue("Precision", "Approximate only — allow precise location for accurate stamps", MaterialTheme.colorScheme.error)
                        if (fix.isMock) LabeledValue("Warning", "Device reports a mock (simulated) location", MaterialTheme.colorScheme.error)
                    } else LabeledValue("Location", "No fix yet. Move to open sky for faster GPS.")
                    LabeledValue("Compass", heading?.let { Formatters.compass(it) } ?: "Not available")
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            SettingSwitch(
                "Address lookup", "Uses your device's geocoding service (internet). Coordinates are sent to that service to get the address.",
                checked = settings.addressLookup, onChange = onEnableAddress,
            )
            val addr = when {
                !settings.addressLookup -> "Off"
                address?.fullAddress != null -> address.fullAddress
                addressStatus != null -> addressStatus
                else -> "Waiting for a GPS fix"
            }
            LabeledValue("Address", addr)
        }
    }
}

@Composable
fun CameraSettingsSheet(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, onDismiss: () -> Unit, onEditStamp: () -> Unit) {
    var pickRes by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(settings.jpegQuality.toFloat()) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text("Camera settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            SectionHeader("Image")
            SettingItem("Resolution", value = settings.resolution.label) { pickRes = true }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Aspect ratio", Modifier.align(Alignment.CenterVertically).weight(1f))
                CaptureAspect.entries.forEach { a -> FilterChip(selected = settings.captureAspect == a, onClick = { update { it.copy(captureAspect = a) } }, label = { Text(a.label) }) }
            }
            SliderRow("JPEG quality", quality, 50f..100f, "${quality.toInt()}", onChange = { quality = it }, onDone = { update { it.copy(jpegQuality = quality.toInt()) } })
            SettingSwitch("Prioritise quality", "Off = faster capture (lower latency)", settings.maximizeQuality) { v -> update { it.copy(maximizeQuality = v) } }
            SectionHeader("Capture")
            SettingSwitch("Grid lines", checked = settings.gridLines) { v -> update { it.copy(gridLines = v) } }
            SettingSwitch("Shutter sound", "Some regions require the sound; Android may play it regardless", settings.shutterSound) { v -> update { it.copy(shutterSound = v) } }
            SettingSwitch("Mirror front camera", "Save selfies as seen in the preview", settings.mirrorFrontCamera) { v -> update { it.copy(mirrorFrontCamera = v) } }
            SectionHeader("Geotagging (GPS mode)")
            SettingSwitch("Visible GPS stamp", "Draw the information stamp on the photo", settings.visibleStamp) { v -> update { it.copy(visibleStamp = v) } }
            SettingSwitch("GPS in EXIF metadata", "Embed coordinates in the file. Off = saved photos contain no GPS metadata", settings.exifGps) { v -> update { it.copy(exifGps = v) } }
            SettingItem("Customise GPS stamp", "Style, fields, colours, position, logo", onClick = { onDismiss(); onEditStamp() }, icon = Icons.Filled.Tune)
        }
    }
    if (pickRes) ChoiceDialog("Resolution", ResolutionChoice.entries, settings.resolution, { it.label }, { pickRes = false }) { r -> update { it.copy(resolution = r) } }
}

/** Horizontal frame chooser for Frame mode: built-in frames, custom frames and saved templates. */
@Composable
fun FrameCarousel(
    selectedKey: String,
    customFrames: List<FrameAssetEntity>,
    templates: List<FrameTemplateEntity>,
    onSelect: (String) -> Unit,
    onManage: () -> Unit,
) {
    LazyRow(Modifier.fillMaxWidth().height(86.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
        item {
            OutlinedButton(onClick = onManage, modifier = Modifier.height(78.dp)) { Text("More\nframes", textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 12.sp) }
        }
        items(templates, key = { "t" + it.id }) { t ->
            CarouselTile("template:${t.id}" == selectedKey, t.name, onClick = { onSelect("template:${t.id}") }) {
                Box(Modifier.fillMaxWidth().height(52.dp).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                    Text("Template", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        items(customFrames, key = { "c" + it.id }) { f ->
            CarouselTile("custom:${f.id}" == selectedKey, f.name, onClick = { onSelect("custom:${f.id}") }) {
                com.geoproof.pro.ui.components.FileThumb(java.io.File(LocalContext.current.filesDir, "library/" + f.filePath), Modifier.fillMaxWidth().height(52.dp), androidx.compose.ui.layout.ContentScale.Fit)
            }
        }
        items(BuiltInFrames.all, key = { it.key }) { f ->
            CarouselTile("builtin:${f.key}" == selectedKey, f.name, onClick = { onSelect("builtin:${f.key}") }) {
                FramePreview(FrameDocument(frameKey = "builtin:${f.key}", aspect = f.preferredAspect), FrameResources(), Modifier.height(52.dp))
            }
        }
    }
}

@Composable
private fun CarouselTile(selected: Boolean, name: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(8.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) GpColors.Teal else Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) { content() }
        Text(name, color = Color.White, fontSize = 9.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun ShutterButton(enabled: Boolean, busy: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).padding(7.dp).clip(CircleShape)
            .background(if (enabled) Color.White else Color.Gray).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), color = GpColors.Navy, strokeWidth = 3.dp)
    }
}
