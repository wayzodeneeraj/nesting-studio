package com.geoproof.pro.scanner

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.sqrt

data class P(val x: Double, val y: Double)

object Geometry {
    fun cross(o: P, a: P, b: P) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    /** Andrew's monotone chain; returns hull in counter-clockwise order (y-down: clockwise on screen). */
    fun convexHull(points: List<P>): List<P> {
        val pts = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (pts.size < 3) return pts
        val lower = ArrayList<P>()
        for (p in pts) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) lower.removeAt(lower.size - 1)
            lower.add(p)
        }
        val upper = ArrayList<P>()
        for (p in pts.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) upper.removeAt(upper.size - 1)
            upper.add(p)
        }
        lower.removeAt(lower.size - 1); upper.removeAt(upper.size - 1)
        return lower + upper
    }

    fun area(poly: List<P>): Double {
        var s = 0.0
        for (i in poly.indices) { val a = poly[i]; val b = poly[(i + 1) % poly.size]; s += a.x * b.y - b.x * a.y }
        return abs(s) / 2.0
    }

    fun perimeter(poly: List<P>): Double = poly.indices.sumOf { dist(poly[it], poly[(it + 1) % poly.size]) }

    fun dist(a: P, b: P) = hypot(a.x - b.x, a.y - b.y)

    private fun pointLineDist(p: P, a: P, b: P): Double {
        val d = dist(a, b)
        if (d < 1e-9) return dist(p, a)
        return abs(cross(a, b, p)) / d
    }

    /** Douglas–Peucker simplification of a closed polygon. */
    fun simplifyClosed(poly: List<P>, eps: Double): List<P> {
        if (poly.size <= 4) return poly
        // Split at the two farthest-apart vertices for stability.
        var i0 = 0; var i1 = 0; var best = -1.0
        for (i in poly.indices) { val d = dist(poly[0], poly[i]); if (d > best) { best = d; i1 = i } }
        best = -1.0
        for (i in poly.indices) { val d = dist(poly[i1], poly[i]); if (d > best) { best = d; i0 = i } }
        val a = minOf(i0, i1); val b = maxOf(i0, i1)
        val first = poly.subList(a, b + 1)
        val second = poly.subList(b, poly.size) + poly.subList(0, a + 1)
        val s1 = dp(first, eps); val s2 = dp(second, eps)
        return s1.dropLast(1) + s2.dropLast(1)
    }

    private fun dp(pts: List<P>, eps: Double): List<P> {
        if (pts.size < 3) return pts
        var idx = 0; var dmax = 0.0
        for (i in 1 until pts.size - 1) { val d = pointLineDist(pts[i], pts.first(), pts.last()); if (d > dmax) { dmax = d; idx = i } }
        return if (dmax > eps) {
            val l = dp(pts.subList(0, idx + 1), eps); val r = dp(pts.subList(idx, pts.size), eps)
            l.dropLast(1) + r
        } else listOf(pts.first(), pts.last())
    }

    /** Largest-area quadrilateral using vertices of a convex polygon (brute force, n ≤ ~30). */
    fun maxAreaQuad(poly: List<P>): List<P>? {
        val n = poly.size
        if (n < 4) return null
        if (n == 4) return poly
        var best: List<P>? = null; var bestA = -1.0
        for (a in 0 until n) for (b in a + 1 until n) for (c in b + 1 until n) for (d in c + 1 until n) {
            val q = listOf(poly[a], poly[b], poly[c], poly[d])
            val ar = area(q)
            if (ar > bestA) { bestA = ar; best = q }
        }
        return best
    }

    /** Order four points as TL, TR, BR, BL (image coordinates, y down). */
    fun orderQuad(q: List<P>): List<P> {
        val cx = q.sumOf { it.x } / 4; val cy = q.sumOf { it.y } / 4
        val sorted = q.sortedBy { kotlin.math.atan2(it.y - cy, it.x - cx) } // angle from -pi..pi
        // atan2 ordering with y-down goes: TL(-3pi/4), TR(-pi/4), BR(pi/4), BL(3pi/4)
        val start = sorted.indices.minBy { sorted[it].x + sorted[it].y }
        return List(4) { sorted[(start + it) % 4] }
    }

    /** Interior angles in degrees of an ordered quad. */
    fun angles(q: List<P>): List<Double> = q.indices.map { i ->
        val p = q[i]; val a = q[(i + 3) % 4]; val b = q[(i + 1) % 4]
        val v1x = a.x - p.x; val v1y = a.y - p.y; val v2x = b.x - p.x; val v2y = b.y - p.y
        val cos = (v1x * v2x + v1y * v2y) / (sqrt(v1x * v1x + v1y * v1y) * sqrt(v2x * v2x + v2y * v2y) + 1e-12)
        Math.toDegrees(acos(cos.coerceIn(-1.0, 1.0)))
    }

    fun isConvex(q: List<P>): Boolean {
        var sign = 0
        for (i in q.indices) {
            val c = cross(q[i], q[(i + 1) % q.size], q[(i + 2) % q.size])
            val s = if (c > 0) 1 else if (c < 0) -1 else 0
            if (s != 0) { if (sign == 0) sign = s else if (s != sign) return false }
        }
        return true
    }
}

/** 3x3 projective transform (pure Kotlin) mapping 4 source points to 4 destination points. */
class Homography(private val m: DoubleArray) {
    fun map(p: P): P {
        val w = m[6] * p.x + m[7] * p.y + m[8]
        return P((m[0] * p.x + m[1] * p.y + m[2]) / w, (m[3] * p.x + m[4] * p.y + m[5]) / w)
    }

    companion object {
        fun fromPoints(src: List<P>, dst: List<P>): Homography {
            require(src.size == 4 && dst.size == 4)
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val (x, y) = src[i]; val (u, v) = dst[i]
                a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            // Gaussian elimination with partial pivoting.
            for (col in 0 until 8) {
                var piv = col
                for (r in col + 1 until 8) if (abs(a[r][col]) > abs(a[piv][col])) piv = r
                val t = a[col]; a[col] = a[piv]; a[piv] = t
                require(abs(a[col][col]) > 1e-12) { "Degenerate quadrilateral" }
                for (r in 0 until 8) if (r != col) {
                    val f = a[r][col] / a[col][col]
                    for (c in col until 9) a[r][c] -= f * a[col][c]
                }
            }
            val h = DoubleArray(9) { if (it < 8) a[it][8] / a[it][it] else 1.0 }
            return Homography(h)
        }
    }
}

/**
 * Recovers the real width/height ratio of a rectangle seen in perspective
 * (Zhang & He, "Whiteboard scanning and image enhancement", 2007), assuming
 * square pixels and the principal point at the image centre. Returns null when
 * the quad is (nearly) affine or the estimate is unreliable, so callers can fall
 * back to edge-length ratios.
 */
object PerspectiveAspect {
    private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    /** [quad] = TL, TR, BR, BL in pixels. */
    fun widthOverHeight(quad: List<P>, imageW: Int, imageH: Int): Double? {
        val u0 = imageW / 2.0; val v0 = imageH / 2.0
        val m1 = doubleArrayOf(quad[0].x, quad[0].y, 1.0) // TL
        val m2 = doubleArrayOf(quad[1].x, quad[1].y, 1.0) // TR
        val m3 = doubleArrayOf(quad[3].x, quad[3].y, 1.0) // BL
        val m4 = doubleArrayOf(quad[2].x, quad[2].y, 1.0) // BR
        val c14 = cross(m1, m4)
        val k2 = dot(c14, m3) / dot(cross(m2, m4), m3)
        val k3 = dot(c14, m2) / dot(cross(m3, m4), m2)
        if (!k2.isFinite() || !k3.isFinite()) return null
        val n2 = DoubleArray(3) { k2 * m2[it] - m1[it] }
        val n3 = DoubleArray(3) { k3 * m3[it] - m1[it] }
        val den = n2[2] * n3[2]
        if (kotlin.math.abs(den) < 1e-12) return null // affine: no perspective information
        val f2 = -((n2[0] * n3[0] - (n2[0] * n3[2] + n2[2] * n3[0]) * u0 + n2[2] * n3[2] * u0 * u0) +
            (n2[1] * n3[1] - (n2[1] * n3[2] + n2[2] * n3[1]) * v0 + n2[2] * n3[2] * v0 * v0)) / den
        if (!f2.isFinite() || f2 <= 0) return null
        val f = kotlin.math.sqrt(f2)
        // Reject absurd focal lengths (outside ~10°–150° horizontal field of view).
        val maxSide = maxOf(imageW, imageH).toDouble()
        if (f < maxSide * 0.25 || f > maxSide * 12) return null
        fun norm2(n: DoubleArray): Double {
            val x = (n[0] - u0 * n[2]) / f; val y = (n[1] - v0 * n[2]) / f; val z = n[2]
            return x * x + y * y + z * z
        }
        val r = kotlin.math.sqrt(norm2(n2) / norm2(n3))
        return r.takeIf { it.isFinite() && it in 0.05..20.0 }
    }
}
