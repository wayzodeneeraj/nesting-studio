package com.geoproof.pro.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.storage.CaptureInput
import com.geoproof.pro.data.storage.LowStorageException
import com.geoproof.pro.frames.AspectChoice
import com.geoproof.pro.frames.BuiltInFrames
import com.geoproof.pro.frames.CustomFrameMode
import com.geoproof.pro.frames.DynamicField
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.location.AddressInfo
import com.geoproof.pro.location.LocationFix
import com.geoproof.pro.location.LocationState
import com.geoproof.pro.stamp.StampField
import com.geoproof.pro.stamp.StampStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Everything captured at the instant the shutter is pressed. */
data class CaptureSnapshot(
    val time: Long,
    val mode: CameraMode,
    val fix: LocationFix?,
    val bearing: Float?,
    val address: AddressInfo?,
    val project: ProjectEntity?,
    val remarks: String,
    val settings: AppSettings,
    val frameDoc: FrameDocument?,
    val frameRes: FrameResources?,
    val stampLogo: Bitmap?,
    val map: Bitmap?,
)

data class CameraUi(
    val processing: Int = 0,
    val message: String? = null,
    val lastSaved: MediaEntity? = null,
    val addressStatus: String? = null,
)

class CameraViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val location: StateFlow<LocationState> = c.location.state
    val heading: StateFlow<Float?> = c.compass.heading
    val projects = c.db.projects().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val activeProject: StateFlow<ProjectEntity?> = combine(settings, projects) { s, ps -> ps.firstOrNull { it.id == s?.activeProjectId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val recent = c.db.media().observeRecent(1).map { it.firstOrNull() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _ui = MutableStateFlow(CameraUi())
    val ui = _ui.asStateFlow()
    private val _address = MutableStateFlow<AddressInfo?>(null)
    val address = _address.asStateFlow()
    private val _map = MutableStateFlow<Bitmap?>(null)
    val map = _map.asStateFlow()
    private val _stampLogo = MutableStateFlow<Bitmap?>(null)
    val stampLogo = _stampLogo.asStateFlow()
    private val _frameDoc = MutableStateFlow<FrameDocument?>(null)
    val frameDoc = _frameDoc.asStateFlow()
    private val _frameRes = MutableStateFlow(FrameResources())
    val frameRes = _frameRes.asStateFlow()
    val frameTemplates = c.db.frameTemplates().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val customFrames = c.db.frameAssets().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var resolvedAt: LocationFix? = null
    private var mapAt: LocationFix? = null

    init {
        // Address and map lookups follow real fixes only, and only when the user enabled them.
        viewModelScope.launch {
            location.collect { st ->
                val fix = (st as? LocationState.Fixed)?.fix ?: return@collect
                c.compass.updateDeclination(fix)
                val s = settings.value ?: return@collect
                if (s.addressLookup && (resolvedAt == null || distance(resolvedAt!!, fix) > 25.0)) {
                    resolvedAt = fix
                    _ui.value = _ui.value.copy(addressStatus = "Looking up address…")
                    val a = c.address.resolve(fix.latitude, fix.longitude)
                    _address.value = a
                    _ui.value = _ui.value.copy(addressStatus = if (a == null) "Address unavailable (offline or no geocoder)" else null)
                }
                val needsMap = s.stampConfig.showMapThumbnail || s.stampConfig.style == StampStyle.MAP
                if (s.onlineMaps && needsMap && (mapAt == null || distance(mapAt!!, fix) > 40.0)) {
                    mapAt = fix
                    _map.value = runCatching { c.mapTiles.thumbnail(fix.latitude, fix.longitude, s.mapTileUrl) }.getOrNull()
                }
            }
        }
        viewModelScope.launch {
            combine(settings.filterNotNull(), activeProject) { s, p -> s.stampConfig.logoPath ?: p?.logoPath ?: s.profileLogoPath }
                .distinctUntilChanged().collect { path -> _stampLogo.value = loadBitmap(path) }
        }
        viewModelScope.launch {
            combine(settings.filterNotNull().map { it.activeFrameKey }.distinctUntilChanged(), activeProject, customFrames) { key, p, _ -> key to p }
                .collect { (key, p) -> loadFrame(key, p) }
        }
        viewModelScope.launch {
            settings.filterNotNull().map { it.addressLookup }.distinctUntilChanged().collect { on -> if (!on) { _address.value = null; resolvedAt = null } }
        }
    }

    private fun distance(a: LocationFix, b: LocationFix): Double {
        val r = FloatArray(1)
        android.location.Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, r)
        return r[0].toDouble()
    }

    private suspend fun loadBitmap(path: String?): Bitmap? = withContext(Dispatchers.IO) {
        path?.let { p -> File(p).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) } }
    }

    private suspend fun loadFrame(key: String, project: ProjectEntity?) {
        val doc: FrameDocument = when {
            key.startsWith("template:") -> key.removePrefix("template:").toLongOrNull()?.let { c.db.frameTemplates().get(it) }
                ?.let { runCatching { AppJson.decodeFromString(FrameDocument.serializer(), it.configJson) }.getOrNull() } ?: FrameDocument()
            key.startsWith("custom:") -> FrameDocument(frameKey = key, customMode = CustomFrameMode.OVERLAY, backgroundColor = 0xFF000000)
            key.startsWith("builtin:") -> FrameDocument(frameKey = key, aspect = BuiltInFrames.get(key.removePrefix("builtin:"))?.preferredAspect ?: AspectChoice.ORIGINAL)
            else -> FrameDocument(frameKey = "none")
        }
        val custom = doc.customId?.let { id -> c.db.frameAssets().get(id)?.let { runCatching { c.customFrames.load(it, maxSide = 2048) }.getOrNull() } }
        val s = settings.value
        val logo = loadBitmap(doc.logo.path ?: project?.logoPath ?: s?.profileLogoPath)
        _frameRes.value = FrameResources(custom, logo)
        _frameDoc.value = doc
    }

    /** Frame doc with a concrete aspect for live capture so preview and output match exactly. */
    fun cameraFrameDoc(doc: FrameDocument, portrait: Boolean, wide: Boolean): FrameDocument {
        if (doc.aspect != AspectChoice.ORIGINAL) return doc
        if (doc.isCustom && doc.customMode == CustomFrameMode.OVERLAY && _frameRes.value.customFrame != null) return doc
        val a = when {
            portrait && wide -> AspectChoice.STORY_9_16
            portrait -> AspectChoice.PORTRAIT_3_4
            wide -> AspectChoice.LANDSCAPE_16_9
            else -> AspectChoice.LANDSCAPE_4_3
        }
        return doc.copy(aspect = a)
    }

    fun frameUsesLocation(doc: FrameDocument?): Boolean {
        doc ?: return false
        val fields = (BuiltInFrames.get(doc.builtInKey)?.fields ?: emptyList()) + (doc.frameFields ?: emptyList()) + (if (doc.textBlock.enabled) doc.textBlock.fields else emptyList())
        return fields.any { it == DynamicField.LOCATION || it == DynamicField.LATITUDE || it == DynamicField.LONGITUDE }
    }

    fun stampNeedsLocation(s: AppSettings) = s.stampConfig.fields.any { it.fromGps }

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(transform) }

    fun setMode(m: CameraMode) = update { it.copy(defaultCameraMode = m) }
    fun setActiveProject(id: Long?) = update { it.copy(activeProjectId = id) }
    fun setRemarks(r: String) = update { it.copy(stampRemarks = r) }
    fun setFrameKey(k: String) = update { it.copy(activeFrameKey = k) }

    fun startLocation() { c.location.start(); c.compass.start() }
    fun stopLocation() { c.location.stop(); c.compass.stop() }
    fun setDisplayRotation(r: Int) { c.compass.displayRotation = r }

    fun newRawFile(): File = File(c.library.captureDir, "raw_${System.currentTimeMillis()}.jpg")

    fun snapshot(mode: CameraMode, acceptedFix: LocationFix?, portrait: Boolean, wide: Boolean): CaptureSnapshot? {
        val s = settings.value ?: return null
        val doc = frameDoc.value?.let { cameraFrameDoc(it, portrait, wide) }
        return CaptureSnapshot(
            time = System.currentTimeMillis(), mode = mode, fix = acceptedFix, bearing = if (acceptedFix != null) heading.value else null,
            address = if (acceptedFix != null) address.value else null, project = activeProject.value, remarks = s.stampRemarks,
            settings = s, frameDoc = doc, frameRes = frameRes.value, stampLogo = stampLogo.value, map = if (acceptedFix != null) map.value else null,
        )
    }

    fun process(raw: File, snap: CaptureSnapshot) {
        _ui.value = _ui.value.copy(processing = _ui.value.processing + 1)
        viewModelScope.launch {
            try {
                val item = c.captureProcessor.process(CaptureInput(
                    rawFile = raw, mode = snap.mode, settings = snap.settings, timestamp = snap.time, fix = snap.fix,
                    bearingDeg = snap.bearing, address = snap.address, project = snap.project, remarks = snap.remarks,
                    stampLogo = snap.stampLogo, mapThumb = snap.map, frameDoc = snap.frameDoc, frameRes = snap.frameRes,
                ))
                _ui.value = _ui.value.copy(lastSaved = item, message = null)
            } catch (e: LowStorageException) {
                _ui.value = _ui.value.copy(message = e.message)
            } catch (e: OutOfMemoryError) {
                _ui.value = _ui.value.copy(message = "Not enough memory to process this photo. Try a lower resolution in camera settings.")
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "Could not save photo: ${e.message}")
            } finally {
                _ui.value = _ui.value.copy(processing = (_ui.value.processing - 1).coerceAtLeast(0))
            }
        }
    }

    fun importImages(uris: List<android.net.Uri>, onDone: (List<MediaEntity>) -> Unit) = viewModelScope.launch {
        val items = uris.mapNotNull { runCatching { c.library.importImage(it, activeProject.value?.id) }.getOrNull() }
        if (items.size < uris.size) _ui.value = _ui.value.copy(message = "${uris.size - items.size} image(s) could not be imported")
        onDone(items)
    }

    fun error(msg: String) { _ui.value = _ui.value.copy(message = msg) }
    fun clearMessage() { _ui.value = _ui.value.copy(message = null) }
}
