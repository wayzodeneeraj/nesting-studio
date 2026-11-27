package com.geoproof.pro.scanner

import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/** Synthetic test images built without Android APIs. */
object SyntheticImages {
    private fun inside(px: Double, py: Double, q: List<P>): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val a = q[i]; val b = q[(i + 1) % 4]
            val c = (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x)
            val s = if (c > 0) 1 else if (c < 0) -1 else 0
            if (s != 0) { if (sign == 0) sign = s else if (s != sign) return false }
        }
        return true
    }

    /**
     * Grey background with noise and texture, a bright document quad, dark "text"
     * lines inside the document (mapped through the same perspective).
     */
    fun document(w: Int, h: Int, quad: List<P>, seed: Long = 1, bg: Int = 70, paper: Int = 225, noise: Int = 18, shadow: Boolean = false): GrayImage {
        val rnd = Random(seed)
        val img = GrayImage(w, h)
        val toPage = Homography.fromPoints(quad, listOf(P(0.0, 0.0), P(1.0, 0.0), P(1.0, 1.0), P(0.0, 1.0)))
        for (y in 0 until h) for (x in 0 until w) {
            var v: Int
            if (inside(x + 0.5, y + 0.5, quad)) {
                val p = toPage.map(P(x + 0.5, y + 0.5))
                v = paper
                // Text lines every 6% of page height, between 10% and 90% width.
                val line = (p.y * 100).toInt()
                if (p.y in 0.1..0.9 && p.x in 0.1..0.9 && line % 6 == 0 && ((p.x * 37).toInt() % 5 != 0)) v = 40
                if (shadow) v = (v * (0.55 + 0.45 * p.x)).toInt()
            } else {
                v = bg + ((x / 23 + y / 31) % 3) * 6
            }
            v += (rnd.nextGaussian() * noise).toInt()
            img.px[y * w + x] = v.coerceIn(0, 255)
        }
        return img
    }

    /** Horizontal text-like stripes rotated by [deg] (positive = descending to the right). */
    fun textLines(w: Int, h: Int, deg: Double, seed: Long = 2): GrayImage {
        val rnd = Random(seed)
        val img = GrayImage(w, h)
        val r = Math.toRadians(deg)
        val s = sin(r); val c = cos(r)
        for (y in 0 until h) for (x in 0 until w) {
            // Rotate point back into the unrotated page frame.
            val cx = x - w / 2.0; val cy = y - h / 2.0
            val ux = cx * c + cy * s; val uy = -cx * s + cy * c
            val row = Math.floorMod((uy + 10000).toInt(), 28)
            val word = Math.floorMod((ux + 10000).toInt() / 9, 7)
            val dark = row in 4..13 && word != 0 && kotlin.math.abs(ux) < w * 0.4 && kotlin.math.abs(uy) < h * 0.42
            img.px[y * w + x] = ((if (dark) 35 else 235) + (rnd.nextGaussian() * 8).toInt()).coerceIn(0, 255)
        }
        return img
    }
}
