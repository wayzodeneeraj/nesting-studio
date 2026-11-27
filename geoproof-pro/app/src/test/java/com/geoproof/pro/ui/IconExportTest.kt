package com.geoproof.pro.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the adaptive launcher icon to PNG (Play Store 512 px icon and docs preview). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconExportTest {
    @Test fun exportLauncherIcon() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        for ((size, round) in listOf(512 to false, 192 to true)) {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(ctx, R.color.ic_launcher_background) }
            if (round) c.drawOval(RectF(0f, 0f, size.toFloat(), size.toFloat()), bg) else c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bg)
            val fg = ContextCompat.getDrawable(ctx, R.drawable.ic_launcher_foreground)!!
            // Adaptive icons are 108 dp with a 72 dp visible area: scale so the visible part fills the PNG.
            val full = (size * 108f / 72f).toInt(); val off = (size - full) / 2
            fg.setBounds(off, off, off + full, off + full)
            fg.draw(c)
            val dir = File("build/icon").apply { mkdirs() }
            File(dir, if (round) "ic_launcher_round_192.png" else "ic_launcher_512.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue(bmp.getPixel(size / 2, size / 2) != 0)
        }
    }
}
