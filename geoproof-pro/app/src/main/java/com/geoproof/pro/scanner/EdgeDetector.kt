package com.geoproof.pro.scanner

import kotlin.math.max
import kotlin.math.min

/**
 * Finds the outline of a document in a photo.
 *
 * Pipeline: downscale → Gaussian blur → Canny → dilate → connected components →
 * convex hull of each large component → simplified hull → max-area inscribed
 * quadrilateral → geometric validation. A brightness (Otsu) segmentation is used
 * as a second candidate source. The best-scoring valid quadrilateral wins.
 */
object EdgeDetector {
    data class Result(val quad: NQuad, val confidence: Float)

    private const val WORK_SIZE = 420

    fun detect(input: GrayImage): Result? {
        val small = ImageOps.downscale(input, WORK_SIZE)
        val w = small.w; val h = small.h
        if (w < 32 || h < 32) return null
        val blurred = ImageOps.gaussian5(ImageOps.gaussian5(small))
        val candidates = ArrayList<Pair<List<P>, Double>>()

        val edges = ImageOps.dilate(ImageOps.canny(blurred), w, h, 1)
        collect(edges, w, h, allowBorderTouch = true, out = candidates)

        val t = ImageOps.otsu(blurred)
        val bright = ByteArray(w * h) { if (blurred.px[it] > t) 1 else 0 }
        collect(bright, w, h, allowBorderTouch = false, out = candidates)

        val best = candidates.maxByOrNull { it.second } ?: return null
        val q = best.first
        val nq = NQuad(
            NPoint((q[0].x / w).toFloat().coerceIn(0f, 1f), (q[0].y / h).toFloat().coerceIn(0f, 1f)),
            NPoint((q[1].x / w).toFloat().coerceIn(0f, 1f), (q[1].y / h).toFloat().coerceIn(0f, 1f)),
            NPoint((q[2].x / w).toFloat().coerceIn(0f, 1f), (q[2].y / h).toFloat().coerceIn(0f, 1f)),
            NPoint((q[3].x / w).toFloat().coerceIn(0f, 1f), (q[3].y / h).toFloat().coerceIn(0f, 1f)),
        )
        return Result(nq, best.second.toFloat().coerceIn(0f, 1f))
    }

    private fun collect(mask: ByteArray, w: Int, h: Int, allowBorderTouch: Boolean, out: MutableList<Pair<List<P>, Double>>) {
        val labels = IntArray(w * h)
        val queue = IntArray(w * h)
        val imgArea = (w * h).toDouble()
        var next = 0
        for (start in mask.indices) {
            if (mask[start].toInt() == 0 || labels[start] != 0) continue
            next++
            var qh = 0; var qt = 0
            queue[qt++] = start; labels[start] = next
            var minX = w; var maxX = 0; var minY = h; var maxY = 0; var count = 0
            // Row extents for hull points.
            val rowMin = IntArray(h) { Int.MAX_VALUE }; val rowMax = IntArray(h) { -1 }
            while (qh < qt) {
                val i = queue[qh++]; val x = i % w; val y = i / w
                count++
                if (x < minX) minX = x; if (x > maxX) maxX = x; if (y < minY) minY = y; if (y > maxY) maxY = y
                if (x < rowMin[y]) rowMin[y] = x; if (x > rowMax[y]) rowMax[y] = x
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val k = ny * w + nx
                    if (mask[k].toInt() != 0 && labels[k] == 0) { labels[k] = next; queue[qt++] = k }
                }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            if (bw.toDouble() * bh < imgArea * 0.1 || bw < w * 0.2 || bh < h * 0.2) continue
            val touches = (if (minX == 0) 1 else 0) + (if (minY == 0) 1 else 0) + (if (maxX == w - 1) 1 else 0) + (if (maxY == h - 1) 1 else 0)
            if (!allowBorderTouch && touches >= 2) continue
            if (allowBorderTouch && touches >= 4) continue
            val pts = ArrayList<P>(2 * bh)
            for (y in minY..maxY) if (rowMax[y] >= 0) { pts += P(rowMin[y].toDouble(), y.toDouble()); pts += P(rowMax[y].toDouble(), y.toDouble()) }
            evaluate(pts, w, h, out)
        }
    }

    private fun evaluate(points: List<P>, w: Int, h: Int, out: MutableList<Pair<List<P>, Double>>) {
        val hull = Geometry.convexHull(points)
        if (hull.size < 4) return
        val hullArea = Geometry.area(hull)
        val imgArea = w.toDouble() * h
        if (hullArea < imgArea * 0.1) return
        var eps = Geometry.perimeter(hull) * 0.01
        var simple = Geometry.simplifyClosed(hull, eps)
        while (simple.size > 24) { eps *= 1.5; simple = Geometry.simplifyClosed(hull, eps) }
        val quad = Geometry.maxAreaQuad(simple) ?: return
        val ordered = Geometry.orderQuad(quad)
        if (!Geometry.isConvex(ordered)) return
        val qa = Geometry.area(ordered)
        if (qa < imgArea * 0.1) return
        val fill = qa / hullArea
        if (fill < 0.8) return
        val angles = Geometry.angles(ordered)
        if (angles.any { it < 40.0 || it > 140.0 }) return
        val sides = (0 until 4).map { Geometry.dist(ordered[it], ordered[(it + 1) % 4]) }
        if (sides.min() < min(w, h) * 0.15) return
        // Prefer large, well-filled, rectangular-ish shapes not hugging the full frame.
        val rectness = 1.0 - angles.sumOf { kotlin.math.abs(90.0 - it) } / 360.0
        val coverage = qa / imgArea
        val framePenalty = if (coverage > 0.97) 0.6 else 1.0
        val score = (0.45 * min(1.0, coverage / 0.6) + 0.35 * fill + 0.2 * rectness) * framePenalty
        out += ordered to score
    }

    /** Build a gray image from a camera Y plane, subsampled to about [targetSide]. */
    fun grayFromYPlane(y: java.nio.ByteBuffer, rowStride: Int, pixelStride: Int, width: Int, height: Int, targetSide: Int = 360): GrayImage {
        val step = max(1, max(width, height) / targetSide)
        val w = width / step; val h = height / step
        val out = IntArray(w * h)
        for (yy in 0 until h) {
            val row = yy * step * rowStride
            for (xx in 0 until w) out[yy * w + xx] = y.get(row + xx * step * pixelStride).toInt() and 0xFF
        }
        return GrayImage(w, h, out)
    }
}
