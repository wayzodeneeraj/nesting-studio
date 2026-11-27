package com.geoproof.pro.ui.frames

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.batch.BatchProgress
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.frames.Anchor
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.frames.FieldResolver
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.frames.LogoConfig
import com.geoproof.pro.frames.PhotoMeta
import com.geoproof.pro.frames.WatermarkConfig
import com.geoproof.pro.frames.WatermarkMode
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.imaging.ExifTools
import com.geoproof.pro.ui.components.FileThumb
import com.geoproof.pro.ui.components.GpTopBar
import com.geoproof.pro.ui.components.InfoCard
import com.geoproof.pro.ui.components.ProgressDialog
import com.geoproof.pro.ui.components.SectionHeader
import com.geoproof.pro.ui.components.SettingSwitch
import com.geoproof.pro.ui.components.SliderRow
import com.geoproof.pro.ui.components.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class BatchKind(val label: String) { FRAME("Frame"), TEMPLATE("Saved template"), WATERMARK("Watermark"), LOGO("Logo"), BRANDING("Branding (frame + logo + watermark)") }

class BatchViewModel(private val c: AppContainer, private val ids: List<Long>, private val uris: List<Uri>) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val templates = c.db.frameTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val custom = c.db.frameAssets().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val items = MutableStateFlow<List<MediaEntity>>(emptyList())
    val progress = MutableStateFlow<BatchProgress?>(null)
    val results = MutableStateFlow<List<MediaEntity>?>(null)
    val message = MutableStateFlow<String?>(null)
    val preview = MutableStateFlow<Bitmap?>(null)
    val logo = MutableStateFlow<Bitmap?>(null)
    private var tempFiles = listOf<File>()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            val list = if (ids.isNotEmpty()) c.db.media().getAll(ids).filter { it.mimeType.startsWith("image/") }
            else withContext(Dispatchers.IO) {
                uris.mapNotNull { u ->
                    runCatching {
                        val f = c.library.copyToWork(u, "jpg")
                        val ll = ExifTools.readLatLong(f)
                        val e = androidx.exifinterface.media.ExifInterface(f.absolutePath)
                        val t = ExifTools.readDateTime(e) ?: System.currentTimeMillis()
                        val name = c.library.queryDisplayName(u)?.substringBeforeLast('.') ?: "Photo"
                        MediaEntity(type = MediaType.PHOTO, displayName = name, fileName = c.library.rel(f), mimeType = "image/jpeg", sizeBytes = f.length(),
                            createdAt = t, modifiedAt = t, latitude = ll?.get(0), longitude = ll?.get(1), locationProvider = ll?.let { "exif" }, hidden = true) to f
                    }.getOrNull()
                }.also { pairs -> tempFiles = pairs.map { it.second } }.map { it.first }
            }
            items.value = list
            list.firstOrNull()?.let { preview.value = withContext(Dispatchers.IO) { runCatching { BitmapIO.decodeFile(c.library.file(it.fileName), maxSide = 900) }.getOrNull() } }
            val s = c.settings.current()
            logo.value = withContext(Dispatchers.IO) { (s.activeProjectId?.let { c.db.projects().get(it)?.logoPath } ?: s.profileLogoPath)?.let { android.graphics.BitmapFactory.decodeFile(it) } }
        }
    }

    fun template(id: Long): FrameDocument? = templates.value.firstOrNull { it.id == id }?.let { runCatching { AppJson.decodeFromString(FrameDocument.serializer(), it.configJson) }.getOrNull() }

    suspend fun resourcesFor(doc: FrameDocument, maxSide: Int): FrameResources {
        val customSrc = doc.customId?.let { id -> c.db.frameAssets().get(id)?.let { runCatching { c.customFrames.load(it, maxSide) }.getOrNull() } }
        val lg = doc.logo.path?.let { p -> withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(p) } } ?: logo.value
        return FrameResources(customSrc, lg)
    }

    fun previewValues(doc: FrameDocument): Map<com.geoproof.pro.frames.DynamicField, String> {
        val s = settings.value ?: return emptyMap()
        val m = items.value.firstOrNull()
        return FieldResolver.resolve(doc, s, null, PhotoMeta(m?.createdAt ?: System.currentTimeMillis(), m?.latitude, m?.longitude, m?.address, m?.referenceNo, m?.remarks))
    }

    fun start(doc: FrameDocument, keepLocation: Boolean) {
        job = viewModelScope.launch {
            val s = c.settings.current()
            val res = resourcesFor(doc, 4096)
            try {
                results.value = c.batch.run(items.value, doc, res, s, keepLocation) { progress.value = it }
                    .also { r -> val failed = items.value.size - r.size; if (failed > 0) message.value = "$failed photo(s) could not be processed" }
            } catch (e: kotlinx.coroutines.CancellationException) {
                message.value = "Batch cancelled. Photos already processed were kept."
            } finally { progress.value = null }
        }
    }

    fun cancel() = job?.cancel()

    fun zipTo(dest: Uri) = viewModelScope.launch {
        val r = results.value ?: return@launch
        progress.value = BatchProgress(0, r.size, 0, "Creating ZIP")
        runCatching {
            withContext(Dispatchers.IO) {
                c.appContext.contentResolver.openOutputStream(dest)?.use { out ->
                    c.batch.zip(r.map { FileNamer.withExtension(it.displayName, "jpg") to c.library.file(it.fileName) }, out)
                } ?: error("Cannot write ZIP")
            }
        }.onSuccess { message.value = "ZIP saved (${r.size} photos)" }.onFailure { message.value = "ZIP failed: ${it.message}" }
        progress.value = null
    }

    fun saveToGallery() = viewModelScope.launch {
        val r = results.value ?: return@launch
        var n = 0
        r.forEach { item -> c.library.exportToDeviceGallery(item)?.let { uri -> n++; c.db.media().update(item.copy(galleryUri = uri.toString())) } }
        message.value = "$n photo(s) saved to Pictures/GeoProof Pro"
    }

    fun share() = results.value?.let { c.library.shareIntent(it, stripLocation = settings.value?.stripLocationOnShare == true, stripAll = false) }

    override fun onCleared() { tempFiles.forEach { it.delete() } }
}

@Composable
fun BatchScreen(ids: List<Long>, uris: List<Uri>, onBack: () -> Unit, onOpenGallery: () -> Unit) {
    val vm = appViewModel(key = "batch:${ids.hashCode()}:${uris.hashCode()}") { BatchViewModel(it, ids, uris) }
    val items by vm.items.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val custom by vm.custom.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val logo by vm.logo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val host = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) { msg?.let { host.showSnackbar(it); vm.message.value = null } }

    var kind by remember { mutableStateOf(BatchKind.FRAME) }
    var frameKey by remember { mutableStateOf("builtin:corporate_navy") }
    var templateId by remember { mutableStateOf(-1L) }
    var wmText by remember { mutableStateOf(settings?.profileOrganization ?: "") }
    var wmOpacity by remember { mutableStateOf(0.25f) }
    var wmTiled by remember { mutableStateOf(false) }
    var logoAnchor by remember { mutableStateOf(Anchor.TOP_RIGHT) }
    var keepLocation by remember { mutableStateOf(settings?.exifGps ?: true) }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let { u -> vm.zipTo(u) } }

    val wm = WatermarkConfig(mode = if (wmText.isBlank()) WatermarkMode.NONE else WatermarkMode.TEXT, text = wmText, opacity = wmOpacity, tiled = wmTiled)
    val doc: FrameDocument = when (kind) {
        BatchKind.FRAME -> FrameDocument(frameKey = frameKey, aspect = BuiltInFrames.get(frameKey.removePrefix("builtin:"))?.preferredAspect ?: com.geoproof.pro.frames.AspectChoice.ORIGINAL)
        BatchKind.TEMPLATE -> vm.template(templateId) ?: FrameDocument(frameKey = "none")
        BatchKind.WATERMARK -> FrameDocument(frameKey = "none", watermark = wm)
        BatchKind.LOGO -> FrameDocument(frameKey = "none", logo = LogoConfig(enabled = true, anchor = logoAnchor))
        BatchKind.BRANDING -> FrameDocument(frameKey = frameKey, logo = LogoConfig(enabled = true, anchor = logoAnchor), watermark = wm)
    }
    var res by remember { mutableStateOf(FrameResources()) }
    LaunchedEffect(doc.frameKey, doc.logo.path, logo) { res = vm.resourcesFor(doc, 1024) }

    Scaffold(topBar = { GpTopBar("Batch processing", onBack, subtitle = "${items.size} photo(s) · originals are preserved") }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(items.take(30)) { m -> FileThumb(File(context.filesDir, "library/" + (m.thumbFileName ?: m.fileName)), Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))) }
            }
            SectionHeader("Apply")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BatchKind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text(k.label) }) }
            }
            if (kind == BatchKind.FRAME || kind == BatchKind.BRANDING) {
                SectionHeader("Frame")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(custom) { a -> FilterChip(frameKey == "custom:${a.id}", { frameKey = "custom:${a.id}" }, label = { Text(a.name) }) }
                    items(BuiltInFrames.all) { f -> FilterChip(frameKey == "builtin:${f.key}", { frameKey = "builtin:${f.key}" }, label = { Text(f.name) }) }
                }
            }
            if (kind == BatchKind.TEMPLATE) {
                SectionHeader("Template")
                if (templates.isEmpty()) Text("No saved templates. Create one in the frame editor.", Modifier.padding(horizontal = 16.dp))
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    templates.forEach { t -> FilterChip(templateId == t.id, { templateId = t.id }, label = { Text(t.name) }) }
                }
            }
            if (kind == BatchKind.WATERMARK || kind == BatchKind.BRANDING) {
                SectionHeader("Watermark")
                OutlinedTextField(wmText, { wmText = it }, label = { Text("Watermark text") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                SliderRow("Opacity", wmOpacity, 0.05f..1f, "${(wmOpacity * 100).toInt()}%", onChange = { wmOpacity = it })
                SettingSwitch("Tile across photo", checked = wmTiled) { wmTiled = it }
            }
            if (kind == BatchKind.LOGO || kind == BatchKind.BRANDING) {
                SectionHeader("Logo")
                if (logo == null) Text("Set a logo in Settings → Profile & branding, or on the active project.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Anchor.entries.forEach { a -> FilterChip(logoAnchor == a, { logoAnchor = a }, label = { Text(a.label) }) }
                }
            }
            SettingSwitch("Keep GPS location in EXIF", "Only for photos that already contain a location", keepLocation) { keepLocation = it }
            preview?.let { p ->
                SectionHeader("Preview (first photo)")
                val (cw, ch) = FrameCompositor.canvasSize(doc, p.width, p.height, res, 1080)
                Canvas(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(260.dp)) {
                    val s = minOf(size.width / cw, size.height / ch)
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas
                        nc.save(); nc.translate((size.width - cw * s) / 2, 0f); nc.scale(s, s)
                        FrameCompositor.render(nc, cw, ch, doc, p, vm.previewValues(doc), res)
                        nc.restore()
                    }
                }
            }
            Button(onClick = { vm.start(doc, keepLocation) }, enabled = items.isNotEmpty() && results == null, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) { Text("Process ${items.size} photo(s)") }
            results?.let { r ->
                InfoCard(Modifier.padding(16.dp)) {
                    Text("${r.size} framed photo(s) created", style = MaterialTheme.typography.titleMedium)
                    Text("Saved in the GeoProof gallery (Framed). Originals are unchanged.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { zipLauncher.launch("GeoProof_batch_${System.currentTimeMillis() / 1000}.zip") }) { Text("Export ZIP") }
                        OutlinedButton(onClick = { vm.saveToGallery() }) { Text("Save to device gallery") }
                        OutlinedButton(onClick = { vm.share()?.let { context.startActivity(it) } }) { Text("Share") }
                        OutlinedButton(onClick = onOpenGallery) { Text("Open gallery") }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    progress?.let { p -> ProgressDialog("Processing", if (p.total == 0) null else p.done.toFloat() / p.total, "${p.done}/${p.total}" + (p.current?.let { " · $it" } ?: ""), onCancel = { vm.cancel() }) }
}
