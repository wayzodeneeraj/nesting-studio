package com.geoproof.pro.location

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Optional online map thumbnails (disabled by default; the user must opt in
 * because requesting tiles reveals the approximate location to the tile server).
 * Default tiles come from OpenStreetMap under ODbL, with the required
 * attribution drawn on every thumbnail; tiles are cached on disk for 7 days in
 * line with the OSM tile usage policy.
 */
class MapTiles(context: Context) {
    private val cacheDir = File(context.cacheDir, "tiles").apply { mkdirs() }
    private val maxAgeMs = 7L * 24 * 3600 * 1000

    data class TileCoord(val x: Int, val y: Int, val px: Double, val py: Double)

    companion object {
        fun project(lat: Double, lon: Double, zoom: Int): TileCoord {
            val n = 1 shl zoom
            val xf = (lon + 180.0) / 360.0 * n
            val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
            val yf = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
            return TileCoord(floor(xf).toInt(), floor(yf).toInt(), (xf - floor(xf)) * 256, (yf - floor(yf)) * 256)
        }
    }

    private suspend fun tile(template: String, z: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val n = 1 shl z
        val wx = ((x % n) + n) % n
        if (y < 0 || y >= n) return@withContext null
        val f = File(cacheDir, "$z/$wx/$y.png")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < maxAgeMs) {
            BitmapFactory.decodeFile(f.absolutePath)?.let { return@withContext it }
        }
        runCatching {
            val url = URL(template.replace("{z}", "$z").replace("{x}", "$wx").replace("{y}", "$y"))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 7000
                setRequestProperty("User-Agent", "GeoProofPro/1.0 (Android; photo documentation app)")
            }
            conn.inputStream.use { input ->
                f.parentFile?.mkdirs()
                f.outputStream().use { input.copyTo(it) }
            }
            BitmapFactory.decodeFile(f.absolutePath)
        }.getOrNull()
    }

    /** Square map thumbnail centred on the location, or null when offline / failed. */
    suspend fun thumbnail(lat: Double, lon: Double, template: String, sizePx: Int = 256, zoom: Int = 16): Bitmap? {
        val c = project(lat, lon, zoom)
        // 2x2 tiles chosen so the point lies inside the central 256 px window.
        val x0 = if (c.px < 128) c.x - 1 else c.x
        val y0 = if (c.py < 128) c.y - 1 else c.y
        val mosaic = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mosaic)
        canvas.drawColor(Color.rgb(230, 230, 230))
        var any = false
        for (dy in 0..1) for (dx in 0..1) {
            tile(template, zoom, x0 + dx, y0 + dy)?.let { canvas.drawBitmap(it, dx * 256f, dy * 256f, null); any = true }
        }
        if (!any) return null
        val cx = ((c.x - x0) * 256 + c.px).toFloat()
        val cy = ((c.y - y0) * 256 + c.py).toFloat()
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val src = Rect((cx - 128).toInt(), (cy - 128).toInt(), (cx + 128).toInt(), (cy + 128).toInt())
        oc.drawBitmap(mosaic, src, Rect(0, 0, sizePx, sizePx), Paint(Paint.FILTER_BITMAP_FLAG))
        drawPin(oc, sizePx / 2f, sizePx / 2f, sizePx / 9f)
        val attr = "© OpenStreetMap contributors"
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 40, 40); textSize = sizePx / 17f }
        val tw = tp.measureText(attr)
        oc.drawRect(RectF(sizePx - tw - sizePx / 40f * 2, sizePx - tp.textSize * 1.35f, sizePx.toFloat(), sizePx.toFloat()), Paint().apply { color = Color.argb(200, 255, 255, 255) })
        oc.drawText(attr, sizePx - tw - sizePx / 40f, sizePx - tp.textSize * 0.35f, tp)
        mosaic.recycle()
        return out
    }

    private fun drawPin(c: Canvas, x: Float, y: Float, r: Float) {
        val p = Path().apply {
            moveTo(x, y)
            cubicTo(x - r * 0.4f, y - r * 0.9f, x - r, y - r * 1.2f, x - r, y - r * 1.9f)
            arcTo(RectF(x - r, y - r * 2.9f, x + r, y - r * 0.9f), 180f, 180f)
            cubicTo(x + r, y - r * 1.2f, x + r * 0.4f, y - r * 0.9f, x, y)
            close()
        }
        c.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 50, 47) })
        c.drawCircle(x, y - r * 1.9f, r * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }
}
