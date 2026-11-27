package com.geoproof.pro.scanner

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Projection-profile skew estimation: text lines produce sharp peaks in the
 * horizontal projection of dark pixels when the projection angle matches the
 * line angle.
 */
object Deskew {
    /**
     * Returns the angle θ (degrees) of text lines in image coordinates (y down,
     * positive = lines descend to the right). Rotate by -θ to straighten.
     * Returns 0 when there is not enough text-like structure.
     */
    fun estimateLineAngle(gray: GrayImage, maxAngle: Float = 15f): Float {
        val pts = darkPoints(gray) ?: return 0f
        var best = 0f; var bestScore = -1.0
        val coarse = ArrayList<Double>()
        var a = -maxAngle
        while (a <= maxAngle + 1e-3f) {
            val s = score(pts, gray, a)
            coarse += s
            if (s > bestScore) { bestScore = s; best = a }
            a += 0.5f
        }
        var fine = best - 0.5f
        val end = best + 0.5f
        while (fine <= end + 1e-3f) { val s = score(pts, gray, fine); if (s > bestScore) { bestScore = s; best = fine }; fine += 0.1f }
        // Confidence: a real text-line peak stands far above the typical projection sharpness.
        val median = coarse.sorted()[coarse.size / 2].coerceAtLeast(1.0)
        return if (bestScore / median < 2.0) 0f else (Math.round(best * 10f) / 10f)
    }

    /** True when text lines appear to run vertically (page rotated by 90°). */
    fun looksRotated90(gray: GrayImage): Boolean {
        val pts = darkPoints(gray) ?: return false
        val horiz = score(pts, gray, 0f)
        val vert = scoreColumns(pts, gray)
        return vert > horiz * 1.35
    }

    private fun darkPoints(gray: GrayImage): IntArray? {
        val small = ImageOps.downscale(gray, 900)
        val w = small.w; val h = small.h
        val px = IntArray(w * h) { 0xFF000000.toInt() or (small.px[it] shl 16) or (small.px[it] shl 8) or small.px[it] }
        ImageOps.adaptiveThreshold(px, w, h, 1f / 12f, 0.15f)
        var n = 0
        for (c in px) if (c and 0xFF == 0) n++
        if (n < 200 || n > px.size * 0.5) return null
        val step = max(1, n / 60_000)
        val out = ArrayList<Int>(n / step * 2 + 2)
        var k = 0
        for (i in px.indices) if (px[i] and 0xFF == 0) { if (k++ % step == 0) { out += i % w; out += i / w } }
        // Store image size at the end for scoring.
        out += w; out += h
        return out.toIntArray()
    }

    private fun score(pts: IntArray, @Suppress("UNUSED_PARAMETER") g: GrayImage, deg: Float): Double {
        val w = pts[pts.size - 2]; val h = pts[pts.size - 1]
        val r = Math.toRadians(deg.toDouble())
        val s = sin(r); val c = cos(r)
        val off = w + 2
        val bins = IntArray(h + 2 * off)
        var i = 0
        while (i < pts.size - 2) {
            val x = pts[i]; val y = pts[i + 1]
            val yy = (y * c - x * s).toInt() + off
            if (yy in bins.indices) bins[yy]++
            i += 2
        }
        var sum = 0.0
        for (k in 1 until bins.size) { val d = (bins[k] - bins[k - 1]).toDouble(); sum += d * d }
        return sum
    }

    private fun scoreColumns(pts: IntArray, @Suppress("UNUSED_PARAMETER") g: GrayImage): Double {
        val w = pts[pts.size - 2]
        val bins = IntArray(w + 1)
        var i = 0
        while (i < pts.size - 2) { bins[pts[i]]++; i += 2 }
        var sum = 0.0
        for (k in 1 until bins.size) { val d = (bins[k] - bins[k - 1]).toDouble(); sum += d * d }
        return sum
    }
}
