package com.geoproof.pro.scanner

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 8-bit grayscale image stored as ints (0..255). */
class GrayImage(val w: Int, val h: Int, val px: IntArray = IntArray(w * h)) {
    operator fun get(x: Int, y: Int) = px[y * w + x]
}

/** Pure-Kotlin pixel operations on ARGB / gray int arrays (no Android dependencies, unit-testable). */
object ImageOps {
    fun luma(c: Int): Int = ((c shr 16 and 0xFF) * 77 + (c shr 8 and 0xFF) * 150 + (c and 0xFF) * 29) shr 8

    fun argb(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    fun clamp(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v
    fun clampF(v: Float) = if (v < 0f) 0 else if (v > 255f) 255 else v.toInt()

    fun toGray(pixels: IntArray, w: Int, h: Int): GrayImage {
        val g = IntArray(w * h)
        for (i in g.indices) g[i] = luma(pixels[i])
        return GrayImage(w, h, g)
    }

    /** Area-average downscale so the longest side is at most [maxSide]. */
    fun downscale(src: GrayImage, maxSide: Int): GrayImage {
        val longest = max(src.w, src.h)
        if (longest <= maxSide) return src
        val f = longest.toFloat() / maxSide
        val nw = max(1, (src.w / f).roundToInt())
        val nh = max(1, (src.h / f).roundToInt())
        val ii = integral(src)
        val out = IntArray(nw * nh)
        val W = src.w + 1
        for (y in 0 until nh) {
            val y0 = (y * src.h / nh); val y1 = max(y0 + 1, ((y + 1) * src.h / nh))
            for (x in 0 until nw) {
                val x0 = (x * src.w / nw); val x1 = max(x0 + 1, ((x + 1) * src.w / nw))
                val s = ii[y1 * W + x1] - ii[y0 * W + x1] - ii[y1 * W + x0] + ii[y0 * W + x0]
                out[y * nw + x] = (s / ((x1 - x0) * (y1 - y0))).toInt()
            }
        }
        return GrayImage(nw, nh, out)
    }

    /** Summed-area table of size (w+1)*(h+1). */
    fun integral(g: GrayImage): LongArray {
        val W = g.w + 1
        val ii = LongArray(W * (g.h + 1))
        for (y in 0 until g.h) {
            var row = 0L
            for (x in 0 until g.w) {
                row += g.px[y * g.w + x]
                ii[(y + 1) * W + x + 1] = ii[y * W + x + 1] + row
            }
        }
        return ii
    }

    /** Separable 5-tap Gaussian (1 4 6 4 1)/16. */
    fun gaussian5(src: GrayImage): GrayImage {
        val w = src.w; val h = src.h
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        val k = intArrayOf(1, 4, 6, 4, 1)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            for (i in -2..2) s += k[i + 2] * src.px[y * w + (x + i).coerceIn(0, w - 1)]
            tmp[y * w + x] = s
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            for (i in -2..2) s += k[i + 2] * tmp[(y + i).coerceIn(0, h - 1) * w + x]
            out[y * w + x] = s shr 8
        }
        return GrayImage(w, h, out)
    }

    /** Box blur with clamped edges; O(n) regardless of radius. */
    fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        if (r <= 0) return src.copyOf()
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        val d = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var s = 0
            for (i in -r..r) s += src[row + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = s / d
                s += src[row + (x + r + 1).coerceAtMost(w - 1)] - src[row + (x - r).coerceAtLeast(0)]
            }
        }
        for (x in 0 until w) {
            var s = 0
            for (i in -r..r) s += tmp[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = s / d
                s += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
            }
        }
        return out
    }

    /** Canny edge detector. Returns 1 for edge pixels. Thresholds are chosen from the gradient distribution. */
    fun canny(src: GrayImage, lowRatio: Float = 0.4f, highPercentile: Float = 0.88f, minHigh: Float = 24f): ByteArray {
        val w = src.w; val h = src.h
        val mag = FloatArray(w * h)
        val dir = ByteArray(w * h)
        val p = src.px
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = (p[i - w + 1] + 2 * p[i + 1] + p[i + w + 1]) - (p[i - w - 1] + 2 * p[i - 1] + p[i + w - 1])
            val gy = (p[i + w - 1] + 2 * p[i + w] + p[i + w + 1]) - (p[i - w - 1] + 2 * p[i - w] + p[i - w + 1])
            mag[i] = sqrt((gx * gx + gy * gy).toFloat())
            val ax = abs(gx); val ay = abs(gy)
            dir[i] = when {
                ay * 1000 < ax * 414 -> 0          // ~horizontal gradient
                ay * 1000 > ax * 2414 -> 2         // ~vertical gradient
                (gx > 0) == (gy > 0) -> 1          // 45°
                else -> 3                          // 135°
            }
        }
        val nms = FloatArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val m = mag[i]
            if (m == 0f) continue
            val (a, b) = when (dir[i].toInt()) {
                0 -> mag[i - 1] to mag[i + 1]
                2 -> mag[i - w] to mag[i + w]
                1 -> mag[i - w - 1] to mag[i + w + 1]
                else -> mag[i - w + 1] to mag[i + w - 1]
            }
            if (m >= a && m >= b) nms[i] = m
        }
        // Threshold from distribution of non-zero NMS magnitudes.
        val nonZero = nms.filter { it > 0f }
        if (nonZero.isEmpty()) return ByteArray(w * h)
        val sorted = nonZero.sorted()
        val high = max(minHigh, sorted[((sorted.size - 1) * highPercentile).toInt()])
        val low = high * lowRatio
        val out = ByteArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        for (i in nms.indices) if (nms[i] >= high && out[i].toInt() == 0) {
            out[i] = 1; stack[sp++] = i
            while (sp > 0) {
                val j = stack[--sp]
                val jx = j % w; val jy = j / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = jx + dx; val ny = jy + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val k = ny * w + nx
                    if (out[k].toInt() == 0 && nms[k] >= low) { out[k] = 1; stack[sp++] = k }
                }
            }
        }
        return out
    }

    fun dilate(mask: ByteArray, w: Int, h: Int, r: Int = 1): ByteArray {
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            if (mask[y * w + x].toInt() == 0) continue
            for (dy in -r..r) for (dx in -r..r) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until w && ny in 0 until h) out[ny * w + nx] = 1
            }
        }
        return out
    }

    fun otsu(g: GrayImage): Int {
        val hist = IntArray(256)
        g.px.forEach { hist[it]++ }
        val total = g.px.size
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0; var best = 0.0; var t = 127
        for (i in 0..255) {
            wB += hist[i]; if (wB == 0) continue
            val wF = total - wB; if (wF == 0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB; val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        return t
    }

    // ---------------------------------------------------------------- ARGB filters

    /** Per-channel histogram stretch between [lowPct] and [highPct] percentiles (also neutralises colour casts). */
    fun autoLevels(px: IntArray, lowPct: Float, highPct: Float, perChannel: Boolean = true) {
        val hr = IntArray(256); val hg = IntArray(256); val hb = IntArray(256)
        val step = max(1, px.size / 400_000)
        var n = 0
        var i = 0
        while (i < px.size) {
            val c = px[i]; hr[c shr 16 and 0xFF]++; hg[c shr 8 and 0xFF]++; hb[c and 0xFF]++; n++; i += step
        }
        fun pct(h: IntArray, p: Float): Int { var acc = 0; val target = (n * p).toInt(); for (k in 0..255) { acc += h[k]; if (acc > target) return k }; return 255 }
        var lr = pct(hr, lowPct); var hrr = pct(hr, highPct)
        var lg = pct(hg, lowPct); var hgg = pct(hg, highPct)
        var lb = pct(hb, lowPct); var hbb = pct(hb, highPct)
        if (!perChannel) { val lo = min(lr, min(lg, lb)); val hi = max(hrr, max(hgg, hbb)); lr = lo; lg = lo; lb = lo; hrr = hi; hgg = hi; hbb = hi }
        val lutR = stretchLut(lr, hrr); val lutG = stretchLut(lg, hgg); val lutB = stretchLut(lb, hbb)
        for (k in px.indices) {
            val c = px[k]
            px[k] = (c and -0x1000000) or (lutR[c shr 16 and 0xFF] shl 16) or (lutG[c shr 8 and 0xFF] shl 8) or lutB[c and 0xFF]
        }
    }

    private fun stretchLut(lo: Int, hi: Int): IntArray {
        val l = IntArray(256)
        if (hi - lo < 16) { for (k in 0..255) l[k] = k; return l }
        for (k in 0..255) l[k] = clamp((k - lo) * 255 / (hi - lo))
        return l
    }

    /**
     * Estimate the paper background (bright, smooth illumination field) by
     * max-pooling on a reduced grid, which removes dark text, then smoothing.
     */
    fun backgroundField(gray: IntArray, w: Int, h: Int): IntArray {
        val cell = max(4, min(w, h) / 48)
        val gw = (w + cell - 1) / cell; val gh = (h + cell - 1) / cell
        val grid = IntArray(gw * gh)
        for (gy in 0 until gh) for (gx in 0 until gw) {
            // Use the 90th percentile-ish: max of the cell is robust to text, sensitive to glare; use max of 4x4 subsamples.
            var m = 0
            val y0 = gy * cell; val x0 = gx * cell
            val y1 = min(h, y0 + cell); val x1 = min(w, x0 + cell)
            val sy = max(1, (y1 - y0) / 6); val sx = max(1, (x1 - x0) / 6)
            var y = y0
            while (y < y1) { var x = x0; while (x < x1) { val v = gray[y * w + x]; if (v > m) m = v; x += sx }; y += sy }
            grid[gy * gw + gx] = m
        }
        // Dilate once more, then smooth the grid.
        val dil = IntArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            var m = 0
            for (dy in -1..1) for (dx in -1..1) {
                val nx = (x + dx).coerceIn(0, gw - 1); val ny = (y + dy).coerceIn(0, gh - 1)
                m = max(m, grid[ny * gw + nx])
            }
            dil[y * gw + x] = m
        }
        val smooth = boxBlur(boxBlur(dil, gw, gh, 1), gw, gh, 1)
        // Bilinear upsample.
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) / cell - 0.5f).coerceIn(0f, (gh - 1).toFloat())
            val y0 = fy.toInt(); val y1 = min(gh - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / cell - 0.5f).coerceIn(0f, (gw - 1).toFloat())
                val x0 = fx.toInt(); val x1 = min(gw - 1, x0 + 1); val tx = fx - x0
                val a = smooth[y0 * gw + x0] * (1 - tx) + smooth[y0 * gw + x1] * tx
                val b = smooth[y1 * gw + x0] * (1 - tx) + smooth[y1 * gw + x1] * tx
                out[y * w + x] = max(1, (a * (1 - ty) + b * ty).toInt())
            }
        }
        return out
    }

    /** Divide by the background field: removes shadows / uneven light and whitens paper, keeping colour. */
    fun normalizeBackground(px: IntArray, w: Int, h: Int) {
        val g = IntArray(px.size) { luma(px[it]) }
        val bg = backgroundField(g, w, h)
        for (i in px.indices) {
            val c = px[i]
            val s = 250f / bg[i]
            px[i] = (c and -0x1000000) or (clampF((c shr 16 and 0xFF) * s) shl 16) or (clampF((c shr 8 and 0xFF) * s) shl 8) or clampF((c and 0xFF) * s)
        }
    }

    fun grayscale(px: IntArray) {
        for (i in px.indices) { val c = px[i]; val l = luma(c); px[i] = (c and -0x1000000) or (l shl 16) or (l shl 8) or l }
    }

    /** Bradley–Roth adaptive threshold → pure black/white. */
    fun adaptiveThreshold(px: IntArray, w: Int, h: Int, windowFrac: Float = 1f / 14f, t: Float = 0.14f) {
        val g = GrayImage(w, h, IntArray(px.size) { luma(px[it]) })
        val ii = integral(g)
        val W = w + 1
        val r = max(4, (min(w, h) * windowFrac).toInt() / 2)
        for (y in 0 until h) {
            val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - r); val x1 = min(w, x + r + 1)
                val count = (x1 - x0) * (y1 - y0)
                val sum = ii[y1 * W + x1] - ii[y0 * W + x1] - ii[y1 * W + x0] + ii[y0 * W + x0]
                val v = g.px[y * w + x]
                val black = v.toLong() * count * 100 < sum * (100 - (t * 100).toInt())
                px[y * w + x] = if (black) 0xFF000000.toInt() else -0x1
            }
        }
    }

    /** Brightness/contrast in -1..1. */
    fun brightnessContrast(px: IntArray, brightness: Float, contrast: Float) {
        if (brightness == 0f && contrast == 0f) return
        val c = (1f + contrast).let { if (contrast > 0) 1f + contrast * 1.5f else it }
        val b = brightness * 100f
        val lut = IntArray(256) { clampF((it - 128) * c + 128 + b) }
        applyLut(px, lut)
    }

    fun gamma(px: IntArray, g: Float) {
        val lut = IntArray(256) { clampF(255f * (it / 255f).pow(g)) }
        applyLut(px, lut)
    }

    /** S-curve contrast. */
    fun sCurve(px: IntArray, strength: Float) {
        val lut = IntArray(256) {
            val x = it / 255f
            val y = x + strength * (x - 0.5f) * (1 - abs(2 * x - 1)) * 2f
            clampF(y * 255f)
        }
        applyLut(px, lut)
    }

    fun applyLut(px: IntArray, lut: IntArray) {
        for (i in px.indices) {
            val c = px[i]
            px[i] = (c and -0x1000000) or (lut[c shr 16 and 0xFF] shl 16) or (lut[c shr 8 and 0xFF] shl 8) or lut[c and 0xFF]
        }
    }

    fun saturation(px: IntArray, s: Float) {
        for (i in px.indices) {
            val c = px[i]
            val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
            val l = luma(c)
            px[i] = (c and -0x1000000) or (clampF(l + (r - l) * s) shl 16) or (clampF(l + (g - l) * s) shl 8) or clampF(l + (b - l) * s)
        }
    }

    /** Luminance unsharp mask (avoids colour fringes). */
    fun unsharp(px: IntArray, w: Int, h: Int, amount: Float, radius: Int = 1) {
        val l = IntArray(px.size) { luma(px[it]) }
        val bl = boxBlur(l, w, h, radius)
        for (i in px.indices) {
            val d = ((l[i] - bl[i]) * amount).toInt()
            if (d == 0) continue
            val c = px[i]
            px[i] = (c and -0x1000000) or (clamp((c shr 16 and 0xFF) + d) shl 16) or (clamp((c shr 8 and 0xFF) + d) shl 8) or clamp((c and 0xFF) + d)
        }
    }

    /** 3x3 median per channel (noise reduction). */
    fun median3(px: IntArray, w: Int, h: Int) {
        val src = px.copyOf()
        val r = IntArray(9); val g = IntArray(9); val b = IntArray(9)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            var k = 0
            for (dy in -1..1) for (dx in -1..1) {
                val c = src[(y + dy) * w + x + dx]
                r[k] = c shr 16 and 0xFF; g[k] = c shr 8 and 0xFF; b[k] = c and 0xFF; k++
            }
            r.sort(); g.sort(); b.sort()
            px[y * w + x] = (src[y * w + x] and -0x1000000) or (r[4] shl 16) or (g[4] shl 8) or b[4]
        }
    }

    /** Push near-white values to pure white for a clean page. */
    fun whiten(px: IntArray, threshold: Int = 232) {
        val lut = IntArray(256) { if (it >= threshold) 255 else clamp(it * 255 / threshold) }
        applyLut(px, lut)
    }
}
