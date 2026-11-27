package com.geoproof.pro.frames

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.caverock.androidsvg.SVG
import com.geoproof.pro.data.db.AppDatabase
import com.geoproof.pro.data.db.FrameAssetEntity
import com.geoproof.pro.data.storage.MediaLibrary
import com.geoproof.pro.imaging.BitmapIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Imports and loads user frames. Raster frames keep their alpha channel
 * (ARGB_8888). SVGs are rendered by AndroidSVG, which does not execute scripts;
 * no external resource resolver is registered, so SVGs cannot fetch remote or
 * local files.
 */
class CustomFrameStore(private val context: Context, private val db: AppDatabase, private val library: MediaLibrary) {
    companion object {
        const val MAX_BYTES = 15L * 1024 * 1024
        val SUPPORTED_MIME = arrayOf("image/png", "image/webp", "image/jpeg", "image/svg+xml")
    }

    suspend fun import(uri: Uri, name: String?, category: String = FrameCategory.CUSTOM.name): FrameAssetEntity = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val display = library.queryDisplayName(uri) ?: uri.lastPathSegment
        val tmp = library.newFile(library.workDir, "frame")
        cr.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var total = 0L
                while (true) { val n = input.read(buf); if (n < 0) break; total += n; require(total <= MAX_BYTES) { "Frame file is too large (max 15 MB)" }; out.write(buf, 0, n) }
            }
        } ?: error("Cannot read the selected file")
        try {
            // Trust the content itself over the declared type / file name.
            val mime = sniff(tmp) ?: cr.getType(uri)?.takeIf { it in SUPPORTED_MIME } ?: when (display?.substringAfterLast('.', "")?.lowercase()) {
                "png" -> "image/png"; "webp" -> "image/webp"; "jpg", "jpeg" -> "image/jpeg"; "svg" -> "image/svg+xml"; else -> ""
            }
            require(mime in SUPPORTED_MIME) { "Unsupported frame format. Use PNG, WebP, JPG or SVG." }
            val dest = library.newFile(library.framesDir, library.extFor(mime))
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, true) }
            try {
                val (w, h, alpha) = inspect(dest, mime)
                val entity = FrameAssetEntity(
                    name = (name ?: display?.substringBeforeLast('.'))?.takeIf { it.isNotBlank() } ?: "My frame",
                    category = category, filePath = library.rel(dest), mimeType = mime, width = w, height = h,
                    hasTransparency = alpha, createdAt = System.currentTimeMillis(),
                )
                entity.copy(id = db.frameAssets().insert(entity))
            } catch (e: Exception) { dest.delete(); throw e }
        } finally { tmp.delete() }
    }

    /** Identify PNG / JPEG / WebP / SVG from the first bytes of the file. */
    internal fun sniff(f: File): String? {
        val head = ByteArray(512)
        val n = f.inputStream().use { it.read(head) }
        if (n < 4) return null
        fun b(i: Int) = head[i].toInt() and 0xFF
        return when {
            b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 -> "image/png"
            b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF -> "image/jpeg"
            n >= 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
            String(head, 0, n, Charsets.UTF_8).let { t -> t.contains("<svg", ignoreCase = true) } -> "image/svg+xml"
            else -> null
        }
    }

    private fun inspect(f: File, mime: String): Triple<Int, Int, Boolean> {
        if (mime == "image/svg+xml") {
            val svg = f.inputStream().use { SVG.getFromInputStream(it) }
            val (w, h) = svgSize(svg)
            return Triple(w, h, true)
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        require(o.outWidth > 0) { "The file is not a valid image" }
        val alpha = if (mime == "image/jpeg") false else {
            val b = BitmapIO.decodeFile(f, maxSide = 512)
            BitmapIO.hasAlpha(b).also { b.recycle() }
        }
        return Triple(o.outWidth, o.outHeight, alpha)
    }

    private fun svgSize(svg: SVG): Pair<Int, Int> {
        val vb = svg.documentViewBox
        val w = svg.documentWidth.takeIf { it > 0 } ?: vb?.width() ?: 1080f
        val h = svg.documentHeight.takeIf { it > 0 } ?: vb?.height() ?: 1350f
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }

    /** Load for rendering. Raster frames are decoded with alpha preserved, bounded by [maxSide]. */
    suspend fun load(asset: FrameAssetEntity, maxSide: Int = 4096): CustomFrameSource = withContext(Dispatchers.IO) {
        val f = library.file(asset.filePath)
        if (asset.mimeType == "image/svg+xml") {
            val svg = f.inputStream().use { SVG.getFromInputStream(it) }
            if (svg.documentViewBox == null) svg.setDocumentViewBox(0f, 0f, asset.width.toFloat(), asset.height.toFloat())
            svg.setDocumentWidth("100%"); svg.setDocumentHeight("100%")
            CustomFrameSource.Vector(svg, asset.width, asset.height)
        } else CustomFrameSource.Raster(BitmapIO.decodeFile(f, maxSide = maxSide))
    }

    suspend fun rename(asset: FrameAssetEntity, name: String) = db.frameAssets().update(asset.copy(name = name.trim().ifBlank { asset.name }))
    suspend fun recategorize(asset: FrameAssetEntity, category: String) = db.frameAssets().update(asset.copy(category = category))

    suspend fun duplicate(asset: FrameAssetEntity): FrameAssetEntity = withContext(Dispatchers.IO) {
        val src = library.file(asset.filePath)
        val dest = library.newFile(library.framesDir, src.extension)
        src.copyTo(dest)
        val copy = asset.copy(id = 0, name = "${asset.name} copy", filePath = library.rel(dest), createdAt = System.currentTimeMillis())
        copy.copy(id = db.frameAssets().insert(copy))
    }

    suspend fun delete(asset: FrameAssetEntity) = withContext(Dispatchers.IO) {
        library.file(asset.filePath).delete()
        db.frameAssets().delete(asset)
    }
}
