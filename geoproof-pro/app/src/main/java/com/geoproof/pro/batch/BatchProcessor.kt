package com.geoproof.pro.batch

import com.geoproof.pro.data.db.AppDatabase
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.storage.MediaLibrary
import com.geoproof.pro.frames.FieldResolver
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.frames.PhotoMeta
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.imaging.ExifTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

data class BatchProgress(val done: Int, val total: Int, val failed: Int, val current: String?)

/**
 * Applies one frame / watermark / logo / branding template to many photos.
 * Source photos are untouched; results are new FRAMED_PHOTO items. Cancellable
 * between items (coroutine cancellation).
 */
class BatchProcessor(private val db: AppDatabase, private val library: MediaLibrary) {
    suspend fun run(
        items: List<MediaEntity>,
        doc: FrameDocument,
        res: FrameResources,
        settings: AppSettings,
        keepExifLocation: Boolean,
        onProgress: (BatchProgress) -> Unit,
    ): List<MediaEntity> = withContext(Dispatchers.Default) {
        val results = mutableListOf<MediaEntity>()
        var failed = 0
        items.forEachIndexed { i, item ->
            coroutineContext.ensureActive()
            onProgress(BatchProgress(i, items.size, failed, item.displayName))
            try {
                val src = library.file(item.fileName)
                library.ensureSpace(src.length() * 2)
                val photo = BitmapIO.decodeFile(src, maxSide = 4096)
                val project = item.projectId?.let { db.projects().get(it) }
                val meta = PhotoMeta(item.createdAt, item.latitude, item.longitude, item.address, item.referenceNo, item.remarks)
                val values = FieldResolver.resolve(doc, settings, project, meta)
                val out = FrameCompositor.renderToBitmap(doc, photo, values, res)
                photo.recycle()
                val f = library.newFile(library.mediaDir, "jpg")
                BitmapIO.saveJpeg(out, f, settings.jpegQuality)
                out.recycle()
                val fix = if (keepExifLocation && item.latitude != null && item.longitude != null) com.geoproof.pro.location.LocationFix(
                    item.latitude, item.longitude, item.accuracyM, item.altitudeM, item.locationProvider ?: "exif",
                    item.locationTime ?: item.createdAt, 0L) else null
                ExifTools.writeOutputExif(f, runCatching { androidx.exifinterface.media.ExifInterface(src.absolutePath) }.getOrNull(),
                    ExifTools.OutputExif(item.createdAt, fix, null, writeGps = fix != null))
                val now = System.currentTimeMillis()
                results += library.register(item.copy(
                    id = 0, type = MediaType.FRAMED_PHOTO, displayName = "${item.displayName}_framed", fileName = library.rel(f),
                    mimeType = "image/jpeg", originalFileName = null, thumbFileName = null, galleryUri = null, favorite = false,
                    createdAt = now, modifiedAt = now, source = "Batch", deletedAt = null, hidden = false,
                    latitude = fix?.latitude, longitude = fix?.longitude,
                ), exportToGallery = false)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                failed++
            }
        }
        onProgress(BatchProgress(items.size, items.size, failed, null))
        results
    }

    /** Write files into a ZIP stream with unique entry names. */
    suspend fun zip(files: List<Pair<String, File>>, out: OutputStream) = withContext(Dispatchers.IO) {
        val used = mutableSetOf<String>()
        ZipOutputStream(out.buffered()).use { zos ->
            for ((name, f) in files) {
                coroutineContext.ensureActive()
                var entry = name; var k = 2
                while (!used.add(entry)) { entry = name.substringBeforeLast('.') + " ($k)." + name.substringAfterLast('.'); k++ }
                zos.putNextEntry(ZipEntry(entry))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }
}
