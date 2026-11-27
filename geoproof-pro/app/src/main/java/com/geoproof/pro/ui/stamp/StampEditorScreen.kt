package com.geoproof.pro.ui.stamp

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.data.db.StampTemplateEntity
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.location.AddressInfo
import com.geoproof.pro.location.LocationFix
import com.geoproof.pro.location.LocationState
import com.geoproof.pro.stamp.LogoPlacement
import com.geoproof.pro.stamp.StampConfig
import com.geoproof.pro.stamp.StampData
import com.geoproof.pro.stamp.StampField
import com.geoproof.pro.stamp.StampFont
import com.geoproof.pro.stamp.StampPosition
import com.geoproof.pro.stamp.StampRenderer
import com.geoproof.pro.stamp.StampStyle
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.ColorSwatches
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.SettingItem
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.SliderRow
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel
import com.geoproof.pro.ui.frames.SamplePhoto
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StampEditorViewModel(val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val templates = c.db.stampTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val location = c.location.state

    fun setConfig(cfg: StampConfig) = viewModelScope.launch { c.settings.update { it.copy(stampConfig = cfg) } }
    fun update(t: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(t) }

    fun saveTemplate(name: String, cfg: StampConfig) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        c.db.stampTemplates().insert(StampTemplateEntity(name = name.ifBlank { cfg.style.label }, configJson = AppJson.encodeToString(StampConfig.serializer(), cfg), createdAt = now, updatedAt = now))
    }

    fun deleteTemplate(t: StampTemplateEntity) = viewModelScope.launch { c.db.stampTemplates().delete(t) }

    fun decode(t: StampTemplateEntity): StampConfig? = runCatching { AppJson.decodeFromString(StampConfig.serializer(), t.configJson) }.getOrNull()

    suspend fun saveLogo(uri: android.net.Uri) = c.library.saveLogo(uri)
}

@Composable
fun StampEditorScreen(onBack: () -> Unit) {
    val vm = appViewModel { StampEditorViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val loc by vm.location.collectAsStateWithLifecycle()
    val s = settings ?: return
    val cfg = s.stampConfig
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showSave by remember { mutableStateOf(false) }
    var showLoad by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickCoord by remember { mutableStateOf(false) }
    var title by remember(cfg.style) { mutableStateOf(cfg.title) }
    var fontScale by remember { mutableFloatStateOf(cfg.fontScale) }
    var width by remember { mutableFloatStateOf(cfg.widthFraction) }
    var opacity by remember { mutableFloatStateOf(cfg.backgroundOpacity) }
    val logoBitmap = remember(cfg.logoPath, s.profileLogoPath) { (cfg.logoPath ?: s.profileLogoPath)?.let { BitmapFactory.decodeFile(it) } }
    fun set(t: (StampConfig) -> StampConfig) = vm.setConfig(t(cfg))
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { val p = vm.saveLogo(uri); vm.setConfig(cfg.copy(logoPath = p)) }
    }

    val realFix: LocationFix? = (loc as? LocationState.Fixed)?.takeIf { it.isCurrent }?.fix
    val sample = realFix == null
    val previewData = StampData(
        timestamp = System.currentTimeMillis(),
        fix = realFix ?: LocationFix(18.520430, 73.856743, 4.8f, 560.0, "gps", System.currentTimeMillis(), 0),
        address = if (sample) AddressInfo("Sample address line, City, State 411001, Country", "City", "State", "Country", "411001") else null,
        bearingDeg = if (sample) 46f else null,
        projectName = "Project name", organization = s.profileOrganization.ifBlank { "Organization name" },
        remarks = s.stampRemarks.ifBlank { "Remarks" }, referenceNo = "GP-2026-0001", logo = logoBitmap, map = null,
    )

    Scaffold(topBar = {
        GpTopBar("GPS stamp", onBack) {
            IconButton(onClick = { showLoad = true }) { Icon(Icons.Filled.FolderOpen, "Load template") }
            IconButton(onClick = { showSave = true }) { Icon(Icons.Filled.Save, "Save as template") }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // Live preview (portrait 3:4 sample canvas)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp))) {
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas
                        val photo = SamplePhoto.get()
                        nc.drawBitmap(photo, null, android.graphics.RectF(0f, 0f, size.width, size.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                        StampRenderer.draw(nc, size.width.toInt(), size.height.toInt(), cfg, previewData, StampRenderer.formatsFor(cfg, s.dateFormat, s.use24h, s.coordinateFormat))
                    }
                }
                Text(if (sample) "Preview uses sample values. Real photos use only your device's actual GPS fix." else "Preview uses your current GPS fix.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SectionHeader("Style")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StampStyle.entries.forEach { st ->
                        FilterChip(selected = cfg.style == st, onClick = { vm.setConfig(StampConfig.preset(st).copy(logoPath = cfg.logoPath, dateFormat = cfg.dateFormat, use24h = cfg.use24h, coordinateFormat = cfg.coordinateFormat)) },
                            label = { Text(st.label) })
                    }
                }
                OutlinedTextField(title, { title = it; set { c -> c.copy(title = it) } }, label = { Text("Header title (optional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))

                SectionHeader("Information from GPS & sensors")
                StampField.entries.filter { it.fromGps }.forEach { f -> FieldRow(f, f in cfg.fields) { on -> set { c -> c.copy(fields = toggle(c.fields, f, on)) } } }
                SectionHeader("Information you enter")
                StampField.entries.filter { !it.fromGps }.forEach { f -> FieldRow(f, f in cfg.fields) { on -> set { c -> c.copy(fields = toggle(c.fields, f, on)) } } }
                SettingSwitch("Show field labels", checked = cfg.showLabels) { v -> set { it.copy(showLabels = v) } }

                SectionHeader("Position & size")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StampPosition.entries.forEach { p -> FilterChip(selected = cfg.position == p, onClick = { set { it.copy(position = p) } }, label = { Text(p.label) }) }
                }
                SliderRow("Stamp width", width, 0.3f..1.2f, "${(width * 100).toInt()}%", onChange = { width = it }, onDone = { set { it.copy(widthFraction = width) } })
                SliderRow("Font size", fontScale, 0.6f..2.0f, "${(fontScale * 100).toInt()}%", onChange = { fontScale = it }, onDone = { set { it.copy(fontScale = fontScale) } })

                SectionHeader("Font")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StampFont.entries.forEach { f -> FilterChip(selected = cfg.font == f, onClick = { set { it.copy(font = f) } }, label = { Text(f.label) }) }
                }

                SectionHeader("Colours")
                Text("Text", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                ColorSwatches(cfg.textColor, { v -> set { it.copy(textColor = v) } })
                Text("Labels", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                ColorSwatches(cfg.labelColor, { v -> set { it.copy(labelColor = v) } })
                Text("Background", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                ColorSwatches(cfg.backgroundColor, { v -> set { it.copy(backgroundColor = v) } })
                SliderRow("Background opacity", opacity, 0f..1f, "${(opacity * 100).toInt()}%", onChange = { opacity = it }, onDone = { set { it.copy(backgroundOpacity = opacity) } })
                Text("Accent", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                ColorSwatches(cfg.accentColor, { v -> set { it.copy(accentColor = v) } })

                SectionHeader("Logo")
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (cfg.logoPath == null) "Choose logo" else "Change logo") }
                    if (cfg.logoPath != null) TextButton(onClick = { set { it.copy(logoPath = null) } }) { Text("Use profile logo") }
                }
                FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogoPlacement.entries.forEach { p -> FilterChip(selected = cfg.logoPlacement == p, onClick = { set { it.copy(logoPlacement = p) } }, label = { Text(p.label) }) }
                }
                if (logoBitmap == null) Text("No logo selected — the logo field stays empty.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                SectionHeader("Formats")
                SettingItem("Date format", value = (cfg.dateFormat ?: s.dateFormat).label + if (cfg.dateFormat == null) " (app default)" else "") { pickDate = true }
                SettingSwitch("24-hour time", checked = cfg.use24h ?: s.use24h) { v -> set { it.copy(use24h = v) } }
                SettingItem("Coordinate format", value = if ((cfg.coordinateFormat ?: s.coordinateFormat) == CoordinateFormat.DMS) "DMS" else "Decimal") { pickCoord = true }

                SectionHeader("Map")
                SettingSwitch("Map thumbnail on photo", "Needs online maps (below). Shows \"Map unavailable\" when offline.", cfg.showMapThumbnail || cfg.style == StampStyle.MAP,
                    enabled = cfg.style != StampStyle.MAP) { v -> set { it.copy(showMapThumbnail = v) } }
                SettingSwitch("Online maps (OpenStreetMap)", "Off by default. When on, map tiles are downloaded for your location, which reveals your approximate position to the tile server.",
                    s.onlineMaps) { v -> vm.update { it.copy(onlineMaps = v) } }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showSave) TextInputDialog("Save stamp template", cfg.style.label, "Template name", onDismiss = { showSave = false }) { vm.saveTemplate(it, cfg) }
    if (showLoad) AlertDialog(
        onDismissRequest = { showLoad = false },
        title = { Text("Stamp templates") },
        text = {
            Column {
                if (templates.isEmpty()) Text("No saved templates yet.")
                templates.forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { vm.decode(t)?.let { vm.setConfig(it) }; showLoad = false }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name, Modifier.weight(1f))
                        IconButton(onClick = { vm.deleteTemplate(t) }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showLoad = false }) { Text("Close") } },
    )
    if (pickDate) ChoiceDialog("Date format", DateFormatChoice.entries, cfg.dateFormat ?: s.dateFormat, { "${it.label}  (${it.pattern})" }, { pickDate = false }) { v -> set { it.copy(dateFormat = v) } }
    if (pickCoord) ChoiceDialog("Coordinate format", CoordinateFormat.entries, cfg.coordinateFormat ?: s.coordinateFormat, { it.label }, { pickCoord = false }) { v -> set { it.copy(coordinateFormat = v) } }
}

private fun toggle(list: List<StampField>, f: StampField, on: Boolean): List<StampField> =
    if (on) (list + f).distinct().sortedBy { it.ordinal } else list - f

@Composable
private fun FieldRow(f: StampField, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange)
        Text(f.label)
    }
}
