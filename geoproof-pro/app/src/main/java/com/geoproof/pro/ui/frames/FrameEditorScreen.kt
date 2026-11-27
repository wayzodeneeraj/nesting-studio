package com.geoproof.pro.ui.frames

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geoproof.pro.frames.Anchor
import com.geoproof.pro.frames.AspectChoice
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.frames.CustomFrameMode
import com.geoproof.pro.frames.DynamicField
import com.geoproof.pro.frames.FieldValues
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.frames.LayerTransform
import com.geoproof.pro.frames.WatermarkMode
import com.geoproof.pro.ui.components.ColorSwatches
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.SliderRow
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel

@Composable
fun FrameEditorScreen(mediaId: Long, templateId: Long, frameKey: String?, imageUri: String?, onBack: () -> Unit, onOpenItem: (Long) -> Unit) {
    val vm = appViewModel(key = "frameEditor:$mediaId:$templateId:$frameKey:$imageUri") { FrameEditorViewModel(it, mediaId, templateId, frameKey, imageUri) }
    val doc by vm.doc.collectAsStateWithLifecycle()
    val photo by vm.photo.collectAsStateWithLifecycle()
    val res by vm.res.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isSample by vm.isSample.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()
    val exported by vm.exported.collectAsStateWithLifecycle()
    val custom by vm.customFrames.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
    var layer by rememberSaveable { mutableStateOf(EditLayer.PHOTO) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var saveDialog by remember { mutableStateOf(false) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> vm.replacePhoto(u) } }
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> vm.setLogo(u) } }
    val currentDoc by rememberUpdatedState(doc)
    val values = vm.values(doc)

    Scaffold(
        topBar = {
            GpTopBar("Frame editor", onBack, subtitle = if (isSample) "Sample photo" else null) {
                IconButton(onClick = vm::undo, enabled = canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                IconButton(onClick = vm::redo, enabled = canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
                IconButton(onClick = { saveDialog = true }) { Icon(Icons.Filled.Save, "Save template") }
                IconButton(onClick = { if (isSample) pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else vm.export() }) {
                    Icon(if (isSample) Icons.Filled.Image else Icons.Filled.Check, if (isSample) "Choose photo" else "Export")
                }
            }
        },
        snackbarHost = { SnackbarHost(host) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // ---------------------------------------------------------------- preview
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp), contentAlignment = Alignment.Center) {
                val p = photo
                if (p != null) {
                    val (cw, ch) = FrameCompositor.canvasSize(doc, p.width, p.height, res, maxSide = 1600)
                    val ratio = cw.toFloat() / ch
                    val bw = minOf(maxWidth.value, maxHeight.value * ratio)
                    Canvas(Modifier.size(bw.dp, (bw / ratio).dp).pointerInput(layer) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val before = currentDoc
                            do {
                                val event = awaitPointerEvent()
                                val zoom = event.calculateZoom(); val pan = event.calculatePan(); val rot = event.calculateRotation()
                                if (zoom != 1f || pan.x != 0f || pan.y != 0f || rot != 0f) {
                                    vm.live(applyGesture(currentDoc, layer, pan.x / size.width, pan.y / size.height, zoom, rot))
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            vm.gestureFinished(before)
                        }
                    }) {
                        drawIntoCanvas { c ->
                            val nc = c.nativeCanvas
                            nc.save(); nc.scale(size.width / cw, size.height / ch)
                            FrameCompositor.render(nc, cw, ch, doc, p, values, res)
                            nc.restore()
                        }
                    }
                } else Text("Loading…")
            }
            // ---------------------------------------------------------------- layer selector
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { Text("Drag / pinch / rotate:", Modifier.padding(top = 8.dp, end = 4.dp), style = MaterialTheme.typography.labelMedium) }
                items(EditLayer.entries.filter { it != EditLayer.FRAME || doc.isCustom }) { l -> FilterChip(layer == l, { layer = l }, label = { Text(l.label) }) }
            }
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                listOf("Frame", "Photo", "Canvas", "Fields", "Logo", "Watermark").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
            }
            Column(Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                when (tab) {
                    0 -> FramePanel(doc, custom.map { it.id to it.name }, vm::setFrame, { vm.set(it) })
                    1 -> PhotoPanel(doc) { vm.set(it) }
                    2 -> CanvasPanel(doc) { vm.set(it) }
                    3 -> FieldsPanel(doc, values) { vm.set(it) }
                    4 -> LogoPanel(doc, res.logo != null, { pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, vm::clearLogoOverride) { vm.set(it) }
                    else -> WatermarkPanel(doc, res.logo != null) { vm.set(it) }
                }
            }
        }
    }
    busy?.let { ProgressDialog(it, null) }
    if (saveDialog) TextInputDialog("Save as template", BuiltInFrames.get(doc.builtInKey)?.name ?: "My template", "Template name", onDismiss = { saveDialog = false }) { vm.saveTemplate(it) }
    exported?.let { item ->
        AlertDialog(
            onDismissRequest = { vm.exported.value = null },
            title = { Text("Framed photo saved") },
            text = { Text("\"${item.displayName}\" was added to the gallery" + if (settings?.saveToDeviceGallery == true) " and Pictures/GeoProof Pro." else ". The original photo is unchanged.") },
            confirmButton = {
                Row {
                    TextButton(onClick = { context.startActivity(vm.shareIntent(item)) }) { Text("Share") }
                    TextButton(onClick = { vm.exported.value = null; onOpenItem(item.id) }) { Text("Open") }
                    TextButton(onClick = { vm.exported.value = null }) { Text("Continue") }
                }
            },
        )
    }
}

private fun LayerTransform.apply(dx: Float, dy: Float, zoom: Float, rot: Float, minScale: Float = 0.1f, maxScale: Float = 8f) =
    copy(dx = this.dx + dx, dy = this.dy + dy, scale = (scale * zoom).coerceIn(minScale, maxScale), rotation = rotation + rot)

private fun applyGesture(d: FrameDocument, layer: EditLayer, dx: Float, dy: Float, zoom: Float, rot: Float): FrameDocument = when (layer) {
    EditLayer.PHOTO -> d.copy(photoTransform = d.photoTransform.apply(dx, dy, zoom, rot))
    EditLayer.FRAME -> d.copy(frameTransform = d.frameTransform.apply(dx, dy, zoom, rot))
    EditLayer.TEXT -> d.copy(textBlock = d.textBlock.copy(enabled = true, transform = d.textBlock.transform.apply(dx, dy, zoom, 0f, 0.3f, 4f)))
    EditLayer.LOGO -> d.copy(logo = d.logo.copy(enabled = true, transform = d.logo.transform.apply(dx, dy, zoom, rot, 0.2f, 5f)))
    EditLayer.WATERMARK -> d.copy(watermark = d.watermark.copy(rotation = d.watermark.rotation + rot, transform = d.watermark.transform.apply(dx, dy, zoom, 0f, 0.2f, 5f)))
}

@Composable
private fun FramePanel(doc: FrameDocument, custom: List<Pair<Long, String>>, onFrame: (String) -> Unit, onChange: (FrameDocument) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { FilterChip(doc.frameKey == "none", { onFrame("none") }, label = { Text("No frame") }) }
        items(custom) { (id, name) -> FilterChip(doc.frameKey == "custom:$id", { onFrame("custom:$id") }, label = { Text(name) }) }
        items(BuiltInFrames.all) { f ->
            Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(80.dp, 64.dp), contentAlignment = Alignment.Center) {
                    FramePreview(FrameDocument(frameKey = "builtin:${f.key}", aspect = f.preferredAspect), FrameResources(), Modifier.height(60.dp))
                }
                FilterChip(doc.frameKey == "builtin:${f.key}", { onFrame("builtin:${f.key}") }, label = { Text(f.name, maxLines = 1, style = MaterialTheme.typography.labelSmall) })
            }
        }
    }
    if (doc.isBuiltIn) {
        var border by remember(doc.frameKey) { mutableStateOf(doc.borderScale) }
        SliderRow("Border thickness", border, 0.3f..2.5f, "${(border * 100).toInt()}%", onChange = { border = it }, onDone = { onChange(doc.copy(borderScale = border)) })
        var title by remember(doc.frameKey) { mutableStateOf(doc.titleOverride ?: BuiltInFrames.get(doc.builtInKey)?.title ?: "") }
        OutlinedTextField(title, { title = it; onChange(doc.copy(titleOverride = it)) }, label = { Text("Frame title") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Text("Accent colour", Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        ColorSwatches(doc.accentOverride ?: (BuiltInFrames.get(doc.builtInKey)?.palette?.accent?.toLong()?.and(0xFFFFFFFFL) ?: 0xFF2EC4B6), { onChange(doc.copy(accentOverride = it)) })
        SettingSwitch("Show frame information fields", checked = doc.showFrameFields) { onChange(doc.copy(showFrameFields = it)) }
        if (doc.showFrameFields) {
            val active = doc.frameFields ?: BuiltInFrames.get(doc.builtInKey)?.fields ?: emptyList()
            FlowRow(Modifier.padding(horizontal = 12.dp)) {
                DynamicField.entries.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(f in active, { on -> onChange(doc.copy(frameFields = if (on) (active + f).distinct() else active - f)) })
                        Text(f.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 8.dp))
                    }
                }
            }
        }
    }
    if (doc.isCustom) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CustomFrameMode.entries.forEach { m -> FilterChip(doc.customMode == m, { onChange(doc.copy(customMode = m)) }, label = { Text(m.label) }) }
        }
        var op by remember(doc.frameKey) { mutableStateOf(doc.frameTransform.opacity) }
        SliderRow("Frame opacity", op, 0.1f..1f, "${(op * 100).toInt()}%", onChange = { op = it }, onDone = { onChange(doc.copy(frameTransform = doc.frameTransform.copy(opacity = op))) })
        var sc by remember(doc.frameKey) { mutableStateOf(doc.frameTransform.scale) }
        SliderRow("Frame scale", sc, 0.3f..3f, "${(sc * 100).toInt()}%", onChange = { sc = it }, onDone = { onChange(doc.copy(frameTransform = doc.frameTransform.copy(scale = sc))) })
        var rot by remember(doc.frameKey) { mutableStateOf(doc.frameTransform.rotation) }
        SliderRow("Frame rotation", rot, -180f..180f, "${rot.toInt()}°", onChange = { rot = it }, onDone = { onChange(doc.copy(frameTransform = doc.frameTransform.copy(rotation = rot))) })
        TextButton(onClick = { onChange(doc.copy(frameTransform = LayerTransform())) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Reset frame position") }
    }
}

@Composable
private fun PhotoPanel(doc: FrameDocument, onChange: (FrameDocument) -> Unit) {
    val t = doc.photoTransform
    Text("Drag on the preview to position the photo; pinch to scale (this crops the photo within its area).", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
    var scale by remember(t.scale) { mutableStateOf(t.scale) }
    SliderRow("Photo scale", scale, 0.2f..4f, "${(scale * 100).toInt()}%", onChange = { scale = it }, onDone = { onChange(doc.copy(photoTransform = t.copy(scale = scale))) })
    var rot by remember(t.rotation) { mutableStateOf(t.rotation) }
    SliderRow("Photo rotation", rot, -180f..180f, "${rot.toInt()}°", onChange = { rot = it }, onDone = { onChange(doc.copy(photoTransform = t.copy(rotation = rot))) })
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onChange(doc.copy(photoTransform = LayerTransform())) }) { Text("Fill area") }
        OutlinedButton(onClick = { onChange(doc.copy(photoTransform = t.copy(rotation = (t.rotation + 90f) % 360f))) }) { Text("Rotate 90°") }
    }
}

@Composable
private fun CanvasPanel(doc: FrameDocument, onChange: (FrameDocument) -> Unit) {
    Text("Aspect ratio", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AspectChoice.entries.forEach { a -> FilterChip(doc.aspect == a, { onChange(doc.copy(aspect = a)) }, label = { Text(a.label) }) }
    }
    Text("Background colour", Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.bodyMedium)
    ColorSwatches(doc.backgroundColor, { onChange(doc.copy(backgroundColor = it)) })
}

@Composable
private fun FieldsPanel(doc: FrameDocument, resolved: Map<DynamicField, String>, onChange: (FrameDocument) -> Unit) {
    Text("Values typed here override project and profile defaults. Date, time and location come from the photo itself.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
    val v = doc.values
    @Composable fun field(label: String, value: String?, hint: String?, set: (FieldValues, String) -> FieldValues) {
        var text by remember(label) { mutableStateOf(value ?: "") }
        OutlinedTextField(text, { text = it; onChange(doc.copy(values = set(v, it).let { fv -> fv })) }, label = { Text(label) }, placeholder = { hint?.let { Text(it) } }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp))
    }
    field("Organization", v.organization, resolved[DynamicField.ORGANIZATION]) { fv, s -> fv.copy(organization = s.ifBlank { null }) }
    field("Event name", v.event, null) { fv, s -> fv.copy(event = s.ifBlank { null }) }
    field("Project", v.project, resolved[DynamicField.PROJECT]) { fv, s -> fv.copy(project = s.ifBlank { null }) }
    field("Department", v.department, resolved[DynamicField.DEPARTMENT]) { fv, s -> fv.copy(department = s.ifBlank { null }) }
    field("User name", v.userName, resolved[DynamicField.USER_NAME]) { fv, s -> fv.copy(userName = s.ifBlank { null }) }
    field("Remarks", v.remarks, resolved[DynamicField.REMARKS]) { fv, s -> fv.copy(remarks = s.ifBlank { null }) }
    field("Location text (optional)", v.location, resolved[DynamicField.LOCATION] ?: "No location in photo") { fv, s -> fv.copy(location = s.ifBlank { null }) }
    Spacer(Modifier.height(8.dp))
    SettingSwitch("Free text block", "Movable block listing the fields below (useful with custom frames)", doc.textBlock.enabled) { onChange(doc.copy(textBlock = doc.textBlock.copy(enabled = it))) }
    if (doc.textBlock.enabled) {
        FlowRow(Modifier.padding(horizontal = 12.dp)) {
            DynamicField.entries.filter { it != DynamicField.LOGO }.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(f in doc.textBlock.fields, { on -> onChange(doc.copy(textBlock = doc.textBlock.copy(fields = if (on) doc.textBlock.fields + f else doc.textBlock.fields - f))) })
                    Text(f.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 8.dp))
                }
            }
        }
        AnchorRow(doc.textBlock.anchor) { onChange(doc.copy(textBlock = doc.textBlock.copy(anchor = it, transform = doc.textBlock.transform.copy(dx = 0f, dy = 0f)))) }
        SettingSwitch("Background behind text", checked = doc.textBlock.background) { onChange(doc.copy(textBlock = doc.textBlock.copy(background = it))) }
        Text("Text colour", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium)
        ColorSwatches(doc.textBlock.color, { onChange(doc.copy(textBlock = doc.textBlock.copy(color = it))) })
    }
}

@Composable
private fun AnchorRow(selected: Anchor, onSelect: (Anchor) -> Unit) {
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Anchor.entries.forEach { a -> FilterChip(selected == a, { onSelect(a) }, label = { Text(a.label, style = MaterialTheme.typography.labelSmall) }) }
    }
}

@Composable
private fun LogoPanel(doc: FrameDocument, hasLogo: Boolean, onPick: () -> Unit, onClear: () -> Unit, onChange: (FrameDocument) -> Unit) {
    SettingSwitch("Show logo layer", "Logo from this document, the project, or your profile", doc.logo.enabled) { onChange(doc.copy(logo = doc.logo.copy(enabled = it))) }
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onPick) { Text("Choose logo") }
        if (doc.logo.path != null) TextButton(onClick = onClear) { Text("Use project / profile logo") }
    }
    if (!hasLogo) Text("No logo available yet.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    AnchorRow(doc.logo.anchor) { onChange(doc.copy(logo = doc.logo.copy(anchor = it, transform = doc.logo.transform.copy(dx = 0f, dy = 0f)))) }
    var size by remember(doc.logo.sizeFraction) { mutableStateOf(doc.logo.sizeFraction) }
    SliderRow("Logo size", size, 0.04f..0.5f, "${(size * 100).toInt()}%", onChange = { size = it }, onDone = { onChange(doc.copy(logo = doc.logo.copy(sizeFraction = size))) })
    var op by remember(doc.logo.transform.opacity) { mutableStateOf(doc.logo.transform.opacity) }
    SliderRow("Logo opacity", op, 0.1f..1f, "${(op * 100).toInt()}%", onChange = { op = it }, onDone = { onChange(doc.copy(logo = doc.logo.copy(transform = doc.logo.transform.copy(opacity = op)))) })
}

@Composable
private fun WatermarkPanel(doc: FrameDocument, hasLogo: Boolean, onChange: (FrameDocument) -> Unit) {
    val w = doc.watermark
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WatermarkMode.entries.forEach { m -> FilterChip(w.mode == m, { onChange(doc.copy(watermark = w.copy(mode = m))) }, label = { Text(m.label) }, enabled = m != WatermarkMode.LOGO || hasLogo) }
    }
    if (w.mode == WatermarkMode.TEXT) {
        var text by remember { mutableStateOf(w.text) }
        OutlinedTextField(text, { text = it; onChange(doc.copy(watermark = w.copy(text = it))) }, label = { Text("Watermark text") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        ColorSwatches(w.color, { onChange(doc.copy(watermark = w.copy(color = it))) })
    }
    if (w.mode != WatermarkMode.NONE) {
        SettingSwitch("Tile across the photo", checked = w.tiled) { onChange(doc.copy(watermark = w.copy(tiled = it))) }
        if (!w.tiled) AnchorRow(w.anchor) { onChange(doc.copy(watermark = w.copy(anchor = it, transform = w.transform.copy(dx = 0f, dy = 0f)))) }
        var op by remember(w.opacity) { mutableStateOf(w.opacity) }
        SliderRow("Opacity", op, 0.05f..1f, "${(op * 100).toInt()}%", onChange = { op = it }, onDone = { onChange(doc.copy(watermark = w.copy(opacity = op))) })
        var size by remember(w.sizeFraction) { mutableStateOf(w.sizeFraction) }
        SliderRow("Size", size, 0.02f..0.3f, "${(size * 100).toInt()}%", onChange = { size = it }, onDone = { onChange(doc.copy(watermark = w.copy(sizeFraction = size))) })
        var rot by remember(w.rotation) { mutableStateOf(w.rotation) }
        SliderRow("Rotation", rot, -90f..90f, "${rot.toInt()}°", onChange = { rot = it }, onDone = { onChange(doc.copy(watermark = w.copy(rotation = rot))) })
    }
}
