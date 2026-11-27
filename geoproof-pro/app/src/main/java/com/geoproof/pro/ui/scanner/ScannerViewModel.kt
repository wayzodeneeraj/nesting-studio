package com.geoproof.pro.ui.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.db.ScanSessionEntity
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.ocr.OcrResult
import com.geoproof.pro.ocr.OcrScript
import com.geoproof.pro.pdf.ExportFormat
import com.geoproof.pro.pdf.PdfOptions
import com.geoproof.pro.pdf.PdfPageSource
import com.geoproof.pro.scanner.NQuad
import com.geoproof.pro.scanner.ScanAdjustments
import com.geoproof.pro.scanner.ScanMode
import com.geoproof.pro.scanner.ScanPage
import com.geoproof.pro.scanner.ScanProcessor
import com.geoproof.pro.scanner.ScanSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ScanBusy(val title: String, val progress: Float? = null, val detail: String? = null)

class ScannerViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _state = MutableStateFlow(ScanSessionState())
    val state = _state.asStateFlow()
    private val _busy = MutableStateFlow<ScanBusy?>(null)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    /** Active session found on start, not yet resumed or discarded. */
    private val _pendingResume = MutableStateFlow<ScanSessionEntity?>(null)
    val pendingResume = _pendingResume.asStateFlow()
    private val _version = MutableStateFlow(0)
    /** Bumped whenever a page's rendered preview changes (for image reloads). */
    val version = _version.asStateFlow()

    private var sessionId: Long? = null
    private var sessionDir: File = File(c.library.root, "scans/" + UUID.randomUUID().toString().take(12))
    private val persistMutex = Mutex()
    private var persistJob: Job? = null
    private val history = mutableMapOf<String, ArrayDeque<ScanPage>>()
    private val future = mutableMapOf<String, ArrayDeque<ScanPage>>()
    private var exportJob: Job? = null
    val savedScans = c.db.media().observeActive().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            c.db.scanSessions().latestActive()?.let { existing ->
                val st = decode(existing.stateJson)
                if (st != null && st.pages.isNotEmpty()) _pendingResume.value = existing
            }
        }
    }

    private fun decode(json: String) = runCatching { AppJson.decodeFromString(ScanSessionState.serializer(), json) }.getOrNull()

    fun resume() {
        val e = _pendingResume.value ?: return
        val st = decode(e.stateJson) ?: return
        sessionId = e.id
        val alive = st.pages.filter { File(it.originalPath).exists() }
        _state.value = st.copy(pages = alive)
        alive.firstOrNull()?.let { sessionDir = File(it.originalPath).parentFile ?: sessionDir }
        _pendingResume.value = null
        viewModelScope.launch { alive.forEach { p -> if (p.processedPath == null || !File(p.processedPath).exists()) renderPreview(p.id) } }
    }

    fun discardPending() {
        val e = _pendingResume.value ?: return
        _pendingResume.value = null
        viewModelScope.launch(Dispatchers.IO) {
            decode(e.stateJson)?.pages?.firstOrNull()?.let { File(it.originalPath).parentFile?.deleteRecursively() }
            c.db.scanSessions().delete(e.id)
        }
    }

    fun setMode(m: ScanMode) { _state.value = _state.value.copy(mode = m); persist() }
    fun setTitle(t: String) { _state.value = _state.value.copy(title = t); persist() }
    fun setProject(id: Long?) { _state.value = _state.value.copy(projectId = id); persist() }

    private fun persist() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch(Dispatchers.IO) {
            delay(300)
            persistMutex.withLock {
                val st = _state.value
                val json = AppJson.encodeToString(ScanSessionState.serializer(), st)
                val now = System.currentTimeMillis()
                val id = sessionId
                if (st.pages.isEmpty() && id == null) return@withLock
                if (id == null) sessionId = c.db.scanSessions().insert(ScanSessionEntity(title = st.title, stateJson = json, active = true, createdAt = now, updatedAt = now))
                else c.db.scanSessions().update(ScanSessionEntity(id = id, title = st.title, stateJson = json, active = true, createdAt = now, updatedAt = now))
            }
        }
    }

    fun page(id: String): ScanPage? = _state.value.pages.firstOrNull { it.id == id }

    private fun replacePage(p: ScanPage, record: Boolean = true) {
        val old = page(p.id)
        if (record && old != null && old != p) {
            history.getOrPut(p.id) { ArrayDeque() }.addLast(old)
            if ((history[p.id]?.size ?: 0) > 40) history[p.id]?.removeFirst()
            future[p.id]?.clear()
        }
        _state.value = _state.value.copy(pages = _state.value.pages.map { if (it.id == p.id) p else it })
        persist()
    }

    fun canUndo(id: String) = (history[id]?.isNotEmpty() == true)
    fun canRedo(id: String) = (future[id]?.isNotEmpty() == true)

    fun undo(id: String) {
        val prev = history[id]?.removeLastOrNull() ?: return
        page(id)?.let { future.getOrPut(id) { ArrayDeque() }.addLast(it) }
        replacePage(prev, record = false); renderPreviewAsync(id)
    }

    fun redo(id: String) {
        val next = future[id]?.removeLastOrNull() ?: return
        page(id)?.let { history.getOrPut(id) { ArrayDeque() }.addLast(it) }
        replacePage(next, record = false); renderPreviewAsync(id)
    }

    private fun newOriginalFile() = File(sessionDir.apply { mkdirs() }, "page_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")

    /** Add a captured photo as a new page; returns the page id after auto edge detection. */
    suspend fun addCapture(raw: File, replaceId: String? = null): String = withContext(Dispatchers.Default) {
        val dest = newOriginalFile()
        if (!raw.renameTo(dest)) { raw.copyTo(dest, true); raw.delete() }
        addFromFile(dest, replaceId)
    }

    private suspend fun addFromFile(dest: File, replaceId: String? = null): String = withContext(Dispatchers.Default) {
        val st = _state.value
        val s = settings.value
        val small = BitmapIO.decodeFile(dest, maxSide = 900)
        val quad = ScanProcessor.detect(small)?.quad ?: NQuad.inset(0.02f)
        small.recycle()
        val filter = if (st.mode == ScanMode.DOCUMENT || st.mode == ScanMode.MULTIPAGE) s?.defaultScanFilter ?: st.mode.defaultFilter else st.mode.defaultFilter
        val id: String
        if (replaceId != null && page(replaceId) != null) {
            val old = page(replaceId)!!
            id = replaceId
            replacePage(old.copy(originalPath = dest.absolutePath, quad = quad, rotation = 0, skewDeg = 0f, ocrText = null, ocrJson = null))
        } else {
            id = UUID.randomUUID().toString()
            val p = ScanPage(id = id, originalPath = dest.absolutePath, quad = quad, filter = filter)
            _state.value = _state.value.copy(pages = _state.value.pages + p)
            persist()
        }
        renderPreview(id)
        id
    }

    fun importImages(uris: List<Uri>, onDone: (List<String>) -> Unit = {}) = viewModelScope.launch {
        _busy.value = ScanBusy("Importing", 0f)
        val ids = mutableListOf<String>()
        uris.forEachIndexed { i, u ->
            runCatching {
                val dest = newOriginalFile()
                c.library.ensureSpace(10L * 1024 * 1024)
                withContext(Dispatchers.IO) {
                    // Decode + re-encode upright so later steps can ignore EXIF orientation.
                    val bmp = BitmapIO.decodeUri(c.appContext, u, maxSide = 4096)
                    BitmapIO.saveJpeg(bmp, dest, 95); bmp.recycle()
                }
                ids += addFromFile(dest)
            }.onFailure { _message.value = "Could not import an image: ${it.message}" }
            _busy.value = ScanBusy("Importing", (i + 1f) / uris.size)
        }
        _busy.value = null
        onDone(ids)
    }

    /** Combine: add pages from previously saved scans (images) or PDFs in the library. */
    fun combineFrom(items: List<MediaEntity>) = viewModelScope.launch {
        _busy.value = ScanBusy("Adding pages", 0f)
        items.forEachIndexed { i, m ->
            runCatching {
                val src = c.library.file(m.fileName)
                if (m.mimeType == "application/pdf") renderPdfPages(src).forEach { f -> addPrepared(f) }
                else if (m.mimeType.startsWith("image/")) {
                    val dest = newOriginalFile()
                    withContext(Dispatchers.IO) { val b = BitmapIO.decodeFile(src, maxSide = 4096); BitmapIO.saveJpeg(b, dest, 95); b.recycle() }
                    addPrepared(dest)
                }
            }.onFailure { _message.value = "Could not add ${m.displayName}: ${it.message}" }
            _busy.value = ScanBusy("Adding pages", (i + 1f) / items.size)
        }
        _busy.value = null
    }

    /** Pages from existing documents are already cropped: keep full frame and original look. */
    private suspend fun addPrepared(f: File) {
        val p = ScanPage(id = UUID.randomUUID().toString(), originalPath = f.absolutePath, quad = NQuad.FULL, filter = com.geoproof.pro.scanner.ScanFilter.ORIGINAL)
        _state.value = _state.value.copy(pages = _state.value.pages + p)
        persist()
        renderPreview(p.id)
    }

    private suspend fun renderPdfPages(pdf: File): List<File> = withContext(Dispatchers.IO) {
        val out = mutableListOf<File>()
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                for (i in 0 until r.pageCount) r.openPage(i).use { pg ->
                    val scale = 2200f / maxOf(pg.width, pg.height)
                    val bmp = Bitmap.createBitmap((pg.width * scale).toInt(), (pg.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    val f = newOriginalFile(); BitmapIO.saveJpeg(bmp, f, 92); bmp.recycle(); out += f
                }
            }
        }
        out
    }

    fun detectAgain(id: String) = viewModelScope.launch {
        val p = page(id) ?: return@launch
        val q = withContext(Dispatchers.Default) {
            val small = BitmapIO.decodeFile(File(p.originalPath), maxSide = 900)
            ScanProcessor.detect(small)?.quad.also { small.recycle() }
        }
        if (q == null) _message.value = "No document edges found — adjust the corners manually."
        updateQuad(id, q ?: NQuad.inset(0.02f))
    }

    fun updateQuad(id: String, q: NQuad) { page(id)?.let { replacePage(it.copy(quad = q)); renderPreviewAsync(id) } }
    fun setFilter(id: String, f: com.geoproof.pro.scanner.ScanFilter) { page(id)?.let { replacePage(it.copy(filter = f)); renderPreviewAsync(id) } }
    fun setAdjustments(id: String, a: ScanAdjustments) { page(id)?.let { replacePage(it.copy(adjustments = a)); renderPreviewAsync(id) } }
    fun rotate(id: String, delta: Int) { page(id)?.let { replacePage(it.copy(rotation = ((it.rotation + delta) % 360 + 360) % 360)); renderPreviewAsync(id) } }
    fun setSkew(id: String, deg: Float) { page(id)?.let { replacePage(it.copy(skewDeg = deg)); renderPreviewAsync(id) } }
    fun resetPage(id: String) { page(id)?.let { replacePage(it.copy(quad = NQuad.FULL, rotation = 0, skewDeg = 0f, filter = com.geoproof.pro.scanner.ScanFilter.ORIGINAL, adjustments = ScanAdjustments())); renderPreviewAsync(id) } }

    fun deletePage(id: String) {
        page(id)?.let { p -> viewModelScope.launch(Dispatchers.IO) { File(p.originalPath).delete(); p.processedPath?.let { File(it).delete() } } }
        _state.value = _state.value.copy(pages = _state.value.pages.filterNot { it.id == id })
        persist()
    }

    fun movePage(id: String, delta: Int) {
        val list = _state.value.pages.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        _state.value = _state.value.copy(pages = list)
        persist()
    }

    private val renderJobs = mutableMapOf<String, Job>()
    fun renderPreviewAsync(id: String) {
        renderJobs[id]?.cancel()
        renderJobs[id] = viewModelScope.launch { delay(120); renderPreview(id) }
    }

    /** Render a 1600 px preview to the session folder (used for thumbnails and the editor). */
    suspend fun renderPreview(id: String) = withContext(Dispatchers.Default) {
        val p = page(id) ?: return@withContext
        try {
            val bmp = ScanProcessor.render(p, _state.value.mode, maxSide = 1600)
            if (!isActive) { bmp.recycle(); return@withContext }
            val f = File(sessionDir.apply { mkdirs() }, "${p.id}_preview_${System.nanoTime()}.jpg")
            BitmapIO.saveJpeg(bmp, f, 88)
            bmp.recycle()
            val cur = page(id) ?: return@withContext
            cur.processedPath?.let { File(it).delete() }
            _state.value = _state.value.copy(pages = _state.value.pages.map { if (it.id == id) cur.copy(processedPath = f.absolutePath) else it })
            _version.value++
            persist()
        } catch (e: OutOfMemoryError) {
            _message.value = "Not enough memory to render the page."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) { _message.value = "Could not process page: ${e.message}" }
    }

    /** Deskew: estimate text-line angle on the corrected page (skew reset first). */
    fun autoDeskew(id: String) = viewModelScope.launch {
        val p = page(id) ?: return@launch
        _busy.value = ScanBusy("Straightening")
        val corr = withContext(Dispatchers.Default) {
            val b = ScanProcessor.render(p.copy(skewDeg = 0f, filter = com.geoproof.pro.scanner.ScanFilter.GRAYSCALE, adjustments = ScanAdjustments()), _state.value.mode, maxSide = 1400)
            ScanProcessor.estimateSkewCorrection(b).also { b.recycle() }
        }
        _busy.value = null
        if (corr == 0f) _message.value = "Page already looks straight (or has too little text to measure)."
        setSkew(id, corr)
    }

    /** Auto-rotate: text-line direction picks 0/180 vs 90/270; on-device OCR picks the upright one. */
    fun autoRotate(id: String) = viewModelScope.launch {
        val p = page(id) ?: return@launch
        _busy.value = ScanBusy("Detecting orientation")
        val best = withContext(Dispatchers.Default) {
            val b = ScanProcessor.render(p.copy(filter = com.geoproof.pro.scanner.ScanFilter.GRAYSCALE, adjustments = ScanAdjustments()), _state.value.mode, maxSide = 1400)
            val sideways = ScanProcessor.looksRotated90(b)
            val candidates = if (sideways) listOf(90, 270) else listOf(0, 180)
            val script = settings.value?.ocrScript ?: OcrScript.LATIN
            val scores = candidates.map { r -> val rb = BitmapIO.rotate(b, r); val s = runCatching { c.ocr.textScore(rb, script) }.getOrDefault(0); if (rb !== b) rb.recycle(); r to s }
            b.recycle()
            val top = scores.maxBy { it.second }
            if (top.second == 0) (if (sideways) 90 else 0) else top.first
        }
        _busy.value = null
        if (best == 0) _message.value = "Orientation looks correct." else rotate(id, best)
    }

    fun runOcr(script: OcrScript, onlyMissing: Boolean = false, then: () -> Unit = {}) = viewModelScope.launch {
        val pages = _state.value.pages.filter { !onlyMissing || it.ocrJson == null }
        if (pages.isEmpty()) { then(); return@launch }
        _busy.value = ScanBusy("Recognising text", 0f)
        try {
            pages.forEachIndexed { i, p ->
                _busy.value = ScanBusy("Recognising text", i.toFloat() / pages.size, "Page ${i + 1} of ${pages.size}")
                val bmp = withContext(Dispatchers.Default) { ScanProcessor.render(p, _state.value.mode, maxSide = 2600) }
                val r = c.ocr.recognize(bmp, script)
                bmp.recycle()
                page(p.id)?.let { cur -> replacePage(cur.copy(ocrText = r.text, ocrJson = AppJson.encodeToString(OcrResult.serializer(), r)), record = false) }
            }
            then()
        } catch (e: Exception) {
            _message.value = "Text recognition failed: ${e.message}"
        } finally { _busy.value = null }
    }

    fun ocrResult(p: ScanPage): OcrResult? = p.ocrJson?.let { runCatching { AppJson.decodeFromString(OcrResult.serializer(), it) }.getOrNull() }

    fun allText(): String = _state.value.pages.mapIndexedNotNull { i, p -> p.ocrText?.let { "— Page ${i + 1} —\n$it" } }.joinToString("\n\n")

    private fun pageSources(maxSide: Int): List<PdfPageSource> {
        val mode = _state.value.mode
        return _state.value.pages.map { p -> PdfPageSource({ ScanProcessor.render(p, mode, maxSide) }, ocrResult(p), mode.physicalMm) }
    }

    suspend fun estimate(options: PdfOptions): Long = withContext(Dispatchers.Default) {
        runCatching { c.pdfBuilder.estimateSize(pageSources(1600), options) }.getOrDefault(0L)
    }

    fun cancelExport() { exportJob?.cancel() }

    fun export(format: ExportFormat, options: PdfOptions, name: String, saveToDevice: Boolean, onDone: (List<MediaEntity>) -> Unit) {
        exportJob = viewModelScope.launch {
            val st = _state.value
            if (st.pages.isEmpty()) return@launch
            val baseName = FileNamer.sanitize(name).ifBlank { "Scan" }
            val results = mutableListOf<MediaEntity>()
            _busy.value = ScanBusy("Exporting", 0f)
            try {
                c.library.ensureSpace(st.pages.size * 4L * 1024 * 1024)
                val now = System.currentTimeMillis()
                val text = allText().ifBlank { null }
                when (format) {
                    ExportFormat.PDF -> {
                        val f = c.library.newFile(c.library.mediaDir, "pdf")
                        withContext(Dispatchers.Default) {
                            c.pdfBuilder.buildToFile(pageSources(com.geoproof.pro.scanner.ScanProcessor.MAX_OUTPUT_SIDE), options.copy(title = baseName), f,
                                onProgress = { d, t -> _busy.value = ScanBusy("Creating PDF", d.toFloat() / t, "Page $d of $t") }, isCancelled = { !isActive })
                        }
                        results += c.library.register(MediaEntity(type = MediaType.PDF, displayName = baseName, fileName = c.library.rel(f), mimeType = "application/pdf",
                            sizeBytes = f.length(), pageCount = st.pages.size, createdAt = now, modifiedAt = now, projectId = st.projectId, ocrText = text, source = "Scanner"), exportToGallery = saveToDevice)
                    }
                    ExportFormat.JPG, ExportFormat.PNG -> st.pages.forEachIndexed { i, p ->
                        _busy.value = ScanBusy("Saving images", i.toFloat() / st.pages.size, "Page ${i + 1} of ${st.pages.size}")
                        val f = c.library.newFile(c.library.mediaDir, format.ext)
                        withContext(Dispatchers.Default) {
                            val b = ScanProcessor.render(p, st.mode, ScanProcessor.MAX_OUTPUT_SIDE)
                            val scaled = BitmapIO.scaledCopy(b, options.quality.maxSidePx); b.recycle()
                            if (format == ExportFormat.PNG) BitmapIO.savePng(scaled, f) else BitmapIO.saveJpeg(scaled, f, options.quality.jpegQuality)
                            scaled.recycle()
                        }
                        val n = if (st.pages.size > 1) "${baseName}_p${i + 1}" else baseName
                        results += c.library.register(MediaEntity(type = MediaType.SCAN, displayName = n, fileName = c.library.rel(f), mimeType = format.mime,
                            sizeBytes = f.length(), createdAt = now, modifiedAt = now, projectId = st.projectId, ocrText = p.ocrText, source = "Scanner"), exportToGallery = saveToDevice)
                    }
                    ExportFormat.TXT -> {
                        val body = text ?: error("No recognised text yet. Run OCR first.")
                        val f = c.library.newFile(c.library.mediaDir, "txt")
                        withContext(Dispatchers.IO) { f.writeText(body) }
                        results += c.library.register(MediaEntity(type = MediaType.TEXT, displayName = baseName, fileName = c.library.rel(f), mimeType = "text/plain",
                            sizeBytes = f.length(), createdAt = now, modifiedAt = now, projectId = st.projectId, ocrText = body, source = "Scanner"), exportToGallery = saveToDevice)
                    }
                }
                onDone(results)
            } catch (e: kotlinx.coroutines.CancellationException) {
                _message.value = "Export cancelled"
            } catch (e: OutOfMemoryError) {
                _message.value = "Not enough memory. Try a lower quality setting."
            } catch (e: Exception) {
                _message.value = "Export failed: ${e.message}"
            } finally { _busy.value = null }
        }
    }

    fun shareIntent(items: List<MediaEntity>) = c.library.shareIntent(items, stripLocation = false, stripAll = false)

    /** Finish: remove the working session (exported files stay in the library). */
    fun finishSession() {
        val id = sessionId
        val dir = sessionDir
        _state.value = ScanSessionState()
        sessionId = null
        history.clear(); future.clear()
        sessionDir = File(c.library.root, "scans/" + UUID.randomUUID().toString().take(12))
        viewModelScope.launch(Dispatchers.IO) { id?.let { c.db.scanSessions().delete(it) }; dir.deleteRecursively() }
    }

    fun newRawFile(): File = File(c.library.captureDir, "scan_${System.currentTimeMillis()}.jpg")
    fun clearMessage() { _message.value = null }
    fun showMessage(m: String) { _message.value = m }
}
