package com.geoproof.pro.data.storage

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.data.db.AppDatabase
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.settings.SettingsRepository
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.imaging.ExifTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class StorageStats(val media: Long, val originals: Long, val thumbs: Long, val frames: Long, val work: Long, val cache: Long) {
    val total get() = media + originals + thumbs + frames + work + cache
}

/**
 * App-private media library (filesDir/library). Originals are never modified;
 * edits always produce new files. Copies can be exported to the shared device
 * gallery (Pictures/GeoProof Pro) or Downloads (PDF / TXT) via MediaStore.
 */
class MediaLibrary(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository) {
    val root: File = File(context.filesDir, "library").apply { mkdirs() }
    val mediaDir = File(root, "media").apply { mkdirs() }
    val originalsDir = File(root, "originals").apply { mkdirs() }
    val thumbsDir = File(root, "thumbs").apply { mkdirs() }
    val framesDir = File(root, "frames").apply { mkdirs() }
    val logosDir = File(root, "logos").apply { mkdirs() }
    val workDir = File(root, "work").apply { mkdirs() }
    private val shareDir get() = File(context.cacheDir, "share").apply { mkdirs() }
    val captureDir get() = File(context.cacheDir, "capture").apply { mkdirs() }

    fun file(rel: String) = File(root, rel)
    fun rel(f: File): String = f.relativeTo(root).path

    fun newFile(dir: File, ext: String): File = File(dir, "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext")

    fun extFor(mime: String): String = when (mime) {
        "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; "image/heic", "image/heif" -> "heic"
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "image/svg+xml" -> "svg"
        else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
    }

    suspend fun uniqueName(base: String): String = withContext(Dispatchers.IO) {
        FileNamer.unique(FileNamer.sanitize(base).ifBlank { "GeoProof" }, db.media().allNames().toSet())
    }

    /**
     * Register a file that already lives inside the library. Creates a thumbnail,
     * inserts the row and (optionally) exports a copy to the device gallery.
     */
    suspend fun register(draft: MediaEntity, exportToGallery: Boolean? = null): MediaEntity = withContext(Dispatchers.IO) {
        val f = file(draft.fileName)
        require(f.exists()) { "File missing: ${draft.fileName}" }
        var item = draft.copy(displayName = uniqueName(draft.displayName), sizeBytes = f.length())
        if (draft.mimeType.startsWith("image/") && (draft.width == 0 || draft.height == 0)) {
            val (w, h) = BitmapIO.boundsOriented(f)
            item = item.copy(width = w, height = h)
        }
        val thumb = newFile(thumbsDir, "jpg")
        val ok = when {
            item.mimeType.startsWith("image/") -> BitmapIO.writeThumbnail(f, thumb)
            item.mimeType == "application/pdf" -> renderPdfThumb(f, thumb)
            else -> false
        }
        if (ok) item = item.copy(thumbFileName = rel(thumb))
        val id = db.media().insert(item)
        item = item.copy(id = id)
        val export = exportToGallery ?: settings.current().saveToDeviceGallery
        if (export) exportToDeviceGallery(item)?.let { uri -> item = item.copy(galleryUri = uri.toString()); db.media().update(item) }
        item
    }

    private fun renderPdfThumb(pdf: File, dest: File): Boolean = runCatching {
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                if (r.pageCount == 0) return false
                r.openPage(0).use { page ->
                    val scale = 384f / maxOf(page.width, page.height)
                    val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    BitmapIO.saveJpeg(bmp, dest, 80)
                    bmp.recycle()
                }
            }
        }
        true
    }.getOrDefault(false)

    /** Export a copy to shared storage. Images → Pictures/GeoProof Pro, others → Download/GeoProof Pro. */
    suspend fun exportToDeviceGallery(item: MediaEntity, stripLocation: Boolean = false): Uri? = withContext(Dispatchers.IO) {
        val src = file(item.fileName)
        if (!src.exists()) return@withContext null
        val isImage = item.mimeType.startsWith("image/")
        val collection = if (isImage) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val name = FileNamer.withExtension(item.displayName, extFor(item.mimeType))
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (isImage) "Pictures/GeoProof Pro" else "Download/GeoProof Pro")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (isImage) put(MediaStore.Images.Media.DATE_TAKEN, item.createdAt)
        }
        val cr = context.contentResolver
        val uri = runCatching { cr.insert(collection, values) }.getOrNull() ?: return@withContext null
        try {
            val source = if (stripLocation && isImage) preparedCopy(item, stripLocation = true, stripAll = false) else src
            cr.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } } ?: error("No output stream")
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            runCatching { cr.delete(uri, null, null) }
            null
        }
    }

    /** Copy into the share cache with a friendly name, optionally removing metadata. */
    fun preparedCopy(item: MediaEntity, stripLocation: Boolean, stripAll: Boolean): File {
        val src = file(item.fileName)
        val dir = File(shareDir, UUID.randomUUID().toString().take(8)).apply { mkdirs() }
        val dest = File(dir, FileNamer.withExtension(FileNamer.sanitize(item.displayName).ifBlank { "GeoProof" }, extFor(item.mimeType)))
        src.copyTo(dest, overwrite = true)
        val exifCapable = item.mimeType == "image/jpeg" || item.mimeType == "image/png" || item.mimeType == "image/webp"
        if (exifCapable) {
            if (stripAll) ExifTools.stripSensitive(dest) else if (stripLocation) ExifTools.stripLocation(dest)
        }
        return dest
    }

    fun uriFor(f: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)

    fun shareIntent(items: List<MediaEntity>, stripLocation: Boolean, stripAll: Boolean): Intent {
        val uris = ArrayList(items.map { uriFor(preparedCopy(it, stripLocation, stripAll)) })
        val mime = items.map { it.mimeType }.distinct().let { if (it.size == 1) it[0] else if (it.all { m -> m.startsWith("image/") }) "image/*" else "*/*" }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        send.type = mime
        send.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share via")
    }

    fun shareFiles(files: List<File>, mime: String): Intent {
        val uris = ArrayList(files.map { uriFor(it) })
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        send.type = mime
        send.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share via")
    }

    fun openInViewerIntent(item: MediaEntity): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(file(item.fileName)), item.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Write a copy to a user-chosen document (Storage Access Framework). */
    suspend fun exportToUri(item: MediaEntity, dest: Uri, stripLocation: Boolean) = withContext(Dispatchers.IO) {
        val src = if (stripLocation) preparedCopy(item, stripLocation = true, stripAll = false) else file(item.fileName)
        context.contentResolver.openOutputStream(dest, "w")?.use { out -> src.inputStream().use { it.copyTo(out) } } ?: error("Cannot write to destination")
    }

    suspend fun rename(item: MediaEntity, newName: String): MediaEntity = withContext(Dispatchers.IO) {
        val clean = FileNamer.sanitize(newName)
        require(clean.isNotBlank()) { "Name cannot be empty" }
        val others = db.media().allNames().toMutableSet().apply { remove(item.displayName) }
        val updated = item.copy(displayName = FileNamer.unique(clean, others), modifiedAt = System.currentTimeMillis())
        db.media().update(updated)
        updated
    }

    suspend fun duplicate(item: MediaEntity): MediaEntity = withContext(Dispatchers.IO) {
        val src = file(item.fileName)
        val copy = newFile(mediaDir, src.extension.ifBlank { extFor(item.mimeType) })
        src.copyTo(copy)
        val orig = item.originalFileName?.let { o -> file(o).takeIf { it.exists() }?.let { s -> newFile(originalsDir, s.extension).also { s.copyTo(it) } } }
        register(item.copy(id = 0, fileName = rel(copy), originalFileName = orig?.let { rel(it) }, thumbFileName = null, galleryUri = null,
            displayName = "${item.displayName} copy", createdAt = System.currentTimeMillis(), modifiedAt = System.currentTimeMillis(), favorite = false), exportToGallery = false)
    }

    suspend fun moveToBin(ids: List<Long>) = db.media().moveToBin(ids, System.currentTimeMillis())
    suspend fun restore(ids: List<Long>) = db.media().restore(ids)

    suspend fun deleteForever(items: List<MediaEntity>, alsoGalleryCopy: Boolean) = withContext(Dispatchers.IO) {
        for (it in items) {
            listOfNotNull(it.fileName, it.originalFileName, it.thumbFileName).forEach { r -> file(r).delete() }
            if (alsoGalleryCopy) it.galleryUri?.let { u -> runCatching { context.contentResolver.delete(Uri.parse(u), null, null) } }
            db.media().delete(it)
        }
    }

    /** Permanently remove recycle-bin items older than the retention period (0 = keep until emptied). */
    suspend fun purgeExpired(retentionDays: Int): Int {
        if (retentionDays <= 0) return 0
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 3600 * 1000
        val old = db.media().binOlderThan(cutoff)
        deleteForever(old, alsoGalleryCopy = false)
        return old.size
    }

    /** Copy a picked image into the library (the source is never modified). */
    suspend fun importImage(uri: Uri, projectId: Long?): MediaEntity = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val mime = cr.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
        val dest = newFile(mediaDir, extFor(mime))
        cr.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } } ?: error("Cannot read the selected image")
        val (w, h) = BitmapIO.boundsOriented(dest)
        require(w > 0 && h > 0) { "Unsupported image format" }
        val latLon = ExifTools.readLatLong(dest)
        val now = System.currentTimeMillis()
        val base = queryDisplayName(uri)?.substringBeforeLast('.') ?: "Imported"
        register(MediaEntity(
            type = MediaType.PHOTO, displayName = base, fileName = rel(dest), mimeType = mime, sizeBytes = dest.length(),
            width = w, height = h, createdAt = now, modifiedAt = now, projectId = projectId,
            latitude = latLon?.get(0), longitude = latLon?.get(1), locationProvider = latLon?.let { "exif" }, source = "Import",
        ), exportToGallery = false)
    }

    fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Copy any picked file to a temp file (for PDF tools etc.). */
    suspend fun copyToWork(uri: Uri, ext: String): File = withContext(Dispatchers.IO) {
        val f = newFile(workDir, ext)
        context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: error("Cannot read file")
        f
    }

    suspend fun saveLogo(uri: Uri): String = withContext(Dispatchers.IO) {
        val bmp = BitmapIO.decodeUri(context, uri, maxSide = 1024)
        val f = newFile(logosDir, "png")
        BitmapIO.savePng(bmp, f)
        bmp.recycle()
        f.absolutePath
    }

    private fun dirSize(f: File): Long = if (!f.exists()) 0 else f.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    suspend fun stats(): StorageStats = withContext(Dispatchers.IO) {
        StorageStats(dirSize(mediaDir), dirSize(originalsDir), dirSize(thumbsDir), dirSize(framesDir) + dirSize(logosDir), dirSize(workDir), dirSize(context.cacheDir))
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Delete preserved originals (edited files are kept). */
    suspend fun clearOriginals(): Int = withContext(Dispatchers.IO) {
        val items = db.media().everything().filter { it.originalFileName != null }
        items.forEach { file(it.originalFileName!!).delete(); db.media().update(it.copy(originalFileName = null)) }
        items.size
    }

    /** Space the app can actually allocate (includes cache the system may clear). */
    fun freeSpaceBytes(): Long = runCatching {
        val sm = context.getSystemService(android.os.storage.StorageManager::class.java)
        sm.getAllocatableBytes(sm.getUuidForPath(context.filesDir))
    }.getOrElse { context.filesDir.usableSpace }

    /** Guard against writing large files when the device is nearly full. */
    fun ensureSpace(neededBytes: Long) {
        val free = freeSpaceBytes()
        if (free < neededBytes + 50L * 1024 * 1024) throw LowStorageException(free)
    }
}

class LowStorageException(val freeBytes: Long) : Exception("Not enough free storage on the device. Free some space and try again.")
