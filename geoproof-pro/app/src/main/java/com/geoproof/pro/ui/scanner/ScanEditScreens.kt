package com.geoproof.pro.ui.scanner

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.scanner.NPoint
import com.geoproof.pro.scanner.NQuad
import com.geoproof.pro.scanner.ScanFilter
import com.geoproof.pro.ui.components.EmptyState
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.SliderRow
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.theme.GpColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

@Composable
private fun ScanSnackbar(vm: ScannerViewModel, host: SnackbarHostState) {
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.clearMessage() } }
}

// ------------------------------------------------------------------ Crop

@Composable
fun ScanCropScreen(vm: ScannerViewModel, pageId: String, onBack: () -> Unit, onNext: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val page = state.pages.firstOrNull { it.id == pageId }
    val host = remember { SnackbarHostState() }
    ScanSnackbar(vm, host)
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page?.originalPath) { page?.let { p -> bmp = withContext(Dispatchers.IO) { BitmapIO.decodeFile(File(p.originalPath), maxSide = 1600) } } }
    var quad by remember(page?.quad) { mutableStateOf(page?.quad ?: NQuad.FULL) }
    var dragging by remember { mutableIntStateOf(-1) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }

    Scaffold(
        topBar = { GpTopBar("Adjust corners", onBack) { IconButton(onClick = { vm.updateQuad(pageId, quad); onNext() }) { Icon(Icons.Filled.Check, "Apply") } } },
        snackbarHost = { SnackbarHost(host) },
        bottomBar = {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToolButton(Icons.Filled.AutoFixHigh, "Auto detect") { vm.detectAgain(pageId) }
                ToolButton(Icons.Filled.CropFree, "Full page") { quad = NQuad.FULL }
                ToolButton(Icons.AutoMirrored.Filled.RotateRight, "Rotate") { vm.rotate(pageId, 90) }
                ToolButton(Icons.AutoMirrored.Filled.ArrowForward, "Next") { vm.updateQuad(pageId, quad); onNext() }
            }
        },
    ) { pad ->
        val b = bmp
        if (page == null || b == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { Text("Loading…") }; return@Scaffold }
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad).padding(16.dp), contentAlignment = Alignment.Center) {
            val ratio = b.width.toFloat() / b.height
            val w = minOf(maxWidth.value, maxHeight.value * ratio)
            val image = remember(b) { b.asImageBitmap() }
            Box(Modifier.size(w.dp, (w / ratio).dp)) {
                Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                val density = LocalDensity.current
                Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { o ->
                            val pts = quad.points().map { Offset(it.x * size.width, it.y * size.height) }
                            val i = pts.indices.minBy { hypot(pts[it].x - o.x, pts[it].y - o.y) }
                            dragging = if (hypot(pts[i].x - o.x, pts[i].y - o.y) < with(density) { 48.dp.toPx() }) i else -1
                            dragPos = o
                        },
                        onDragEnd = { dragging = -1 },
                        onDragCancel = { dragging = -1 },
                        onDrag = { change, amount ->
                            if (dragging < 0) return@detectDragGestures
                            change.consume()
                            dragPos += amount
                            val np = NPoint((dragPos.x / size.width).coerceIn(0f, 1f), (dragPos.y / size.height).coerceIn(0f, 1f))
                            val l = quad.points().toMutableList(); l[dragging] = np
                            quad = NQuad(l[0], l[1], l[2], l[3])
                        },
                    )
                }) {
                    val pts = quad.points().map { Offset(it.x * size.width, it.y * size.height) }
                    val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                    // Dim outside the selection.
                    clipPath(path, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.45f)) }
                    drawPath(path, GpColors.Teal, style = Stroke(2.5.dp.toPx()))
                    pts.forEachIndexed { i, p ->
                        drawCircle(Color.White, 12.dp.toPx(), p)
                        drawCircle(if (i == dragging) GpColors.Navy else GpColors.Teal, 9.dp.toPx(), p)
                    }
                    // Magnifier
                    if (dragging >= 0) {
                        val p = pts[dragging]
                        val r = 56.dp.toPx()
                        val center = Offset(if (p.x < size.width / 2) size.width - r - 8.dp.toPx() else r + 8.dp.toPx(), r + 8.dp.toPx())
                        val zoom = 2.5f
                        val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
                        clipPath(circle) {
                            val scaleX = image.width / size.width; val scaleY = image.height / size.height
                            val srcW = (2 * r / zoom * scaleX).toInt(); val srcH = (2 * r / zoom * scaleY).toInt()
                            val sx = (p.x * scaleX - srcW / 2).toInt().coerceIn(0, image.width - srcW.coerceAtMost(image.width))
                            val sy = (p.y * scaleY - srcH / 2).toInt().coerceIn(0, image.height - srcH.coerceAtMost(image.height))
                            drawImage(image, IntOffset(sx, sy), IntSize(srcW.coerceAtMost(image.width), srcH.coerceAtMost(image.height)),
                                IntOffset((center.x - r).toInt(), (center.y - r).toInt()), IntSize((2 * r).toInt(), (2 * r).toInt()))
                        }
                        drawCircle(Color.White, r, center, style = Stroke(3.dp.toPx()))
                        drawLine(GpColors.Teal, center.copy(x = center.x - 10.dp.toPx()), center.copy(x = center.x + 10.dp.toPx()), 2.dp.toPx())
                        drawLine(GpColors.Teal, center.copy(y = center.y - 10.dp.toPx()), center.copy(y = center.y + 10.dp.toPx()), 2.dp.toPx())
                    }
                }
            }
        }
    }
}

@Composable
fun ToolButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
    }
}

// ------------------------------------------------------------------ Edit

@Composable
fun ScanEditScreen(vm: ScannerViewModel, pageId: String, onBack: () -> Unit, onCrop: () -> Unit, onDone: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    @Suppress("UNUSED_VARIABLE") val version by vm.version.collectAsStateWithLifecycle()
    val page = state.pages.firstOrNull { it.id == pageId } ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val host = remember { SnackbarHostState() }
    ScanSnackbar(vm, host)
    var brightness by remember(page.adjustments.brightness) { mutableFloatStateOf(page.adjustments.brightness) }
    var contrast by remember(page.adjustments.contrast) { mutableFloatStateOf(page.adjustments.contrast) }
    var skew by remember(page.skewDeg) { mutableFloatStateOf(page.skewDeg) }
    var showOriginal by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            GpTopBar("Edit page ${state.pages.indexOf(page) + 1}", onBack) {
                IconButton(onClick = { vm.undo(pageId) }, enabled = vm.canUndo(pageId)) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                IconButton(onClick = { vm.redo(pageId) }, enabled = vm.canRedo(pageId)) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
                IconButton(onClick = onDone) { Icon(Icons.Filled.Check, "Done") }
            }
        },
        snackbarHost = { SnackbarHost(host) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                val path = if (showOriginal) page.originalPath else page.processedPath
                if (path != null) AsyncImage(model = File(path), contentDescription = "Page preview", modifier = Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                else Text("Rendering…")
                Text(if (showOriginal) "Original (untouched)" else "Processed", Modifier.align(Alignment.TopStart).padding(12.dp).clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, fontSize = 11.sp)
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ScanFilter.entries) { f -> FilterChip(selected = page.filter == f, onClick = { vm.setFilter(pageId, f) }, label = { Text(f.label) }) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToolButton(Icons.Filled.Crop, "Crop") { onCrop() }
                ToolButton(Icons.AutoMirrored.Filled.RotateLeft, "Left") { vm.rotate(pageId, -90) }
                ToolButton(Icons.AutoMirrored.Filled.RotateRight, "Right") { vm.rotate(pageId, 90) }
                ToolButton(Icons.Filled.ScreenRotation, "Auto-rotate") { vm.autoRotate(pageId) }
                ToolButton(Icons.Filled.Straighten, "Straighten") { vm.autoDeskew(pageId) }
                ToolButton(Icons.Filled.Visibility, if (showOriginal) "Result" else "Original") { showOriginal = !showOriginal }
                ToolButton(Icons.Filled.Restore, "Reset") { vm.resetPage(pageId) }
            }
            Column(Modifier.height(220.dp).verticalScroll(rememberScrollState())) {
                SliderRow("Brightness", brightness, -1f..1f, "${(brightness * 100).toInt()}", onChange = { brightness = it }, onDone = { vm.setAdjustments(pageId, page.adjustments.copy(brightness = brightness)) })
                SliderRow("Contrast", contrast, -1f..1f, "${(contrast * 100).toInt()}", onChange = { contrast = it }, onDone = { vm.setAdjustments(pageId, page.adjustments.copy(contrast = contrast)) })
                SliderRow("Skew", skew, -15f..15f, String.format(java.util.Locale.US, "%.1f°", skew), onChange = { skew = it }, onDone = { vm.setSkew(pageId, skew) })
                SettingSwitch("Shadow removal", "Evens out lighting and background", page.adjustments.shadowRemoval) { vm.setAdjustments(pageId, page.adjustments.copy(shadowRemoval = it)) }
                SettingSwitch("Sharpen text", checked = page.adjustments.sharpen) { vm.setAdjustments(pageId, page.adjustments.copy(sharpen = it)) }
                SettingSwitch("Noise reduction", checked = page.adjustments.denoise) { vm.setAdjustments(pageId, page.adjustments.copy(denoise = it)) }
            }
        }
    }
    busy?.let { ProgressDialog(it.title, it.progress, it.detail) }
}

// ------------------------------------------------------------------ Pages

@Composable
fun ScanPagesScreen(
    vm: ScannerViewModel,
    onBack: () -> Unit,
    onAddPage: () -> Unit,
    onRescan: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCrop: (String) -> Unit,
    onOcr: () -> Unit,
    onExport: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    @Suppress("UNUSED_VARIABLE") val version by vm.version.collectAsStateWithLifecycle()
    val saved by vm.savedScans.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    ScanSnackbar(vm, host)
    var rename by remember { mutableStateOf(false) }
    var combine by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { if (it.isNotEmpty()) vm.importImages(it) }

    Scaffold(
        topBar = {
            GpTopBar(state.title.ifBlank { "Scan" }, onBack, subtitle = "${state.pages.size} page(s) · ${state.mode.label} · autosaved") {
                IconButton(onClick = { rename = true }) { Icon(Icons.Filled.Edit, "Rename") }
                IconButton(onClick = onOcr, enabled = state.pages.isNotEmpty()) { Icon(Icons.Filled.TextFields, "Text recognition") }
            }
        },
        snackbarHost = { SnackbarHost(host) },
        bottomBar = {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToolButton(Icons.Filled.AddAPhoto, "Add page") { onAddPage() }
                    ToolButton(Icons.Filled.PhotoLibrary, "Import") { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    ToolButton(Icons.Filled.LibraryAdd, "Combine") { combine = true }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = onExport, enabled = state.pages.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.Filled.FileUpload, null); Spacer(Modifier.width(8.dp)); Text("Export (PDF, JPG, PNG, TXT)")
                }
            }
        },
    ) { pad ->
        if (state.pages.isEmpty()) {
            Box(Modifier.padding(pad)) { EmptyState(Icons.Filled.AddAPhoto, "No pages yet", "Capture or import pages to build a document.", "Capture page", onAddPage) }
            return@Scaffold
        }
        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(state.pages, key = { _, p -> p.id }) { i, p ->
                var menu by remember { mutableStateOf(false) }
                Card(Modifier.clickable { onEdit(p.id) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.75f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        p.processedPath?.let { AsyncImage(File(it), null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit) }
                        Text("${i + 1}", Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(GpColors.Navy).padding(horizontal = 8.dp, vertical = 2.dp),
                            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        if (p.ocrText != null) Text("OCR", Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(50)).background(GpColors.Teal).padding(horizontal = 6.dp, vertical = 1.dp), fontSize = 10.sp)
                        Box(Modifier.align(Alignment.TopEnd)) {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Page options") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Edit") }, { menu = false; onEdit(p.id) })
                                DropdownMenuItem({ Text("Adjust corners") }, { menu = false; onCrop(p.id) })
                                DropdownMenuItem({ Text("Rotate right") }, { menu = false; vm.rotate(p.id, 90) })
                                if (i > 0) DropdownMenuItem({ Text("Move earlier") }, { menu = false; vm.movePage(p.id, -1) })
                                if (i < state.pages.size - 1) DropdownMenuItem({ Text("Move later") }, { menu = false; vm.movePage(p.id, 1) })
                                DropdownMenuItem({ Text("Rescan / replace") }, { menu = false; onRescan(p.id) })
                                DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; vm.deletePage(p.id) }, leadingIcon = { Icon(Icons.Filled.Delete, null) })
                            }
                        }
                    }
                }
            }
        }
    }
    if (rename) TextInputDialog("Document name", state.title, onDismiss = { rename = false }) { vm.setTitle(it.trim()) }
    if (combine) {
        val docs = saved.filter { it.type == MediaType.SCAN || it.type == MediaType.PDF }
        val chosen = remember { mutableStateListOf<Long>() }
        AlertDialog(
            onDismissRequest = { combine = false },
            title = { Text("Combine with saved documents") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (docs.isEmpty()) Text("No saved scans or PDFs yet.")
                    docs.forEach { d ->
                        Row(Modifier.fillMaxWidth().clickable { if (d.id in chosen) chosen.remove(d.id) else chosen.add(d.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(d.id in chosen, { if (it) chosen.add(d.id) else chosen.remove(d.id) })
                            Column { Text(d.displayName, maxLines = 1); Text(if (d.type == MediaType.PDF) "PDF · ${d.pageCount} page(s)" else "Scanned image", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.combineFrom(docs.filter { it.id in chosen }); combine = false }, enabled = chosen.isNotEmpty()) { Text("Add pages") } },
            dismissButton = { TextButton(onClick = { combine = false }) { Text("Cancel") } },
        )
    }
    busy?.let { ProgressDialog(it.title, it.progress, it.detail) }
}

@Composable
fun OutlinedIconText(icon: ImageVector, text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(text) }
}
