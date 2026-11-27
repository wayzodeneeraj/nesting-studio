package com.geoproof.pro.stamp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.Formatters
import kotlin.math.max
import kotlin.math.min

data class StampFormats(val dateFormat: DateFormatChoice, val use24h: Boolean, val coordinateFormat: CoordinateFormat)

/**
 * Draws GPS / information stamps. All dimensions derive from the target
 * image's shorter side, so drawing onto a preview-sized canvas produces the
 * same proportions as the full-resolution photo.
 */
object StampRenderer {

    data class Line(val label: String?, val value: String, val fromGps: Boolean, val warn: Boolean = false, val maxLines: Int = 1)

    fun formatsFor(config: StampConfig, appDate: DateFormatChoice, app24h: Boolean, appCoord: CoordinateFormat) =
        StampFormats(config.dateFormat ?: appDate, config.use24h ?: app24h, config.coordinateFormat ?: appCoord)

    fun buildLines(config: StampConfig, data: StampData, f: StampFormats): List<Line> {
        val fields = config.fields.toSet()
        val out = mutableListOf<Line>()
        val fix = data.fix
        val labels = config.showLabels
        fun lbl(s: String) = if (labels) s else null

        for (field in config.fields) {
            when (field) {
                StampField.ORGANIZATION -> data.organization?.takeIf { it.isNotBlank() && !headerUsesOrganization(config) }
                    ?.let { out += Line(lbl("Organization"), it, false) }
                StampField.PROJECT -> data.projectName?.takeIf { it.isNotBlank() }?.let { out += Line(lbl("Project"), it, false) }
                StampField.REFERENCE -> data.referenceNo?.takeIf { it.isNotBlank() }?.let { out += Line(lbl("Ref. no."), it, false) }
                StampField.DATE -> {
                    val d = Formatters.date(data.timestamp, f.dateFormat)
                    if (StampField.TIME in fields && !labels) {
                        out += Line(null, "$d  ${Formatters.time(data.timestamp, f.use24h)} ${Formatters.timeZone(data.timestamp)}", false)
                    } else out += Line(lbl("Date"), d, false)
                }
                StampField.TIME -> if (labels || StampField.DATE !in fields) {
                    out += Line(lbl("Time"), "${Formatters.time(data.timestamp, f.use24h)} ${Formatters.timeZone(data.timestamp)}", false)
                }
                StampField.LATITUDE -> when {
                    fix == null -> out += Line(lbl("Location"), "Location unavailable", true, warn = true)
                    !labels && StampField.LONGITUDE in fields ->
                        out += Line(null, Formatters.latLong(fix.latitude, fix.longitude, f.coordinateFormat), true)
                    else -> out += Line(lbl("Latitude"), Formatters.latitude(fix.latitude, f.coordinateFormat), true)
                }
                StampField.LONGITUDE -> when {
                    fix == null -> if (StampField.LATITUDE !in fields) out += Line(lbl("Location"), "Location unavailable", true, warn = true)
                    !labels && StampField.LATITUDE in fields -> Unit
                    else -> out += Line(lbl("Longitude"), Formatters.longitude(fix.longitude, f.coordinateFormat), true)
                }
                StampField.ACCURACY -> fix?.accuracyM?.let {
                    out += Line(lbl("Accuracy"), "${Formatters.accuracy(it)} (${providerLabel(fix.provider)})", true)
                }
                StampField.ALTITUDE -> fix?.altitudeM?.let { out += Line(lbl("Altitude"), Formatters.altitude(it), true) }
                StampField.ADDRESS -> if (fix != null) {
                    val a = data.address?.fullAddress
                    out += if (a != null) Line(lbl("Address"), a, true, maxLines = 3) else Line(lbl("Address"), "Address unavailable", true, warn = true)
                }
                StampField.CITY -> data.address?.city?.let { out += Line(lbl("City"), it, true) }
                StampField.STATE -> data.address?.state?.let { out += Line(lbl("State"), it, true) }
                StampField.COUNTRY -> data.address?.country?.let { out += Line(lbl("Country"), it, true) }
                StampField.POSTAL_CODE -> data.address?.postalCode?.let { out += Line(lbl("Postal code"), it, true) }
                StampField.COMPASS -> data.bearingDeg?.let { out += Line(lbl("Direction"), Formatters.compass(it), true) }
                StampField.REMARKS -> data.remarks?.takeIf { it.isNotBlank() }?.let { out += Line(lbl("Remarks"), it, false, maxLines = 3) }
                StampField.LOGO -> Unit
            }
        }
        if (fix?.isMock == true) out += Line(null, "⚠ Device reported a mock (simulated) location", true, warn = true)
        return out
    }

    private fun providerLabel(p: String) = when (p.lowercase()) {
        "gps" -> "GPS"; "network" -> "Network"; "fused" -> "Fused"; else -> p.uppercase()
    }

    private fun headerUsesOrganization(c: StampConfig) =
        c.title.isBlank() && (c.style == StampStyle.EDUCATIONAL || c.style == StampStyle.CORPORATE)

    fun typeface(font: StampFont, bold: Boolean = false): Typeface {
        val base = when (font) {
            StampFont.SANS -> Typeface.SANS_SERIF
            StampFont.SANS_MEDIUM -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            StampFont.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            StampFont.SERIF -> Typeface.SERIF
            StampFont.MONO -> Typeface.MONOSPACE
        }
        return if (bold) Typeface.create(base, Typeface.BOLD) else base
    }

    private fun color(v: Long) = v.toInt()
    private fun withAlpha(c: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    /** Draw the stamp onto [canvas] covering an image of [imageW] x [imageH]. Returns the stamp bounds. */
    fun draw(canvas: Canvas, imageW: Int, imageH: Int, config: StampConfig, data: StampData, formats: StampFormats): RectF {
        val minSide = min(imageW, imageH).toFloat()
        val u = minSide / 1000f * config.fontScale.coerceIn(0.5f, 2.5f)
        val margin = minSide * 0.025f
        val pad = 16f * u
        val stampW = min(minSide * config.widthFraction.coerceIn(0.3f, 1.2f) * 1.1f, imageW - 2 * margin)

        val textColor = color(config.textColor)
        val labelColor = color(config.labelColor)
        val accent = color(config.accentColor)
        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = textColor; textSize = 25f * u; typeface = typeface(config.font) }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = labelColor; textSize = 21f * u; typeface = typeface(config.font) }
        val warnPaint = TextPaint(valuePaint).apply { this.color = if (Color.luminance(textColor) > 0.5f) Color.rgb(255, 196, 0) else Color.rgb(196, 64, 0) }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 27f * u; typeface = typeface(config.font, bold = true) }

        val lines = buildLines(config, data, formats)
        val logo = if (StampField.LOGO in config.fields && config.logoPlacement != LogoPlacement.NONE) data.logo else null
        val showMap = config.showMapThumbnail || config.style == StampStyle.MAP

        // Decorations that consume horizontal space.
        val stripeW = if (config.style == StampStyle.CONSTRUCTION) 22f * u else 0f
        val sideLogoSize = if (logo != null && config.logoPlacement != LogoPlacement.HEADER) 96f * u else 0f
        var mapSize = 0f
        val headerTitle = when {
            config.title.isNotBlank() -> config.title
            headerUsesOrganization(config) -> data.organization?.takeIf { it.isNotBlank() } ?: ""
            else -> ""
        }
        val hasHeader = headerTitle.isNotBlank() || (logo != null && config.logoPlacement == LogoPlacement.HEADER)
        val headerH = if (hasHeader) max(46f * u, titlePaint.textSize * 1.75f) else 0f

        // Provisional map size so we can compute text width; refined after measuring.
        if (showMap) mapSize = min(stampW * 0.34f, 230f * u)
        val textLeftInset = pad + stripeW + (if (showMap) mapSize + pad * 0.5f else 0f) +
            (if (sideLogoSize > 0 && config.logoPlacement == LogoPlacement.LEFT) sideLogoSize + pad * 0.6f else 0f)
        val textRightInset = pad + (if (sideLogoSize > 0 && config.logoPlacement == LogoPlacement.RIGHT) sideLogoSize + pad * 0.6f else 0f)
        val contentW = max(80f * u, stampW - textLeftInset - textRightInset)

        val anyLabels = lines.any { it.label != null }
        val labelColW = if (anyLabels) min(contentW * 0.36f, lines.mapNotNull { it.label }.maxOfOrNull { labelPaint.measureText(it) } ?: 0f) + 10f * u else 0f
        val valueW = max(40f * u, contentW - labelColW).toInt()

        val layouts = lines.map { line ->
            val p = if (line.warn) warnPaint else valuePaint
            StaticLayout.Builder.obtain(line.value, 0, line.value.length, p, valueW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setMaxLines(line.maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 1.0f)
                .build()
        }
        val gap = 5f * u
        val textH = layouts.sumOf { it.height.toDouble() }.toFloat() + gap * max(0, layouts.size - 1)
        var bodyH = max(textH, max(if (showMap) mapSize else 0f, sideLogoSize)) + 2 * pad
        if (lines.isEmpty() && !showMap && sideLogoSize == 0f) bodyH = 0f
        val totalH = headerH + bodyH

        val left = when (config.position) {
            StampPosition.TOP_LEFT, StampPosition.BOTTOM_LEFT -> margin
            StampPosition.TOP_CENTER, StampPosition.BOTTOM_CENTER -> (imageW - stampW) / 2f
            StampPosition.TOP_RIGHT, StampPosition.BOTTOM_RIGHT -> imageW - margin - stampW
        }
        val top = when (config.position) {
            StampPosition.TOP_LEFT, StampPosition.TOP_CENTER, StampPosition.TOP_RIGHT -> margin
            else -> imageH - margin - totalH
        }
        val rect = RectF(left, top, left + stampW, top + totalH)
        val radius = if (config.style == StampStyle.INDUSTRIAL || config.style == StampStyle.CONSTRUCTION) 4f * u else 12f * u

        // Background
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = withAlpha(color(config.backgroundColor), config.backgroundOpacity) }
        canvas.drawRoundRect(rect, radius, radius, bg)

        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })

        // Header
        if (hasHeader) {
            val hr = RectF(rect.left, rect.top, rect.right, rect.top + headerH)
            val headerFill: Int
            val titleColor: Int
            when (config.style) {
                StampStyle.RESEARCH, StampStyle.CORPORATE -> { headerFill = Color.TRANSPARENT; titleColor = accent }
                StampStyle.CONSTRUCTION -> { headerFill = Color.TRANSPARENT; titleColor = accent }
                StampStyle.INDUSTRIAL -> { headerFill = accent; titleColor = Color.rgb(20, 20, 20) }
                StampStyle.MINIMAL, StampStyle.MAP -> { headerFill = withAlpha(accent, 0.9f); titleColor = Color.WHITE }
                else -> { headerFill = accent; titleColor = if (Color.luminance(accent) > 0.55f) Color.rgb(15, 25, 40) else Color.WHITE }
            }
            if (headerFill != Color.TRANSPARENT) canvas.drawRect(hr, Paint().apply { this.color = headerFill })
            var tx = hr.left + pad + stripeW
            if (logo != null && config.logoPlacement == LogoPlacement.HEADER) {
                val lh = headerH - 10f * u
                val lw = lh * logo.width / max(1, logo.height)
                canvas.drawBitmap(logo, null, RectF(tx, hr.top + 5f * u, tx + lw, hr.top + 5f * u + lh), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                tx += lw + 10f * u
            }
            titlePaint.color = titleColor
            val title = TextUtils.ellipsize(headerTitle, titlePaint, hr.right - tx - pad, TextUtils.TruncateAt.END).toString()
            val fm = titlePaint.fontMetrics
            canvas.drawText(title, tx, hr.centerY() - (fm.ascent + fm.descent) / 2f, titlePaint)
            if (config.style == StampStyle.RESEARCH || config.style == StampStyle.CORPORATE || config.style == StampStyle.CONSTRUCTION) {
                canvas.drawRect(hr.left + pad + stripeW, hr.bottom - 3f * u, hr.right - pad, hr.bottom - 0.5f * u, Paint().apply { this.color = accent })
            }
        }

        // Constructions stripes
        if (stripeW > 0f) drawHazardStripes(canvas, RectF(rect.left, rect.top, rect.left + stripeW, rect.bottom), accent, u)
        if (config.style == StampStyle.ENGINEERING) canvas.drawRect(rect.left, rect.top + headerH, rect.left + 5f * u, rect.bottom, Paint().apply { this.color = accent })

        val bodyTop = rect.top + headerH + pad
        // Map
        if (showMap) {
            val mr = RectF(rect.left + pad + stripeW, bodyTop, rect.left + pad + stripeW + mapSize, bodyTop + mapSize)
            val map = data.map
            if (map != null) {
                canvas.drawBitmap(map, null, mr, Paint(Paint.FILTER_BITMAP_FLAG))
            } else drawMapPlaceholder(canvas, mr, u)
        }
        // Side logo
        if (sideLogoSize > 0f && logo != null) {
            val lx = if (config.logoPlacement == LogoPlacement.LEFT) rect.left + pad + stripeW + (if (showMap) mapSize + pad * 0.5f else 0f) else rect.right - pad - sideLogoSize
            val scale = min(sideLogoSize / logo.width, sideLogoSize / logo.height)
            val lw = logo.width * scale; val lh = logo.height * scale
            val lr = RectF(lx + (sideLogoSize - lw) / 2f, bodyTop + (sideLogoSize - lh) / 2f, lx + (sideLogoSize + lw) / 2f, bodyTop + (sideLogoSize + lh) / 2f)
            canvas.drawBitmap(logo, null, lr, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }

        // Lines
        var y = bodyTop
        val textLeft = rect.left + textLeftInset
        lines.forEachIndexed { i, line ->
            val layout = layouts[i]
            if (line.label != null) {
                val fm = labelPaint.fontMetrics
                val baseline = y + layout.getLineBaseline(0) - (valuePaint.fontMetrics.descent - fm.descent) * 0f
                val lbl = TextUtils.ellipsize(line.label, labelPaint, labelColW - 8f * u, TextUtils.TruncateAt.END).toString()
                canvas.drawText(lbl, textLeft, baseline, labelPaint)
            }
            canvas.save()
            canvas.translate(textLeft + labelColW, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + gap
        }

        if (config.style == StampStyle.RESEARCH) {
            canvas.restore()
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * u; this.color = accent })
        } else if (config.style == StampStyle.INDUSTRIAL) {
            canvas.restore()
            drawCornerMarks(canvas, rect, accent, u)
        } else canvas.restore()
        return rect
    }

    private fun drawHazardStripes(c: Canvas, r: RectF, yellow: Int, u: Float) {
        c.save()
        c.clipRect(r)
        c.drawRect(r, Paint().apply { color = yellow })
        val black = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 17, 17) }
        val step = 26f * u
        var y = r.top - r.width()
        while (y < r.bottom + r.width()) {
            val p = Path().apply {
                moveTo(r.left, y); lineTo(r.right, y - r.width()); lineTo(r.right, y - r.width() + step / 2); lineTo(r.left, y + step / 2); close()
            }
            c.drawPath(p, black)
            y += step
        }
        c.restore()
    }

    private fun drawCornerMarks(c: Canvas, r: RectF, color: Int, u: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = 4f * u; style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE }
        val l = 22f * u
        c.drawLines(floatArrayOf(
            r.left, r.top, r.left + l, r.top, r.left, r.top, r.left, r.top + l,
            r.right, r.top, r.right - l, r.top, r.right, r.top, r.right, r.top + l,
            r.left, r.bottom, r.left + l, r.bottom, r.left, r.bottom, r.left, r.bottom - l,
            r.right, r.bottom, r.right - l, r.bottom, r.right, r.bottom, r.right, r.bottom - l,
        ), p)
    }

    /** Clearly labelled placeholder: never pretends to be a map. */
    private fun drawMapPlaceholder(c: Canvas, r: RectF, u: Float) {
        c.drawRoundRect(r, 8f * u, 8f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 60, 66, 74) })
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 255, 255, 255); strokeWidth = 1.5f * u }
        for (i in 1..3) {
            val x = r.left + r.width() * i / 4f; val y = r.top + r.height() * i / 4f
            c.drawLine(x, r.top, x, r.bottom, grid); c.drawLine(r.left, y, r.right, y, grid)
        }
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = min(20f * u, r.width() / 7f); textAlign = Paint.Align.CENTER }
        c.drawText("Map", r.centerX(), r.centerY() - tp.textSize * 0.2f, tp)
        c.drawText("unavailable", r.centerX(), r.centerY() + tp.textSize * 1.0f, tp)
    }

    /** Convenience: draw onto a copy of [photo] and return the stamped bitmap. */
    fun stampBitmap(photo: Bitmap, config: StampConfig, data: StampData, formats: StampFormats): Bitmap {
        val out = if (photo.isMutable) photo else photo.copy(Bitmap.Config.ARGB_8888, true)
        draw(Canvas(out), out.width, out.height, config, data, formats)
        return out
    }
}
