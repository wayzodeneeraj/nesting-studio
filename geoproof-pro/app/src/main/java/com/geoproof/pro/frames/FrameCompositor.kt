package com.geoproof.pro.frames

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import com.caverock.androidsvg.SVG
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A loaded custom frame: raster (PNG/WebP/JPG) or vector (SVG). */
sealed class CustomFrameSource {
    abstract val width: Int
    abstract val height: Int
    class Raster(val bitmap: Bitmap) : CustomFrameSource() {
        override val width get() = bitmap.width
        override val height get() = bitmap.height
    }
    class Vector(val svg: SVG, override val width: Int, override val height: Int) : CustomFrameSource()
}

class FrameResources(
    val customFrame: CustomFrameSource? = null,
    val logo: Bitmap? = null,
)

/**
 * Renders a [FrameDocument] + photo. The same code drives the editor preview
 * (scaled canvas), the live camera overlay (photo = null) and final export.
 */
object FrameCompositor {
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    fun resolvePalette(frame: BuiltInFrame, doc: FrameDocument): Palette =
        doc.accentOverride?.let { frame.palette.copy(accent = it.toInt()) } ?: frame.palette

    fun ctxFor(doc: FrameDocument, values: Map<DynamicField, String>, res: FrameResources): PaintCtx? {
        val frame = if (doc.isBuiltIn) BuiltInFrames.get(doc.builtInKey) else null
        frame ?: return null
        val fields = if (doc.showFrameFields) (doc.frameFields ?: frame.fields) else emptyList()
        return PaintCtx(frame, resolvePalette(frame, doc), values, fields, res.logo, doc.borderScale, doc.titleOverride ?: frame.title)
    }

    /** Output size: aspect from the document (or the photo / custom frame), long side ≤ [maxSide]. */
    fun canvasSize(doc: FrameDocument, photoW: Int, photoH: Int, res: FrameResources, maxSide: Int = 4096): Pair<Int, Int> {
        val ratio = doc.aspect.ratio
            ?: res.customFrame?.takeIf { doc.isCustom && doc.customMode == CustomFrameMode.OVERLAY }?.let { it.width.toFloat() / it.height }
            ?: (photoW.toFloat() / max(1, photoH))
        val long = min(maxSide, max(photoW, photoH).coerceAtLeast(1080))
        return if (ratio >= 1f) long to max(1, (long / ratio).roundToInt()) else max(1, (long * ratio).roundToInt()) to long
    }

    /** Where the photo is visible inside a canvas of [w] x [h]. */
    fun photoRect(doc: FrameDocument, w: Int, h: Int, values: Map<DynamicField, String>, res: FrameResources): RectF {
        val wf = w.toFloat(); val hf = h.toFloat()
        ctxFor(doc, values, res)?.let { ctx -> return Painters.of(ctx.frame.painter).photoRect(wf, hf, ctx) }
        if (doc.isCustom && doc.customMode == CustomFrameMode.BACKGROUND) {
            val m = min(wf, hf) * 0.1f
            return RectF(m, m, wf - m, hf - m)
        }
        return RectF(0f, 0f, wf, hf)
    }

    fun render(
        canvas: Canvas,
        w: Int,
        h: Int,
        doc: FrameDocument,
        photo: Bitmap?,
        values: Map<DynamicField, String>,
        res: FrameResources,
    ) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val ctx = ctxFor(doc, values, res)
        val painter = ctx?.let { Painters.of(it.frame.painter) }
        val pr = photoRect(doc, w, h, values, res)
        val radius = if (painter != null && ctx != null) painter.photoRadius(wf, hf, ctx) else 0f
        val photoClip = Path().apply { addRoundRect(pr, radius, radius, Path.Direction.CW) }
        // Never paint outside the composition (Compose canvases are not clipped to bounds).
        val outer = canvas.save()
        canvas.clipRect(0f, 0f, wf, hf)

        // 1. Background outside the photo area.
        canvas.save()
        canvas.clipOutPath(photoClip)
        canvas.drawColor(doc.backgroundColor.toInt())
        if (painter != null && ctx != null) painter.drawBackground(canvas, wf, hf, ctx)
        if (doc.isCustom && doc.customMode == CustomFrameMode.BACKGROUND) drawCustom(canvas, wf, hf, doc, res, cover = true)
        canvas.restore()

        // 2. Photo inside its area.
        if (photo != null) {
            canvas.save()
            canvas.clipPath(photoClip)
            canvas.drawColor(doc.backgroundColor.toInt())
            if (doc.isCustom && doc.customMode == CustomFrameMode.BACKGROUND) drawCustom(canvas, wf, hf, doc, res, cover = true)
            drawPhoto(canvas, photo, pr, doc.photoTransform, wf, hf)
            canvas.restore()
        }

        // 3. Frame overlays.
        if (painter != null && ctx != null) painter.drawOverlay(canvas, wf, hf, ctx)
        if (doc.isCustom && doc.customMode == CustomFrameMode.OVERLAY) drawCustom(canvas, wf, hf, doc, res, cover = false)

        // 4. Free text block, logo, watermark.
        if (doc.textBlock.enabled) drawTextBlock(canvas, wf, hf, doc.textBlock, values)
        if (doc.logo.enabled) res.logo?.let { drawLogo(canvas, wf, hf, it, doc.logo) }
        drawWatermark(canvas, wf, hf, doc.watermark, res.logo)
        canvas.restoreToCount(outer)
    }

    fun renderToBitmap(doc: FrameDocument, photo: Bitmap, values: Map<DynamicField, String>, res: FrameResources, maxSide: Int = 4096): Bitmap {
        val (w, h) = canvasSize(doc, photo.width, photo.height, res, maxSide)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        render(Canvas(out), w, h, doc, photo, values, res)
        return out
    }

    private fun drawPhoto(c: Canvas, photo: Bitmap, pr: RectF, t: LayerTransform, w: Float, h: Float) {
        // Cover-fit into the photo rect, then apply the user transform around the rect centre.
        val s = max(pr.width() / photo.width, pr.height() / photo.height)
        val pw = photo.width * s; val ph = photo.height * s
        c.save()
        c.translate(pr.centerX() + t.dx * w, pr.centerY() + t.dy * h)
        c.rotate(t.rotation)
        c.scale(t.scale, t.scale)
        bitmapPaint.alpha = (t.opacity.coerceIn(0f, 1f) * 255).toInt()
        c.drawBitmap(photo, null, RectF(-pw / 2, -ph / 2, pw / 2, ph / 2), bitmapPaint)
        bitmapPaint.alpha = 255
        c.restore()
    }

    private fun drawCustom(c: Canvas, w: Float, h: Float, doc: FrameDocument, res: FrameResources, cover: Boolean) {
        val src = res.customFrame ?: return
        val t = doc.frameTransform
        val s = if (cover) max(w / src.width, h / src.height) else min(w / src.width, h / src.height)
        val fw = src.width * s; val fh = src.height * s
        c.save()
        c.translate(w / 2 + t.dx * w, h / 2 + t.dy * h)
        c.rotate(t.rotation)
        c.scale(t.scale, t.scale)
        val dst = RectF(-fw / 2, -fh / 2, fw / 2, fh / 2)
        val alpha = (t.opacity.coerceIn(0f, 1f) * 255).toInt()
        when (src) {
            is CustomFrameSource.Raster -> { bitmapPaint.alpha = alpha; c.drawBitmap(src.bitmap, null, dst, bitmapPaint); bitmapPaint.alpha = 255 }
            is CustomFrameSource.Vector -> {
                val layer = if (alpha < 255) c.saveLayerAlpha(dst, alpha) else -1
                src.svg.renderToCanvas(c, dst)
                if (layer >= 0) c.restoreToCount(layer)
            }
        }
        c.restore()
    }

    private fun anchorPoint(a: Anchor, w: Float, h: Float, m: Float): Pair<Float, Float> = when (a) {
        Anchor.TOP_LEFT -> m to m; Anchor.TOP_CENTER -> w / 2 to m; Anchor.TOP_RIGHT -> w - m to m
        Anchor.CENTER -> w / 2 to h / 2
        Anchor.BOTTOM_LEFT -> m to h - m; Anchor.BOTTOM_CENTER -> w / 2 to h - m; Anchor.BOTTOM_RIGHT -> w - m to h - m
    }

    /** Offset so the block's anchor corner sits at the anchor point. */
    private fun align(a: Anchor, bw: Float, bh: Float): Pair<Float, Float> = when (a) {
        Anchor.TOP_LEFT -> 0f to 0f; Anchor.TOP_CENTER -> -bw / 2 to 0f; Anchor.TOP_RIGHT -> -bw to 0f
        Anchor.CENTER -> -bw / 2 to -bh / 2
        Anchor.BOTTOM_LEFT -> 0f to -bh; Anchor.BOTTOM_CENTER -> -bw / 2 to -bh; Anchor.BOTTOM_RIGHT -> -bw to -bh
    }

    fun textBlockLines(cfg: TextBlockConfig, values: Map<DynamicField, String>): List<String> = cfg.fields.mapNotNull { f ->
        if (f == DynamicField.LOGO) null else values[f]?.takeIf { it.isNotBlank() }
    }

    /** Bounds of the free text block (used for hit-testing gestures in the editor). */
    fun textBlockBounds(w: Float, h: Float, cfg: TextBlockConfig, values: Map<DynamicField, String>): RectF? {
        val lines = textBlockLines(cfg, values)
        if (lines.isEmpty()) return null
        val u = min(w, h) / 1000f * cfg.transform.scale.coerceIn(0.3f, 4f)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f * u }
        val pad = 16f * u
        val bw = min(w * 0.92f, lines.maxOf { p.measureText(it) } + 2 * pad)
        val bh = lines.size * 40f * u + 2 * pad - 10f * u
        val (ax, ay) = anchorPoint(cfg.anchor, w, h, min(w, h) * 0.03f)
        val (ox, oy) = align(cfg.anchor, bw, bh)
        val left = ax + ox + cfg.transform.dx * w; val top = ay + oy + cfg.transform.dy * h
        return RectF(left, top, left + bw, top + bh)
    }

    private fun drawTextBlock(c: Canvas, w: Float, h: Float, cfg: TextBlockConfig, values: Map<DynamicField, String>) {
        val lines = textBlockLines(cfg, values)
        val r = textBlockBounds(w, h, cfg, values) ?: return
        val u = min(w, h) / 1000f * cfg.transform.scale.coerceIn(0.3f, 4f)
        val pad = 16f * u
        if (cfg.background) c.drawRoundRect(r, 10f * u, 10f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cfg.backgroundColor.toInt() })
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 30f * u; color = cfg.color.toInt()
            if (!cfg.background) setShadowLayer(4f * u, 0f, 1.5f * u, Color.argb(170, 0, 0, 0))
        }
        lines.forEachIndexed { i, s ->
            val t = android.text.TextUtils.ellipsize(s, p, r.width() - 2 * pad, android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(t, r.left + pad, r.top + pad + 30f * u + i * 40f * u - 6f * u, p)
        }
    }

    fun logoBounds(w: Float, h: Float, logo: Bitmap, cfg: LogoConfig): RectF {
        val size = min(w, h) * cfg.sizeFraction.coerceIn(0.03f, 0.6f) * cfg.transform.scale.coerceIn(0.2f, 5f)
        val s = size / max(logo.width, logo.height)
        val lw = logo.width * s; val lh = logo.height * s
        val (ax, ay) = anchorPoint(cfg.anchor, w, h, min(w, h) * 0.035f)
        val (ox, oy) = align(cfg.anchor, lw, lh)
        val left = ax + ox + cfg.transform.dx * w; val top = ay + oy + cfg.transform.dy * h
        return RectF(left, top, left + lw, top + lh)
    }

    private fun drawLogo(c: Canvas, w: Float, h: Float, logo: Bitmap, cfg: LogoConfig) {
        val r = logoBounds(w, h, logo, cfg)
        c.save()
        c.rotate(cfg.transform.rotation, r.centerX(), r.centerY())
        bitmapPaint.alpha = (cfg.transform.opacity.coerceIn(0f, 1f) * 255).toInt()
        c.drawBitmap(logo, null, r, bitmapPaint)
        bitmapPaint.alpha = 255
        c.restore()
    }

    private fun drawWatermark(c: Canvas, w: Float, h: Float, cfg: WatermarkConfig, logo: Bitmap?) {
        if (cfg.mode == WatermarkMode.NONE) return
        if (cfg.mode == WatermarkMode.TEXT && cfg.text.isBlank()) return
        if (cfg.mode == WatermarkMode.LOGO && logo == null) return
        val alpha = (cfg.opacity.coerceIn(0f, 1f) * 255).toInt()
        val size = min(w, h) * cfg.sizeFraction.coerceIn(0.02f, 0.5f) * cfg.transform.scale.coerceIn(0.2f, 5f)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cfg.color.toInt(); this.alpha = alpha; textSize = size
            typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
        }
        val logoPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
        fun drawOne(x: Float, y: Float) {
            c.save()
            c.rotate(cfg.rotation, x, y)
            if (cfg.mode == WatermarkMode.TEXT) {
                c.drawText(cfg.text, x, y + size / 3, textPaint)
            } else if (logo != null) {
                val s = size * 2.2f / max(logo.width, logo.height)
                val lw = logo.width * s; val lh = logo.height * s
                c.drawBitmap(logo, null, RectF(x - lw / 2, y - lh / 2, x + lw / 2, y + lh / 2), logoPaint)
            }
            c.restore()
        }
        if (cfg.tiled) {
            val step = size * 4f
            var y = step / 2
            var row = 0
            while (y < h + step) {
                var x = if (row % 2 == 0) step / 2 else step
                while (x < w + step) { drawOne(x, y); x += step * 1.6f }
                y += step; row++
            }
        } else {
            val (ax, ay) = anchorPoint(cfg.anchor, w, h, min(w, h) * 0.12f)
            drawOne(ax + cfg.transform.dx * w, ay + cfg.transform.dy * h)
        }
    }
}
