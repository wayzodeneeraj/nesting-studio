package com.geoproof.pro.frames

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.max
import kotlin.math.min

class PaintCtx(
    val frame: BuiltInFrame,
    val palette: Palette,
    val values: Map<DynamicField, String>,
    val fields: List<DynamicField>,
    val logo: Bitmap?,
    val border: Float,
    val title: String,
) {
    fun v(f: DynamicField): String? = if (f in fields) values[f]?.takeIf { it.isNotBlank() } else null
    val showLogo get() = logo != null && DynamicField.LOGO in fields
}

interface FramePainter {
    fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF
    fun photoRadius(w: Float, h: Float, ctx: PaintCtx): Float = 0f
    fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {}
    fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {}
}

internal object Draw {
    fun u(w: Float, h: Float) = min(w, h) / 1000f

    fun paint(color: Int, size: Float, bold: Boolean = false, serif: Boolean = false, mono: Boolean = false, italic: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; textSize = size; textAlign = align
            val base = when { serif -> Typeface.SERIF; mono -> Typeface.MONOSPACE; else -> Typeface.SANS_SERIF }
            val style = when { bold && italic -> Typeface.BOLD_ITALIC; bold -> Typeface.BOLD; italic -> Typeface.ITALIC; else -> Typeface.NORMAL }
            typeface = Typeface.create(base, style)
        }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = width }

    fun text(c: Canvas, s: String?, x: Float, baseline: Float, maxW: Float, p: TextPaint) {
        if (s.isNullOrBlank() || maxW <= 4f) return
        val t = TextUtils.ellipsize(s, p, maxW, TextUtils.TruncateAt.END).toString()
        c.drawText(t, x, baseline, p)
    }

    fun logo(c: Canvas, logo: Bitmap, box: RectF) {
        val s = min(box.width() / logo.width, box.height() / logo.height)
        val lw = logo.width * s; val lh = logo.height * s
        val r = RectF(box.centerX() - lw / 2, box.centerY() - lh / 2, box.centerX() + lw / 2, box.centerY() + lh / 2)
        c.drawBitmap(logo, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }

    fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
    fun onColor(bg: Int) = if (Color.luminance(bg) > 0.5f) Color.rgb(20, 24, 30) else Color.WHITE

    fun join(vararg s: String?) = s.filterNotNull().filter { it.isNotBlank() }.joinToString("  ·  ")

    fun dateTime(ctx: PaintCtx) = join(ctx.v(DynamicField.DATE), ctx.v(DynamicField.TIME))

    fun latLon(ctx: PaintCtx): String? {
        val la = ctx.v(DynamicField.LATITUDE); val lo = ctx.v(DynamicField.LONGITUDE)
        return if (la != null && lo != null) "$la, $lo" else la ?: lo
    }

    fun headline(ctx: PaintCtx): String? = ctx.title.takeIf { it.isNotBlank() }
        ?: ctx.v(DynamicField.ORGANIZATION) ?: ctx.v(DynamicField.EVENT) ?: ctx.v(DynamicField.PROJECT)

    fun labelled(ctx: PaintCtx): List<Pair<String, String>> = ctx.fields.mapNotNull { f ->
        val label = when (f) {
            DynamicField.LOGO -> return@mapNotNull null
            DynamicField.ORGANIZATION -> "Organization"; DynamicField.EVENT -> "Event"; DynamicField.PROJECT -> "Project"
            DynamicField.DEPARTMENT -> "Department"; DynamicField.USER_NAME -> "Name"; DynamicField.DATE -> "Date"
            DynamicField.TIME -> "Time"; DynamicField.LOCATION -> "Location"; DynamicField.LATITUDE -> "Latitude"
            DynamicField.LONGITUDE -> "Longitude"; DynamicField.REMARKS -> "Remarks"; DynamicField.REFERENCE -> "Ref. no."
        }
        ctx.v(f)?.let { label to it }
    }

    fun shadow(p: TextPaint, u: Float): TextPaint = p.apply { setShadowLayer(4f * u, 0f, 1.5f * u, Color.argb(170, 0, 0, 0)) }
}

object Painters {
    fun of(kind: PainterKind): FramePainter = when (kind) {
        PainterKind.BANNER_BOTTOM -> BannerBottom
        PainterKind.GLASS_BAR -> GlassBar
        PainterKind.HEADER_FOOTER -> HeaderFooter
        PainterKind.INSPECTION_PANEL -> InspectionPanel
        PainterKind.HAZARD -> Hazard
        PainterKind.CERTIFICATE -> Certificate
        PainterKind.POLAROID -> Polaroid
        PainterKind.FILM -> Film
        PainterKind.SOCIAL_CARD -> SocialCard
        PainterKind.RESEARCH_PLATE -> ResearchPlate
        PainterKind.CORNER_BRACKETS -> CornerBrackets
        PainterKind.BLUEPRINT -> Blueprint
        PainterKind.RIBBON -> Ribbon
        PainterKind.CLASSIC_MAT -> ClassicMat
    }
}

private object BannerBottom : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx) = RectF(0f, 0f, w, h)
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        val bh = min(h * 0.35f, 190f * u * ctx.border.coerceIn(0.6f, 1.8f))
        val top = h - bh
        c.drawRect(0f, top, w, h, Draw.fill(Draw.withAlpha(p.primary, 236)))
        c.drawRect(0f, top, w, top + 10f * u, Draw.fill(p.accent))
        val pad = 28f * u
        var x = pad
        if (ctx.showLogo) {
            val s = bh - 2 * pad - 10f * u
            Draw.logo(c, ctx.logo!!, RectF(x, top + 10f * u + pad, x + s, top + 10f * u + pad + s))
            x += s + pad
        }
        val leftW = (w - x - pad) * 0.6f
        val head = Draw.headline(ctx)
        val sub = Draw.join(*listOf(DynamicField.EVENT, DynamicField.PROJECT, DynamicField.DEPARTMENT)
            .mapNotNull { ctx.v(it) }.filter { it != head }.toTypedArray())
        val mid = top + 10f * u + (bh - 10f * u) / 2f
        Draw.text(c, head, x, mid - 4f * u, leftW, Draw.paint(p.text, 44f * u, bold = true))
        Draw.text(c, sub, x, mid + 40f * u, leftW, Draw.paint(p.muted, 30f * u))
        val rp = Draw.paint(p.text, 30f * u, align = Paint.Align.RIGHT)
        val rightW = (w - x - pad) * 0.38f
        Draw.text(c, Draw.dateTime(ctx), w - pad, mid - 4f * u, rightW, rp)
        Draw.text(c, ctx.v(DynamicField.LOCATION) ?: Draw.latLon(ctx), w - pad, mid + 40f * u, rightW, Draw.paint(p.muted, 26f * u, align = Paint.Align.RIGHT))
    }
}

private object GlassBar : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx) = RectF(0f, 0f, w, h)
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        val rows = Draw.labelled(ctx).filter { it.first != "Organization" }
        val org = ctx.v(DynamicField.ORGANIZATION) ?: ctx.title.takeIf { it.isNotBlank() }
        val cols = if (rows.size > 3 && w > h * 0.9f) 2 else 1
        val perCol = (rows.size + cols - 1) / max(1, cols)
        val lineH = 38f * u
        val pad = 26f * u
        val bh = (pad * 2 + (if (org != null) 52f * u else 0f) + perCol * lineH).coerceAtMost(h * 0.5f) * ctx.border.coerceIn(0.8f, 1.4f)
        val top = h - bh
        c.drawRect(0f, top, w, h, Draw.fill(Color.argb(150, 0, 0, 0)))
        c.drawRect(0f, top, 10f * u, h, Draw.fill(p.accent))
        var y = top + pad
        val logoS = if (ctx.showLogo) min(bh - 2 * pad, 150f * u) else 0f
        val textRight = w - pad - (if (logoS > 0) logoS + pad else 0f)
        if (org != null) { Draw.text(c, org, pad + 10f * u, y + 38f * u, textRight - pad, Draw.paint(Color.WHITE, 40f * u, bold = true)); y += 52f * u }
        val colW = (textRight - pad - 10f * u) / cols
        val lp = Draw.paint(p.accent, 24f * u, bold = true)
        val vp = Draw.paint(Color.WHITE, 27f * u)
        rows.forEachIndexed { i, (label, value) ->
            val col = i / max(1, perCol); val row = i % max(1, perCol)
            val x = pad + 10f * u + col * colW
            val by = y + row * lineH + 28f * u
            val lw = min(colW * 0.35f, lp.measureText("$label ") + 6f * u)
            Draw.text(c, label.uppercase(), x, by, lw, lp)
            Draw.text(c, value, x + lw, by, colW - lw - 12f * u, vp)
        }
        if (logoS > 0) Draw.logo(c, ctx.logo!!, RectF(w - pad - logoS, top + (bh - logoS) / 2, w - pad, top + (bh + logoS) / 2))
    }
}

private object HeaderFooter : FramePainter {
    private fun dims(w: Float, h: Float, ctx: PaintCtx): FloatArray {
        val u = Draw.u(w, h); val b = ctx.border.coerceIn(0.5f, 2f)
        return floatArrayOf(150f * u * b, 100f * u * b, 30f * u * b)
    }
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF { val (hd, ft, sd) = dims(w, h, ctx); return RectF(sd, hd, w - sd, h - ft) }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette; val (hd, ft, _) = dims(w, h, ctx)
        c.drawColor(p.secondary)
        c.drawRect(0f, 0f, w, hd, Draw.fill(p.primary))
        c.drawRect(0f, hd - 9f * u, w, hd, Draw.fill(p.accent))
        val pad = 28f * u
        var x = pad
        if (ctx.showLogo) { val s = hd - 2 * pad; Draw.logo(c, ctx.logo!!, RectF(x, pad - 4f * u, x + s, pad - 4f * u + s)); x += s + pad }
        val head = Draw.headline(ctx)
        val sub = Draw.join(ctx.v(DynamicField.DEPARTMENT), ctx.v(DynamicField.EVENT).takeIf { it != head }, ctx.v(DynamicField.PROJECT).takeIf { it != head })
        Draw.text(c, head, x, hd * 0.47f, w - x - pad, Draw.paint(p.text, 44f * u, bold = true))
        Draw.text(c, sub, x, hd * 0.47f + 40f * u, w - x - pad, Draw.paint(Draw.withAlpha(p.text, 210), 28f * u))
        val fy = h - ft / 2f + 10f * u
        val tp = Draw.paint(p.primary, 28f * u, bold = true)
        Draw.text(c, Draw.join(Draw.dateTime(ctx), ctx.v(DynamicField.REFERENCE)), pad, fy, w * 0.45f, tp)
        Draw.text(c, ctx.v(DynamicField.LOCATION) ?: Draw.latLon(ctx), w - pad, fy, w * 0.5f, Draw.paint(p.muted, 26f * u, align = Paint.Align.RIGHT))
    }
}

private object InspectionPanel : FramePainter {
    private fun landscape(w: Float, h: Float) = w >= h * 1.15f
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val m = 22f * Draw.u(w, h) * ctx.border.coerceIn(0.5f, 2f)
        return if (landscape(w, h)) RectF(m, m, w * 0.68f - m / 2, h - m) else RectF(m, m, w - m, h * 0.70f - m / 2)
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        c.drawColor(p.secondary)
        val pr = photoRect(w, h, ctx)
        val m = pr.left
        val panel = if (landscape(w, h)) RectF(pr.right + m, m, w - m, h - m) else RectF(m, pr.bottom + m, w - m, h - m)
        c.drawRect(panel, Draw.stroke(p.accent, 3f * u))
        val titleH = min(panel.height() * 0.2f, 70f * u)
        c.drawRect(panel.left, panel.top, panel.right, panel.top + titleH, Draw.fill(p.primary))
        val tp = Draw.paint(Draw.onColor(p.primary), 30f * u, bold = true)
        val logoS = if (ctx.showLogo) titleH - 10f * u else 0f
        Draw.text(c, ctx.title.ifBlank { "INSPECTION" }, panel.left + 18f * u, panel.top + titleH / 2 + 11f * u, panel.width() - 36f * u - logoS, tp)
        if (logoS > 0) Draw.logo(c, ctx.logo!!, RectF(panel.right - 8f * u - logoS, panel.top + 5f * u, panel.right - 8f * u, panel.top + 5f * u + logoS))
        val rows = Draw.labelled(ctx)
        if (rows.isEmpty()) return
        val area = RectF(panel.left, panel.top + titleH, panel.right, panel.bottom)
        val twoCol = !landscape(w, h) && rows.size > 4
        val perCol = if (twoCol) (rows.size + 1) / 2 else rows.size
        val rowH = min(area.height() / perCol, 64f * u)
        val colW = area.width() / (if (twoCol) 2 else 1)
        val lp = Draw.paint(p.muted, min(22f * u, rowH * 0.36f), bold = true)
        val vp = Draw.paint(p.text, min(27f * u, rowH * 0.44f))
        val grid = Draw.stroke(Draw.withAlpha(p.muted, 90), 1.5f * u)
        rows.forEachIndexed { i, (label, value) ->
            val col = i / perCol; val row = i % perCol
            val x = area.left + col * colW; val y = area.top + row * rowH
            if (row > 0) c.drawLine(x + 10f * u, y, x + colW - 10f * u, y, grid)
            val lw = colW * 0.36f
            Draw.text(c, label.uppercase(), x + 16f * u, y + rowH / 2 + lp.textSize * 0.35f, lw - 16f * u, lp)
            Draw.text(c, value, x + lw, y + rowH / 2 + vp.textSize * 0.35f, colW - lw - 14f * u, vp)
        }
        if (twoCol) c.drawLine(area.left + colW, area.top + 8f * u, area.left + colW, area.top + perCol * rowH - 8f * u, grid)
    }
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        c.drawRect(photoRect(w, h, ctx), Draw.stroke(ctx.palette.accent, 3f * Draw.u(w, h)))
    }
}

private object Hazard : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val b = 55f * Draw.u(w, h) * ctx.border.coerceIn(0.4f, 2.5f)
        return RectF(b, b, w - b, h - b)
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        c.drawColor(Color.rgb(17, 17, 17))
        val step = 70f * u
        val stripe = Draw.fill(p.accent)
        var x = -h
        while (x < w + h) {
            val path = Path().apply { moveTo(x, 0f); lineTo(x + step / 2, 0f); lineTo(x + step / 2 + h, h); lineTo(x + h, h); close() }
            c.drawPath(path, stripe); x += step
        }
    }
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette; val pr = photoRect(w, h, ctx)
        val info = Draw.join(ctx.v(DynamicField.PROJECT), Draw.dateTime(ctx), ctx.v(DynamicField.LOCATION) ?: Draw.latLon(ctx))
        val plateW = min(pr.width() * 0.9f, 900f * u); val plateH = if (info.isBlank()) 64f * u else 108f * u
        val r = RectF(pr.centerX() - plateW / 2, pr.bottom - plateH - 22f * u, pr.centerX() + plateW / 2, pr.bottom - 22f * u)
        c.drawRoundRect(r, 8f * u, 8f * u, Draw.fill(Color.argb(225, 17, 17, 17)))
        c.drawRoundRect(r, 8f * u, 8f * u, Draw.stroke(p.accent, 3f * u))
        Draw.text(c, ctx.title.ifBlank { "SITE" }, r.centerX(), r.top + 44f * u, r.width() - 30f * u, Draw.paint(p.accent, 36f * u, bold = true, align = Paint.Align.CENTER))
        if (info.isNotBlank()) Draw.text(c, info, r.centerX(), r.top + 86f * u, r.width() - 30f * u, Draw.paint(Color.WHITE, 26f * u, align = Paint.Align.CENTER))
    }
}

private object Certificate : FramePainter {
    private fun portrait(w: Float, h: Float) = h > w
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF =
        if (portrait(w, h)) RectF(w * 0.2f, h * 0.2f, w * 0.8f, h * 0.56f) else RectF(w * 0.09f, h * 0.27f, w * 0.44f, h * 0.8f)
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        c.drawColor(p.secondary)
        val o = 30f * u; val i = 52f * u
        c.drawRect(o, o, w - o, h - o, Draw.stroke(p.accent, 12f * u))
        c.drawRect(i, i, w - i, h - i, Draw.stroke(p.accent, 3f * u))
        // Corner ornaments
        val orn = Draw.fill(p.accent)
        for ((cx, cy) in listOf(i to i, w - i to i, i to h - i, w - i to h - i)) {
            val d = 22f * u
            c.drawPath(Path().apply { moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close() }, orn)
            c.drawCircle(cx, cy, 34f * u, Draw.stroke(p.accent, 2.5f * u))
        }
        if (ctx.showLogo) Draw.logo(c, ctx.logo!!, RectF(w / 2 - 55f * u, i + 18f * u, w / 2 + 55f * u, i + 128f * u))
        val titleY = if (ctx.showLogo) i + 175f * u else i + 110f * u
        Draw.text(c, ctx.title, w / 2, titleY, w - 2 * i - 60f * u, Draw.paint(p.primary, 52f * u, bold = true, serif = true, align = Paint.Align.CENTER).apply { letterSpacing = 0.06f })
        val pr = photoRect(w, h, ctx)
        c.drawRect(RectF(pr.left - 8f * u, pr.top - 8f * u, pr.right + 8f * u, pr.bottom + 8f * u), Draw.stroke(p.accent, 3f * u))
        val (tx, ty, tw) = if (portrait(w, h)) Triple(w / 2, pr.bottom + 90f * u, w - 2 * i - 60f * u) else Triple(w * 0.72f, pr.top + 60f * u, w * 0.46f)
        val center = Paint.Align.CENTER
        Draw.text(c, "Presented to", tx, ty, tw, Draw.paint(p.muted, 30f * u, serif = true, italic = true, align = center))
        Draw.text(c, ctx.v(DynamicField.USER_NAME) ?: "", tx, ty + 76f * u, tw, Draw.paint(p.primary, 58f * u, bold = true, serif = true, align = center))
        c.drawLine(tx - tw * 0.4f, ty + 96f * u, tx + tw * 0.4f, ty + 96f * u, Draw.stroke(p.accent, 2.5f * u))
        Draw.text(c, ctx.v(DynamicField.EVENT), tx, ty + 150f * u, tw, Draw.paint(p.text, 34f * u, serif = true, align = center))
        Draw.text(c, ctx.v(DynamicField.ORGANIZATION), tx, ty + 200f * u, tw, Draw.paint(p.muted, 30f * u, serif = true, align = center))
        Draw.text(c, ctx.v(DynamicField.DATE), tx, ty + 248f * u, tw, Draw.paint(p.muted, 28f * u, serif = true, align = center))
        // Seal
        val sx = if (portrait(w, h)) w - i - 110f * u else w - i - 120f * u
        val sy = h - i - 110f * u
        c.drawCircle(sx, sy, 62f * u, Draw.fill(Draw.withAlpha(p.accent, 230)))
        c.drawCircle(sx, sy, 50f * u, Draw.stroke(p.secondary, 3f * u))
        val star = Path()
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) 30f * u else 13f * u
            val a = Math.toRadians((k * 36 - 90).toDouble())
            val px = sx + (r * kotlin.math.cos(a)).toFloat(); val py = sy + (r * kotlin.math.sin(a)).toFloat()
            if (k == 0) star.moveTo(px, py) else star.lineTo(px, py)
        }
        star.close(); c.drawPath(star, Draw.fill(p.secondary))
    }
}

private object Polaroid : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val u = Draw.u(w, h); val s = 50f * u * ctx.border.coerceIn(0.5f, 2f)
        return RectF(s, s, w - s, h - max(s * 3.6f, h * 0.18f))
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        c.drawColor(p.secondary)
        val pr = photoRect(w, h, ctx)
        c.drawRect(RectF(pr.left - 2f * u, pr.top - 2f * u, pr.right + 2f * u, pr.bottom + 2f * u), Draw.fill(Draw.withAlpha(p.accent, 255)))
        val cy = (pr.bottom + h) / 2f
        val caption = ctx.v(DynamicField.REMARKS) ?: ctx.v(DynamicField.EVENT) ?: ctx.v(DynamicField.ORGANIZATION)
        Draw.text(c, caption, w / 2, cy + 6f * u, w - 2 * pr.left, Draw.paint(p.text, 50f * u, serif = true, italic = true, align = Paint.Align.CENTER))
        Draw.text(c, ctx.v(DynamicField.DATE), w - pr.left, h - 28f * u, w * 0.4f, Draw.paint(p.muted, 24f * u, align = Paint.Align.RIGHT))
    }
}

private object Film : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val u = Draw.u(w, h); val band = 100f * u * ctx.border.coerceIn(0.6f, 1.6f)
        return RectF(26f * u, band, w - 26f * u, h - band)
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette; val pr = photoRect(w, h, ctx)
        c.drawColor(p.primary)
        val hole = Draw.fill(Color.rgb(232, 226, 210))
        val hw = 34f * u; val hh = 46f * u; val gap = 72f * u
        var x = 30f * u
        while (x + hw < w) {
            c.drawRoundRect(RectF(x, (pr.top - hh) / 2, x + hw, (pr.top + hh) / 2), 6f * u, 6f * u, hole)
            c.drawRoundRect(RectF(x, pr.bottom + (h - pr.bottom - hh) / 2, x + hw, pr.bottom + (h - pr.bottom + hh) / 2), 6f * u, 6f * u, hole)
            x += gap
        }
        val tp = Draw.paint(p.accent, 22f * u, mono = true)
        Draw.text(c, ctx.v(DynamicField.REFERENCE)?.let { "▶ $it" } ?: "▶ GP", 34f * u, pr.top - 8f * u, w * 0.5f, tp)
        Draw.text(c, ctx.v(DynamicField.DATE), w - 34f * u, h - 10f * u, w * 0.5f, Draw.paint(p.accent, 22f * u, mono = true, align = Paint.Align.RIGHT))
    }
}

private object SocialCard : FramePainter {
    private fun textArea(w: Float, h: Float) = max(h * 0.2f, 230f * Draw.u(w, h))
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val m = 55f * Draw.u(w, h) * ctx.border.coerceIn(0.4f, 2f)
        return RectF(m, m, w - m, h - textArea(w, h))
    }
    override fun photoRadius(w: Float, h: Float, ctx: PaintCtx) = 36f * Draw.u(w, h)
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette; val pr = photoRect(w, h, ctx)
        c.drawColor(p.primary)
        val ty = pr.bottom + 40f * u
        var x = pr.left
        if (ctx.showLogo) {
            val s = 120f * u
            c.drawCircle(x + s / 2, ty + s / 2, s / 2, Draw.fill(Color.WHITE))
            Draw.logo(c, ctx.logo!!, RectF(x + s * 0.18f, ty + s * 0.18f, x + s * 0.82f, ty + s * 0.82f))
            x += s + 26f * u
        }
        val head = ctx.v(DynamicField.EVENT) ?: ctx.v(DynamicField.ORGANIZATION) ?: ctx.title
        val sub = Draw.join(ctx.v(DynamicField.ORGANIZATION).takeIf { it != head }, ctx.v(DynamicField.LOCATION))
        Draw.text(c, head, x, ty + 50f * u, pr.right - x, Draw.paint(p.text, 50f * u, bold = true))
        Draw.text(c, sub, x, ty + 96f * u, pr.right - x, Draw.paint(p.muted, 30f * u))
        c.drawRect(x, ty + 118f * u, x + 90f * u, ty + 126f * u, Draw.fill(p.accent))
        Draw.text(c, ctx.v(DynamicField.DATE), x, ty + 166f * u, pr.right - x, Draw.paint(p.accent, 28f * u, bold = true))
    }
}

private object ResearchPlate : FramePainter {
    private fun labelH(w: Float, h: Float, ctx: PaintCtx): Float {
        val rows = (Draw.labelled(ctx).size + 1) / 2
        return (90f + rows * 44f) * Draw.u(w, h)
    }
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val m = 46f * Draw.u(w, h) * ctx.border.coerceIn(0.5f, 2f)
        return RectF(m + 18f * Draw.u(w, h), m, w - m, h - labelH(w, h, ctx) - m * 0.6f)
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette; val pr = photoRect(w, h, ctx)
        c.drawColor(p.secondary)
        val tick = Draw.stroke(p.primary, 2f * u)
        val n = 50
        for (k in 0..n) {
            val len = if (k % 10 == 0) 20f * u else if (k % 5 == 0) 13f * u else 7f * u
            val x = pr.left + pr.width() * k / n
            c.drawLine(x, pr.bottom + 4f * u, x, pr.bottom + 4f * u + len, tick)
            val y = pr.top + pr.height() * k / n
            c.drawLine(pr.left - 4f * u, y, pr.left - 4f * u - len, y, tick)
        }
        val top = pr.bottom + 40f * u
        Draw.text(c, ctx.title.ifBlank { "SAMPLE" }, pr.left, top + 22f * u, w * 0.6f, Draw.paint(p.accent, 28f * u, bold = true).apply { letterSpacing = 0.08f })
        val rows = Draw.labelled(ctx)
        val colW = (w - pr.left - (w - pr.right)) / 2f
        val lp = Draw.paint(p.muted, 21f * u, mono = true); val vp = Draw.paint(p.text, 25f * u, mono = true)
        rows.forEachIndexed { i, (l, v) ->
            val col = i % 2; val row = i / 2
            val x = pr.left + col * colW; val y = top + 66f * u + row * 44f * u
            val lw = colW * 0.34f
            Draw.text(c, l.uppercase(), x, y, lw, lp)
            Draw.text(c, v, x + lw, y, colW - lw - 12f * u, vp)
        }
    }
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        c.drawRect(photoRect(w, h, ctx), Draw.stroke(ctx.palette.primary, 2.5f * Draw.u(w, h)))
    }
}

private object CornerBrackets : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx) = RectF(0f, 0f, w, h)
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        val i = 36f * u; val l = 95f * u
        val sp = Draw.stroke(p.accent, 9f * u * ctx.border.coerceIn(0.4f, 2.5f)).apply { strokeCap = Paint.Cap.SQUARE; setShadowLayer(3f * u, 0f, 1f * u, Color.argb(120, 0, 0, 0)) }
        c.drawLines(floatArrayOf(i, i, i + l, i, i, i, i, i + l, w - i, i, w - i - l, i, w - i, i, w - i, i + l,
            i, h - i, i + l, h - i, i, h - i, i, h - i - l, w - i, h - i, w - i - l, h - i, w - i, h - i, w - i, h - i - l), sp)
        val head = ctx.title.ifBlank { null } ?: ctx.v(DynamicField.PROJECT) ?: ctx.v(DynamicField.ORGANIZATION)
        Draw.text(c, head, i + 30f * u, i + 60f * u, w * 0.7f, Draw.shadow(Draw.paint(p.text, 36f * u, bold = true), u))
        Draw.text(c, Draw.dateTime(ctx), i + 30f * u, h - i - 30f * u, w * 0.45f, Draw.shadow(Draw.paint(p.text, 28f * u), u))
        Draw.text(c, Draw.latLon(ctx) ?: ctx.v(DynamicField.LOCATION), w - i - 30f * u, h - i - 30f * u, w * 0.48f, Draw.shadow(Draw.paint(p.text, 26f * u, align = Paint.Align.RIGHT), u))
    }
}

private object Blueprint : FramePainter {
    private fun tb(w: Float, h: Float) = 210f * Draw.u(w, h)
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val m = 40f * Draw.u(w, h) * ctx.border.coerceIn(0.5f, 2f)
        return RectF(m, m, w - m, h - tb(w, h) - m)
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        c.drawColor(p.primary)
        val minor = Draw.stroke(Color.argb(28, 255, 255, 255), 1f * u); val major = Draw.stroke(Color.argb(55, 255, 255, 255), 1.5f * u)
        var k = 0; var x = 0f
        while (x <= w) { c.drawLine(x, 0f, x, h, if (k % 4 == 0) major else minor); x += 25f * u; k++ }
        k = 0; var y = 0f
        while (y <= h) { c.drawLine(0f, y, w, y, if (k % 4 == 0) major else minor); y += 25f * u; k++ }
        val pr = photoRect(w, h, ctx)
        val box = RectF(pr.left, pr.bottom + 24f * u, pr.right, h - 24f * u)
        val line = Draw.stroke(Color.WHITE, 2.5f * u)
        c.drawRect(box, line)
        val logoW = if (ctx.showLogo) box.height() else 0f
        val c1 = box.left + logoW
        val c2 = c1 + (box.width() - logoW) * 0.38f
        val c3 = c2 + (box.width() - logoW) * 0.24f
        val c4 = c3 + (box.width() - logoW) * 0.22f
        listOf(c1, c2, c3, c4).forEach { if (it > box.left + 1) c.drawLine(it, box.top, it, box.bottom, line) }
        val midY = box.centerY()
        listOf(c2, c3, c4).forEach { c.drawLine(it, midY, if (it == c4) box.right else (if (it == c2) c3 else c4), midY, line) }
        c.drawLine(c4, midY, box.right, midY, line)
        if (logoW > 0) Draw.logo(c, ctx.logo!!, RectF(box.left + 12f * u, box.top + 12f * u, c1 - 12f * u, box.bottom - 12f * u))
        val lp = Draw.paint(p.muted, 17f * u, bold = true); val vp = Draw.paint(Color.WHITE, 24f * u, mono = true)
        Draw.text(c, "TITLE", c1 + 12f * u, box.top + 26f * u, c2 - c1, lp)
        Draw.text(c, ctx.title.ifBlank { "PHOTOGRAPH" }, c1 + 12f * u, box.top + 72f * u, c2 - c1 - 24f * u, Draw.paint(Color.WHITE, 34f * u, bold = true))
        Draw.text(c, ctx.v(DynamicField.LOCATION) ?: Draw.latLon(ctx), c1 + 12f * u, box.bottom - 22f * u, c2 - c1 - 24f * u, Draw.paint(p.muted, 22f * u))
        fun cell(label: String, value: String?, x0: Float, x1: Float, top: Float) {
            Draw.text(c, label, x0 + 10f * u, top + 24f * u, x1 - x0 - 20f * u, lp)
            Draw.text(c, value ?: "—", x0 + 10f * u, top + 60f * u, x1 - x0 - 20f * u, vp)
        }
        cell("PROJECT", ctx.v(DynamicField.PROJECT), c2, c3, box.top)
        cell("DRAWN / TAKEN BY", ctx.v(DynamicField.USER_NAME), c2, c3, midY)
        cell("DATE", ctx.v(DynamicField.DATE), c3, c4, box.top)
        cell("REF.", ctx.v(DynamicField.REFERENCE), c3, c4, midY)
        cell("SCALE", "N.T.S.", c4, box.right, box.top)
        cell("SHEET", "1 / 1", c4, box.right, midY)
    }
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        c.drawRect(photoRect(w, h, ctx), Draw.stroke(Color.WHITE, 3f * Draw.u(w, h)))
    }
}

private object Ribbon : FramePainter {
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx) = RectF(0f, 0f, w, h)
    override fun drawOverlay(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette
        val text = ctx.v(DynamicField.EVENT) ?: ctx.title.ifBlank { null } ?: ctx.v(DynamicField.ORGANIZATION) ?: "EVENT"
        val bw = 92f * u * ctx.border.coerceIn(0.6f, 1.8f); val d = 300f * u
        c.save()
        c.translate(w - d * 0.70710677f, d * 0.70710677f)
        c.rotate(45f)
        val r = RectF(-d, -bw / 2, d, bw / 2)
        c.drawRect(r, Draw.fill(p.primary).apply { setShadowLayer(8f * u, 0f, 3f * u, Color.argb(120, 0, 0, 0)) })
        c.drawLine(-d, -bw / 2 + 7f * u, d, -bw / 2 + 7f * u, Draw.stroke(p.accent, 3f * u))
        c.drawLine(-d, bw / 2 - 7f * u, d, bw / 2 - 7f * u, Draw.stroke(p.accent, 3f * u))
        Draw.text(c, text.uppercase(), 0f, 13f * u, d * 0.95f, Draw.paint(p.text, 36f * u, bold = true, align = Paint.Align.CENTER))
        c.restore()
        Draw.text(c, Draw.join(ctx.v(DynamicField.ORGANIZATION), ctx.v(DynamicField.DATE)), 40f * u, h - 40f * u, w * 0.8f, Draw.shadow(Draw.paint(Color.WHITE, 32f * u, bold = true), u))
    }
}

private object ClassicMat : FramePainter {
    private fun caption(ctx: PaintCtx) = Draw.join(Draw.headline(ctx), ctx.v(DynamicField.DATE), ctx.v(DynamicField.LOCATION))
    override fun photoRect(w: Float, h: Float, ctx: PaintCtx): RectF {
        val b = 60f * Draw.u(w, h) * ctx.border.coerceIn(0.2f, 3f)
        val bottom = if (caption(ctx).isNotBlank()) max(b * 1.8f, 90f * Draw.u(w, h)) else b
        return RectF(b, b, w - b, h - bottom)
    }
    override fun drawBackground(c: Canvas, w: Float, h: Float, ctx: PaintCtx) {
        val u = Draw.u(w, h); val p = ctx.palette; val pr = photoRect(w, h, ctx)
        c.drawColor(p.secondary)
        val o = 14f * u
        c.drawRect(RectF(pr.left - o, pr.top - o, pr.right + o, pr.bottom + o), Draw.stroke(p.accent, 3f * u))
        val cap = caption(ctx)
        if (cap.isNotBlank()) Draw.text(c, cap, w / 2, (pr.bottom + h) / 2 + 12f * u, w - 2 * pr.left, Draw.paint(p.text, 30f * u, serif = true, align = Paint.Align.CENTER))
    }
}
