package com.geoproof.pro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapIO {
    /** Upper bound on decoded pixels to protect against OOM on 50–200 MP sensors. */
    const val DEFAULT_MAX_PIXELS = 32_000_000L

    fun bounds(file: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        return o.outWidth to o.outHeight
    }

    fun boundsOriented(file: File): Pair<Int, Int> {
        val (w, h) = bounds(file)
        val o = orientation(file)
        return if (swapsDimensions(o)) h to w else w to h
    }

    fun orientation(file: File): Int = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    fun orientation(stream: InputStream): Int = runCatching {
        ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun swapsDimensions(o: Int) = o == ExifInterface.ORIENTATION_ROTATE_90 || o == ExifInterface.ORIENTATION_ROTATE_270 ||
        o == ExifInterface.ORIENTATION_TRANSPOSE || o == ExifInterface.ORIENTATION_TRANSVERSE

    fun sampleSizeFor(w: Int, h: Int, maxSide: Int, maxPixels: Long): Int {
        var s = 1
        while ((max(w, h) / (s * 2)) >= maxSide || (w.toLong() / s) * (h.toLong() / s) > maxPixels) {
            if (max(w, h) / s <= maxSide && (w.toLong() / s) * (h.toLong() / s) <= maxPixels) break
            s *= 2
        }
        return s
    }

    /** Decode a file upright (EXIF orientation applied), bounded by [maxSide] and [maxPixels]. */
    fun decodeFile(file: File, maxSide: Int = Int.MAX_VALUE, maxPixels: Long = DEFAULT_MAX_PIXELS, applyOrientation: Boolean = true): Bitmap {
        val (w, h) = bounds(file)
        require(w > 0 && h > 0) { "Unsupported or corrupt image: ${file.name}" }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(w, h, maxSide, maxPixels)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: error("Could not decode ${file.name}")
        val oriented = if (applyOrientation) applyOrientation(raw, orientation(file)) else raw
        return scaleDown(oriented, maxSide)
    }

    fun decodeUri(context: Context, uri: Uri, maxSide: Int = Int.MAX_VALUE, maxPixels: Long = DEFAULT_MAX_PIXELS): Bitmap {
        val cr = context.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) } ?: error("Cannot open image")
        require(o.outWidth > 0 && o.outHeight > 0) { "Unsupported or corrupt image" }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(o.outWidth, o.outHeight, maxSide, maxPixels)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: error("Could not decode image")
        val orientation = cr.openInputStream(uri)?.use { orientation(it) } ?: ExifInterface.ORIENTATION_NORMAL
        return scaleDown(applyOrientation(raw, orientation), maxSide)
    }

    fun applyOrientation(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_UNDEFINED -> return src
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> { m.setRotate(180f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
            else -> return src
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }

    fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (maxSide == Int.MAX_VALUE || longest <= maxSide) return src
        val f = maxSide.toFloat() / longest
        val out = Bitmap.createScaledBitmap(src, max(1, (src.width * f).roundToInt()), max(1, (src.height * f).roundToInt()), true)
        if (out !== src) src.recycle()
        return out
    }

    fun scaledCopy(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSide) return src.copy(Bitmap.Config.ARGB_8888, false)
        val f = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(src, max(1, (src.width * f).roundToInt()), max(1, (src.height * f).roundToInt()), true)
    }

    /** Rotate by a multiple of 90 degrees (clockwise). */
    fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val d = ((degrees % 360) + 360) % 360
        if (d == 0) return src
        val m = Matrix().apply { setRotate(d.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    /** Rotate by an arbitrary angle keeping the original size, filling exposed corners with [fill]. */
    fun rotateFine(src: Bitmap, degrees: Float, fill: Int = Color.WHITE): Bitmap {
        if (degrees == 0f) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(fill)
        c.rotate(degrees, src.width / 2f, src.height / 2f)
        c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    fun mutableCopy(src: Bitmap): Bitmap =
        if (src.isMutable && src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, true)

    fun saveJpeg(bitmap: Bitmap, file: File, quality: Int) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".part")
        FileOutputStream(tmp).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)) { "JPEG encoding failed" }
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
    }

    fun savePng(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG encoding failed" } }
    }

    fun jpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, bos)
        return bos.toByteArray()
    }

    /** Create a small JPEG thumbnail for the gallery grid. */
    fun writeThumbnail(src: File, dest: File, maxSide: Int = 384): Boolean = runCatching {
        val bmp = decodeFile(src, maxSide = maxSide)
        saveJpeg(bmp, dest, 80)
        bmp.recycle()
        true
    }.getOrDefault(false)

    fun hasAlpha(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width; val h = bitmap.height
        val step = max(1, max(w, h) / 64)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if (Color.alpha(bitmap.getPixel(x, y)) < 250) return true
                x += step
            }
            y += step
        }
        return false
    }
}
