package com.geoproof.pro.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.geoproof.pro.imaging.BitmapIO
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Android glue for the scanner: perspective correction and full page rendering. */
object ScanProcessor {
    const val MAX_OUTPUT_SIDE = 3500

    fun grayOf(bitmap: Bitmap, maxSide: Int = 900): GrayImage {
        val small = BitmapIO.scaledCopy(bitmap, maxSide)
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        val g = ImageOps.toGray(px, small.width, small.height)
        if (small !== bitmap) small.recycle()
        return g
    }

    fun detect(bitmap: Bitmap): EdgeDetector.Result? = EdgeDetector.detect(grayOf(bitmap, 640))

    /** Output size for a quad: average of opposite edges, optionally forced to an aspect ratio. */
    fun outputSize(srcW: Int, srcH: Int, quad: NQuad, forcedAspect: Float?, maxSide: Int): Pair<Int, Int> {
        val pts = quad.points().map { P(it.x.toDouble() * srcW, it.y.toDouble() * srcH) }
        val top = Geometry.dist(pts[0], pts[1]); val bottom = Geometry.dist(pts[3], pts[2])
        val left = Geometry.dist(pts[0], pts[3]); val right = Geometry.dist(pts[1], pts[2])
        var w = max(top, bottom); var h = max(left, right)
        if (forcedAspect != null && w > 0 && h > 0) {
            if (w >= h) h = w / forcedAspect else w = h / forcedAspect
        } else if (w > 0 && h > 0) {
            // Prefer the true aspect recovered from perspective; keep the larger measured dimension.
            PerspectiveAspect.widthOverHeight(pts, srcW, srcH)?.let { r ->
                val measured = w / h
                if (r / measured in 0.5..2.0) { if (w >= h) h = w / r else w = h * r }
            }
        }
        val scale = minOf(1.0, maxSide / max(w, h))
        return max(16, (w * scale).roundToInt()) to max(16, (h * scale).roundToInt())
    }

    fun warp(src: Bitmap, quad: NQuad, forcedAspect: Float? = null, maxSide: Int = MAX_OUTPUT_SIDE): Bitmap {
        if (quad == NQuad.FULL && forcedAspect == null) return BitmapIO.scaledCopy(src, maxSide)
        val (ow, oh) = outputSize(src.width, src.height, quad, forcedAspect, maxSide)
        val s = quad.points().flatMap { listOf(it.x * src.width, it.y * src.height) }.toFloatArray()
        val d = floatArrayOf(0f, 0f, ow.toFloat(), 0f, ow.toFloat(), oh.toFloat(), 0f, oh.toFloat())
        val m = Matrix()
        check(m.setPolyToPoly(s, 0, d, 0, 4)) { "Invalid crop corners" }
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG))
        return out
    }

    fun applyFilter(bitmap: Bitmap, filter: ScanFilter, adj: ScanAdjustments): Bitmap {
        if (filter == ScanFilter.ORIGINAL && adj == ScanAdjustments()) return bitmap
        val w = bitmap.width; val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        ScanFilters.apply(px, w, h, filter, adj)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Re-derive a processed page from its untouched original. */
    fun render(page: ScanPage, mode: ScanMode, maxSide: Int = MAX_OUTPUT_SIDE): Bitmap {
        val original = BitmapIO.decodeFile(File(page.originalPath), maxSide = 4096)
        val warped = warp(original, page.quad, mode.aspect, maxSide)
        if (warped !== original) original.recycle()
        val rotated = BitmapIO.rotate(warped, page.rotation)
        if (rotated !== warped) warped.recycle()
        val straight = BitmapIO.rotateFine(rotated, page.skewDeg)
        if (straight !== rotated) rotated.recycle()
        val filtered = applyFilter(straight, page.filter, page.adjustments)
        if (filtered !== straight) straight.recycle()
        return filtered
    }

    /** Estimate skew of an already perspective-corrected page; returns the correction angle to apply. */
    fun estimateSkewCorrection(bitmap: Bitmap): Float = -Deskew.estimateLineAngle(grayOf(bitmap, 1000))

    fun looksRotated90(bitmap: Bitmap): Boolean = Deskew.looksRotated90(grayOf(bitmap, 1000))

    fun quadPixelLength(quad: NQuad, w: Int, h: Int): Double =
        quad.points().zipWithNext { a, b -> hypot(((a.x - b.x) * w).toDouble(), ((a.y - b.y) * h).toDouble()) }.sum()
}
