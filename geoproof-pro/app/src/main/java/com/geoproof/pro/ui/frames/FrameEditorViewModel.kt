package com.geoproof.pro.ui.frames

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.FrameTemplateEntity
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.frames.AspectChoice
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.frames.CustomFrameMode
import com.geoproof.pro.frames.FieldResolver
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.frames.PhotoMeta
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.imaging.ExifTools
import com.geoproof.pro.location.LocationFix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class EditLayer(val label: String) { PHOTO("Photo"), FRAME("Frame"), TEXT("Text"), LOGO("Logo"), WATERMARK("Watermark") }

class FrameEditorViewModel(
    private val c: AppContainer,
    private val mediaId: Long,
    templateId: Long,
    frameKey: String?,
    imageUri: String?,
) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val customFrames = c.db.frameAssets().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _doc = MutableStateFlow(FrameDocument())
    val doc = _doc.asStateFlow()
    private val _photo = MutableStateFlow<Bitmap?>(null)
    val photo = _photo.asStateFlow()
    private val _isSample = MutableStateFlow(false)
    val isSample = _isSample.asStateFlow()
    private val _res = MutableStateFlow(FrameResources())
    val res = _res.asStateFlow()
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val exported = MutableStateFlow<MediaEntity?>(null)
    private val undoStack = ArrayDeque<FrameDocument>()
    private val redoStack = ArrayDeque<FrameDocument>()
    val canUndo = MutableStateFlow(false)
    val canRedo = MutableStateFlow(false)

    private var sourceItem: MediaEntity? = null
    private var sourceUri: Uri? = imageUri?.let { Uri.parse(it) }
    private var sourceFile: File? = null
    var project: ProjectEntity? = null; private set
    var meta = PhotoMeta(System.currentTimeMillis()); private set

    init {
        viewModelScope.launch {
            val s = c.settings.current()
            val start = when {
                templateId > 0 -> c.db.frameTemplates().get(templateId)?.let { runCatching { AppJson.decodeFromString(FrameDocument.serializer(), it.configJson) }.getOrNull() }
                frameKey != null -> FrameDocument(frameKey = frameKey, aspect = BuiltInFrames.get(frameKey.removePrefix("builtin:"))?.preferredAspect ?: AspectChoice.ORIGINAL)
                else -> null
            } ?: FrameDocument(frameKey = s.activeFrameKey.takeIf { it.startsWith("builtin:") } ?: "builtin:corporate_navy")
            _doc.value = start
            loadPhoto()
            loadResources(start)
        }
    }

    private suspend fun loadPhoto() = withContext(Dispatchers.IO) {
        if (mediaId > 0) c.db.media().get(mediaId)?.let { m ->
            sourceItem = m
            sourceFile = c.library.file(m.fileName)
            project = m.projectId?.let { c.db.projects().get(it) }
            meta = PhotoMeta(m.createdAt, m.latitude, m.longitude, m.address, m.referenceNo, m.remarks)
        }
        val s = c.settings.current()
        if (project == null) project = s.activeProjectId?.let { c.db.projects().get(it) }
        val bmp: Bitmap? = when {
            sourceFile != null -> runCatching { BitmapIO.decodeFile(sourceFile!!, maxSide = 2048) }.getOrNull()
            sourceUri != null -> runCatching {
                // Real metadata from the picked file (EXIF date / GPS) — read only.
                c.appContext.contentResolver.openInputStream(sourceUri!!)?.use { input ->
                    val e = ExifInterface(input)
                    val ll = e.latLong
                    val t = ExifTools.readDateTime(e)
                    meta = PhotoMeta(t ?: System.currentTimeMillis(), ll?.get(0), ll?.get(1))
                }
                BitmapIO.decodeUri(c.appContext, sourceUri!!, maxSide = 2048)
            }.getOrNull()
            else -> null
        }
        if (bmp == null) { _isSample.value = true; _photo.value = SamplePhoto.draw(1600, 1200); if (sourceFile != null || sourceUri != null) message.value = "Could not open the photo." }
        else _photo.value = bmp
    }

    private suspend fun logoFor(d: FrameDocument): Bitmap? = withContext(Dispatchers.IO) {
        val s = c.settings.current()
        (d.logo.path ?: project?.logoPath ?: s.profileLogoPath)?.let { p -> File(p).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) } }
    }

    private suspend fun loadResources(d: FrameDocument, maxSide: Int = 2048) {
        val custom = d.customId?.let { id -> c.db.frameAssets().get(id)?.let { runCatching { c.customFrames.load(it, maxSide) }.getOrNull() } }
        _res.value = FrameResources(custom, logoFor(d))
    }

    fun values(d: FrameDocument) = settings.value?.let { FieldResolver.resolve(d, it, project, meta) } ?: emptyMap()

    fun set(d: FrameDocument, record: Boolean = true) {
        if (d == _doc.value) return
        if (record) { undoStack.addLast(_doc.value); if (undoStack.size > 60) undoStack.removeFirst(); redoStack.clear() }
        _doc.value = d
        canUndo.value = undoStack.isNotEmpty(); canRedo.value = redoStack.isNotEmpty()
    }

    /** Record a completed gesture as one undo step. */
    fun gestureFinished(before: FrameDocument) {
        if (before == _doc.value) return
        undoStack.addLast(before); redoStack.clear()
        canUndo.value = true; canRedo.value = false
    }

    fun live(d: FrameDocument) { _doc.value = d }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_doc.value); _doc.value = prev
        canUndo.value = undoStack.isNotEmpty(); canRedo.value = true
        viewModelScope.launch { loadResources(prev) }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_doc.value); _doc.value = next
        canUndo.value = true; canRedo.value = redoStack.isNotEmpty()
        viewModelScope.launch { loadResources(next) }
    }

    fun setFrame(key: String) = viewModelScope.launch {
        val cur = _doc.value
        var d = cur.copy(frameKey = key, frameTransform = com.geoproof.pro.frames.LayerTransform())
        if (key.startsWith("builtin:")) BuiltInFrames.get(key.removePrefix("builtin:"))?.let { if (cur.aspect == AspectChoice.ORIGINAL || !cur.isBuiltIn) d = d.copy(aspect = it.preferredAspect) }
        if (key.startsWith("custom:")) {
            val asset = key.removePrefix("custom:").toLongOrNull()?.let { c.db.frameAssets().get(it) }
            d = d.copy(aspect = AspectChoice.ORIGINAL, customMode = if (asset?.mimeType == "image/jpeg") CustomFrameMode.BACKGROUND else CustomFrameMode.OVERLAY)
        }
        set(d)
        loadResources(d)
    }

    fun setLogo(uri: Uri) = viewModelScope.launch {
        val p = c.library.saveLogo(uri)
        val d = _doc.value.copy(logo = _doc.value.logo.copy(path = p, enabled = true))
        set(d); loadResources(d)
    }

    fun clearLogoOverride() = viewModelScope.launch { val d = _doc.value.copy(logo = _doc.value.logo.copy(path = null)); set(d); loadResources(d) }

    fun saveTemplate(name: String) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        c.db.frameTemplates().insert(FrameTemplateEntity(name = name.ifBlank { "Template" }, configJson = AppJson.encodeToString(FrameDocument.serializer(), _doc.value), createdAt = now, updatedAt = now))
        message.value = "Template \"$name\" saved"
    }

    fun replacePhoto(uri: Uri) = viewModelScope.launch {
        sourceUri = uri; sourceFile = null; sourceItem = null; _isSample.value = false
        loadPhoto()
    }

    /** Render at full resolution and save as a new library item. The source photo is untouched. */
    fun export() = viewModelScope.launch {
        if (_isSample.value) { message.value = "Choose a photo first"; return@launch }
        busy.value = "Rendering full resolution…"
        try {
            val s = c.settings.current()
            val d = _doc.value
            val item = withContext(Dispatchers.Default) {
                val full = when {
                    sourceFile != null -> BitmapIO.decodeFile(sourceFile!!, maxSide = 4096)
                    sourceUri != null -> BitmapIO.decodeUri(c.appContext, sourceUri!!, maxSide = 4096)
                    else -> error("No photo")
                }
                c.library.ensureSpace(20L * 1024 * 1024)
                val custom = d.customId?.let { id -> c.db.frameAssets().get(id)?.let { c.customFrames.load(it, 4096) } }
                val out = FrameCompositor.renderToBitmap(d, full, values(d), FrameResources(custom, _res.value.logo))
                full.recycle()
                val f = c.library.newFile(c.library.mediaDir, "jpg")
                BitmapIO.saveJpeg(out, f, s.jpegQuality)
                val w = out.width; val h = out.height
                out.recycle()
                val keepGps = s.exifGps && meta.latitude != null && meta.longitude != null
                val fix = if (keepGps) LocationFix(meta.latitude!!, meta.longitude!!, sourceItem?.accuracyM, sourceItem?.altitudeM, sourceItem?.locationProvider ?: "exif", sourceItem?.locationTime ?: meta.timeMillis, 0) else null
                ExifTools.writeOutputExif(f, sourceFile?.let { runCatching { ExifInterface(it.absolutePath) }.getOrNull() }, ExifTools.OutputExif(meta.timeMillis, fix, null, keepGps))
                val now = System.currentTimeMillis()
                val base = sourceItem?.displayName ?: sourceUri?.let { c.library.queryDisplayName(it)?.substringBeforeLast('.') } ?: "Framed"
                c.library.register(MediaEntity(
                    type = MediaType.FRAMED_PHOTO, displayName = "${base}_framed", fileName = c.library.rel(f), mimeType = "image/jpeg", sizeBytes = f.length(),
                    width = w, height = h, createdAt = now, modifiedAt = now, projectId = sourceItem?.projectId ?: project?.id,
                    latitude = if (keepGps) meta.latitude else null, longitude = if (keepGps) meta.longitude else null, address = if (keepGps) meta.address else null,
                    locationProvider = fix?.provider, referenceNo = meta.referenceNo, remarks = d.values.remarks ?: meta.remarks, source = "Frame editor",
                ))
            }
            exported.value = item
            message.value = "Saved \"${item.displayName}\""
        } catch (e: OutOfMemoryError) {
            message.value = "Not enough memory to render this photo."
        } catch (e: Exception) {
            message.value = "Export failed: ${e.message}"
        } finally { busy.value = null }
    }

    fun shareIntent(item: MediaEntity) = c.library.shareIntent(listOf(item), stripLocation = settings.value?.stripLocationOnShare == true, stripAll = false)
}
