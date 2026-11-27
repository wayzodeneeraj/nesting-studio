package com.geoproof.pro.ui.gallery

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.imaging.ExifTools
import com.geoproof.pro.ui.components.ChoiceDialog
import com.geoproof.pro.ui.components.ConfirmDialog
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.LabeledValue
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.TextInputDialog
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class ViewerViewModel(val c: AppContainer, category: GalleryCategory, projectId: Long?) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val projects = c.db.projects().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val items = combine(c.db.media().observeActive(), projects) { all, ps -> applyFilter(all, GalleryFilter(category, projectId = projectId), ps.associateBy { it.id }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val message = MutableStateFlow<String?>(null)

    fun file(m: MediaEntity) = c.library.file(m.fileName)
    fun favorite(m: MediaEntity) = viewModelScope.launch { c.db.media().setFavorite(m.id, !m.favorite) }
    fun rename(m: MediaEntity, n: String) = viewModelScope.launch { runCatching { c.library.rename(m, n) }.onFailure { message.value = it.message } }
    fun duplicate(m: MediaEntity) = viewModelScope.launch { c.library.duplicate(m); message.value = "Duplicated" }
    fun move(m: MediaEntity, p: Long?) = viewModelScope.launch { c.db.media().assignProject(listOf(m.id), p); message.value = "Moved" }
    fun delete(m: MediaEntity) = viewModelScope.launch { c.library.moveToBin(listOf(m.id)); message.value = "Moved to recycle bin" }
    fun exportToDevice(m: MediaEntity) = viewModelScope.launch {
        val u = c.library.exportToDeviceGallery(m, settings.value?.stripLocationOnShare == true)
        if (u != null) { c.db.media().update(m.copy(galleryUri = u.toString())); message.value = "Saved to device storage" } else message.value = "Could not save to device storage"
    }
    fun saveAs(m: MediaEntity, dest: Uri, strip: Boolean) = viewModelScope.launch { runCatching { c.library.exportToUri(m, dest, strip) }.onSuccess { message.value = "Saved" }.onFailure { message.value = it.message } }
    fun share(m: MediaEntity, loc: Boolean, all: Boolean) = c.library.shareIntent(listOf(m), loc, all)
    fun openWith(m: MediaEntity) = c.library.openInViewerIntent(m)
    suspend fun exif(m: MediaEntity) = withContext(Dispatchers.IO) { if (m.mimeType == "image/jpeg") ExifTools.summary(file(m)) else emptyList() }
}

@Composable
fun ViewerScreen(mediaId: Long, category: GalleryCategory, projectId: Long?, onBack: () -> Unit, onFrame: (Long) -> Unit) {
    val vm = appViewModel(key = "viewer:$category:$projectId") { ViewerViewModel(it, category, projectId) }
    val itemsState by vm.items.collectAsStateWithLifecycle()
    val items = itemsState ?: return
    val projects by vm.projects.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }
    if (items.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val start = items.indexOfFirst { it.id == mediaId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = start) { items.size }
    val current = items.getOrNull(pager.currentPage) ?: items.last()
    var zoomed by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(current.mimeType)) { it?.let { u -> vm.saveAs(current, u, settings?.stripLocationOnShare == true) } }

    Scaffold(
        topBar = {
            GpTopBar(current.displayName, onBack, subtitle = "${pager.currentPage + 1} / ${items.size} · ${current.type.label}") {
                IconButton(onClick = { vm.favorite(current) }) { Icon(if (current.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite") }
                IconButton(onClick = { info = true }) { Icon(Icons.Filled.Info, "Details") }
                IconButton(onClick = { share = true }) { Icon(Icons.Filled.Share, "Share") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Rename") }, { menu = false; rename = true })
                        DropdownMenuItem({ Text("Duplicate") }, { menu = false; vm.duplicate(current) })
                        DropdownMenuItem({ Text("Move to project") }, { menu = false; move = true })
                        if (current.mimeType.startsWith("image/")) DropdownMenuItem({ Text("Apply frame / branding") }, { menu = false; onFrame(current.id) })
                        DropdownMenuItem({ Text("Save to device storage") }, { menu = false; vm.exportToDevice(current) })
                        DropdownMenuItem({ Text("Save as…") }, { menu = false; saveAs.launch(FileNamer.withExtension(current.displayName, vm.c.library.extFor(current.mimeType))) })
                        DropdownMenuItem({ Text("Open with another app") }, { menu = false; runCatching { context.startActivity(vm.openWith(current)) } })
                        if (current.latitude != null && current.longitude != null) DropdownMenuItem({ Text("Open location in maps") }, {
                            menu = false
                            val uri = Uri.parse("geo:${current.latitude},${current.longitude}?q=${current.latitude},${current.longitude}(${Uri.encode(current.displayName)})")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { vm.message.value = "No maps app installed" }
                        })
                        if (current.originalFileName != null) DropdownMenuItem({ Text("View preserved original") }, { menu = false; showOriginal = true })
                        DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Filled.Delete, null) })
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(host) },
    ) { pad ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(pad).background(Color.Black), userScrollEnabled = !zoomed, key = { items[it].id }) { page ->
            val m = items[page]
            when {
                m.mimeType.startsWith("image/") -> ZoomableImage(vm.file(m)) { zoomed = it }
                m.mimeType == "application/pdf" -> PdfPages(vm.file(m))
                else -> TextContent(vm.file(m))
            }
        }
    }
    if (info) InfoSheet(vm, current, projects.firstOrNull { it.id == current.projectId }?.name, settings) { info = false }
    if (rename) TextInputDialog("Rename", current.displayName, onDismiss = { rename = false }) { vm.rename(current, it) }
    if (move) ChoiceDialog("Move to project", listOf<com.geoproof.pro.data.db.ProjectEntity?>(null) + projects, projects.firstOrNull { it.id == current.projectId }, { it?.name ?: "No project" }, { move = false }) { vm.move(current, it?.id) }
    if (share) ShareOptionsDialog(settings?.stripLocationOnShare == true, { share = false }) { l, a -> context.startActivity(vm.share(current, l, a)) }
    if (confirmDelete) ConfirmDialog("Move to recycle bin?", "You can restore it from the recycle bin" + (settings?.recycleRetentionDays?.takeIf { it > 0 }?.let { " for $it days." } ?: "."), "Delete", true, { confirmDelete = false }) { vm.delete(current) }
    if (showOriginal) AlertDialog(
        onDismissRequest = { showOriginal = false },
        title = { Text("Preserved original") },
        text = { AsyncImage(File(context.filesDir, "library/" + current.originalFileName), null, Modifier.fillMaxWidth().height(360.dp), contentScale = ContentScale.Fit) },
        confirmButton = { TextButton(onClick = { showOriginal = false }) { Text("Close") } },
    )
}

@Composable
fun ZoomableImage(file: File, onZoom: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize()
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero; onZoom(scale > 1f) }) }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.size > 1 || scale > 1f) {
                        scale = (scale * e.calculateZoom()).coerceIn(1f, 6f)
                        offset = if (scale > 1f) offset + e.calculatePan() else Offset.Zero
                        onZoom(scale > 1f)
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (e.changes.any { it.pressed })
            }
        }) {
        AsyncImage(file, null, Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y), contentScale = ContentScale.Fit)
    }
}

@Composable
fun PdfPages(file: File) {
    val mutex = remember { Mutex() }
    val renderer = remember(file) { runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) } }
    DisposableEffect(file) { onDispose { renderer.getOrNull()?.close() } }
    val r = renderer.getOrNull()
    if (r == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("This PDF cannot be previewed here (it may be password protected).", color = Color.White)
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(r.pageCount) { i ->
                val bmp by produceState<Bitmap?>(null, i) {
                    value = withContext(Dispatchers.IO) {
                        mutex.withLock {
                            r.openPage(i).use { p ->
                                val w = widthPx.coerceAtMost(1600); val h = (w.toFloat() * p.height / p.width).toInt()
                                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawColor(AColor.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                            }
                        }
                    }
                }
                val b = bmp
                if (b != null) Image(b.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height))
                else Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.DarkGray))
            }
        }
    }
}

@Composable
fun TextContent(file: File) {
    val text by produceState("", file) { value = withContext(Dispatchers.IO) { runCatching { file.readText().take(1_000_000) }.getOrDefault("Cannot read file") } }
    SelectionContainer { Text(text, Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState()).padding(16.dp)) }
}

@Composable
private fun InfoSheet(vm: ViewerViewModel, m: MediaEntity, projectName: String?, settings: com.geoproof.pro.data.settings.AppSettings?, onDismiss: () -> Unit) {
    val exif by produceState(emptyList<Pair<String, String>>(), m.id) { value = vm.exif(m) }
    val fmt = settings?.coordinateFormat ?: com.geoproof.pro.core.CoordinateFormat.DECIMAL
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Details", style = MaterialTheme.typography.titleLarge)
            SectionHeader("File", Modifier.padding(start = 0.dp))
            LabeledValue("Name", m.displayName)
            LabeledValue("Type", "${m.type.label} (${m.mimeType})")
            LabeledValue("Size", Formatters.fileSize(m.sizeBytes))
            if (m.width > 0) LabeledValue("Dimensions", "${m.width} × ${m.height} px")
            if (m.pageCount > 0) LabeledValue("Pages", "${m.pageCount}")
            LabeledValue("Created", Formatters.date(m.createdAt, settings?.dateFormat ?: com.geoproof.pro.core.DateFormatChoice.D_MMM_YYYY) + " " + Formatters.time(m.createdAt, settings?.use24h ?: true))
            LabeledValue("Source", m.source ?: "—")
            LabeledValue("Project", projectName ?: "None")
            m.referenceNo?.let { LabeledValue("Reference no.", it) }
            m.remarks?.let { LabeledValue("Remarks (entered)", it) }
            LabeledValue("Original preserved", if (m.originalFileName != null) "Yes" else "No")
            LabeledValue("Device copy", if (m.galleryUri != null) "Saved to shared storage" else "Only in GeoProof")
            SectionHeader("Location (from device GPS / file EXIF)", Modifier.padding(start = 0.dp))
            if (m.latitude != null && m.longitude != null) {
                LabeledValue("Latitude", Formatters.latitude(m.latitude, fmt))
                LabeledValue("Longitude", Formatters.longitude(m.longitude, fmt))
                m.accuracyM?.let { LabeledValue("Accuracy", Formatters.accuracy(it)) }
                m.altitudeM?.let { LabeledValue("Altitude", Formatters.altitude(it)) }
                m.bearingDeg?.let { LabeledValue("Direction", Formatters.compass(it)) }
                LabeledValue("Source", when (m.locationProvider) { "gps" -> "GPS satellite fix"; "network" -> "Network location"; "exif" -> "Read from file EXIF"; null -> "—"; else -> m.locationProvider.uppercase() })
                m.locationTime?.let { LabeledValue("Fix time", Formatters.time(it, settings?.use24h ?: true)) }
                if (m.mockLocation) LabeledValue("Warning", "Device reported a mock location", MaterialTheme.colorScheme.error)
                LabeledValue("Address", m.address ?: "Not available")
            } else LabeledValue("Location", "None recorded")
            if (exif.isNotEmpty()) {
                SectionHeader("Embedded EXIF metadata", Modifier.padding(start = 0.dp))
                exif.forEach { (k, v) -> LabeledValue(k, v) }
            }
            m.ocrText?.takeIf { it.isNotBlank() }?.let {
                SectionHeader("Recognised text", Modifier.padding(start = 0.dp))
                HorizontalDivider()
                SelectionContainer { Text(it.take(4000), style = MaterialTheme.typography.bodySmall) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
