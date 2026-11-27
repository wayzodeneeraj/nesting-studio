package com.geoproof.pro.ui.frames

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.frames.DynamicField
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources

/** Procedurally drawn sample scene used only for frame thumbnails (never saved as a user photo). */
object SamplePhoto {
    private var cached: Bitmap? = null

    fun get(): Bitmap = cached ?: draw(480, 360).also { cached = it }

    fun draw(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val sky = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h * 0.6f, 0xFF8EC5E8.toInt(), 0xFFDCEFF8.toInt(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sky)
        val far = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7FA38A.toInt() }
        c.drawPath(Path().apply { moveTo(0f, h * 0.62f); quadTo(w * 0.3f, h * 0.42f, w * 0.55f, h * 0.58f); quadTo(w * 0.8f, h * 0.46f, w.toFloat(), h * 0.56f); lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close() }, far)
        val near = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4E7D5B.toInt() }
        c.drawPath(Path().apply { moveTo(0f, h * 0.78f); quadTo(w * 0.45f, h * 0.62f, w.toFloat(), h * 0.8f); lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close() }, near)
        c.drawCircle(w * 0.78f, h * 0.22f, h * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF3C4.toInt() })
        // Simple building to suggest a site
        val bld = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5B6770.toInt() }
        c.drawRect(w * 0.18f, h * 0.48f, w * 0.34f, h * 0.8f, bld)
        c.drawRect(w * 0.36f, h * 0.56f, w * 0.46f, h * 0.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF77838C.toInt() })
        return b
    }

    /** Clearly sample values for thumbnails only. */
    fun sampleValues(): Map<DynamicField, String> = mapOf(
        DynamicField.ORGANIZATION to "Your Organization",
        DynamicField.EVENT to "Annual Event",
        DynamicField.PROJECT to "Project Name",
        DynamicField.DEPARTMENT to "Department",
        DynamicField.USER_NAME to "Your Name",
        DynamicField.DATE to Formatters.date(System.currentTimeMillis(), DateFormatChoice.D_MMM_YYYY),
        DynamicField.TIME to "10:30",
        DynamicField.LOCATION to "Site location",
        DynamicField.REMARKS to "Remarks",
        DynamicField.REFERENCE to "GP-0001",
        DynamicField.LOGO to "logo",
    )
}

/** Renders a frame document thumbnail with the real compositor, so thumbnails match output. */
@Composable
fun FramePreview(doc: FrameDocument, res: FrameResources, modifier: Modifier = Modifier, values: Map<DynamicField, String> = SamplePhoto.sampleValues(), aspect: Float? = null) {
    val photo = SamplePhoto.get()
    val (cw, ch) = FrameCompositor.canvasSize(doc, photo.width, photo.height, res, maxSide = 1080)
    val ratio = aspect ?: (cw.toFloat() / ch)
    Canvas(modifier.aspectRatio(ratio)) {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val s = size.width / cw
            nc.save()
            nc.scale(s, size.height / ch)
            FrameCompositor.render(nc, cw, ch, doc, photo, values, res)
            nc.restore()
        }
    }
}
