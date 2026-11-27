package com.geoproof.pro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.data.db.AppDatabase
import com.geoproof.pro.data.settings.SettingsRepository
import com.geoproof.pro.data.storage.MediaLibrary
import com.geoproof.pro.location.LocationFix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Test harness building real components against Robolectric's application context. */
class TestEnv {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = AppDatabase.inMemory(context)
    val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) {
        File(context.filesDir, "test_settings_${UUID.randomUUID()}.preferences_pb")
    })
    val library = MediaLibrary(context, db, settings)

    fun close() = db.close()
}

object TestImages {
    /** A colourful test photo with structure (so JPEG output is non-trivial). */
    fun photo(w: Int, h: Int, color: Int = Color.rgb(60, 140, 90)): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(color)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 12) {
            p.color = Color.rgb((i * 37) % 255, (i * 91) % 255, (i * 53) % 255)
            c.drawCircle(w * (i + 1) / 13f, h * ((i % 4) + 1) / 5f, minOf(w, h) / 14f, p)
        }
        return b
    }

    fun writeJpeg(b: Bitmap, f: File, quality: Int = 92): File {
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return f
    }

    /** A JPEG that looks like a camera capture: rotated via EXIF orientation, with make/model. */
    fun cameraJpeg(f: File, w: Int = 1600, h: Int = 1200, orientation: Int = ExifInterface.ORIENTATION_ROTATE_90): File {
        writeJpeg(photo(w, h), f)
        ExifInterface(f.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            setAttribute(ExifInterface.TAG_MAKE, "TestMake")
            setAttribute(ExifInterface.TAG_MODEL, "TestModel")
            setAttribute(ExifInterface.TAG_F_NUMBER, "18/10")
            saveAttributes()
        }
        return f
    }

    fun sha(f: File): String = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    /** Fix with obviously test-only values; used only inside tests. */
    fun fix(lat: Double = 18.520430, lon: Double = 73.856743, acc: Float = 4.5f, mock: Boolean = false) =
        LocationFix(lat, lon, acc, 560.0, "gps", 1_764_200_000_000L, 0L, isMock = mock)
}
