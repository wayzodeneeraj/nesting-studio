package com.geoproof.pro

import android.app.Application
import android.content.Context
import com.geoproof.pro.backup.BackupManager
import com.geoproof.pro.batch.BatchProcessor
import com.geoproof.pro.data.db.AppDatabase
import com.geoproof.pro.data.settings.SettingsRepository
import com.geoproof.pro.data.storage.CaptureProcessor
import com.geoproof.pro.data.storage.MediaLibrary
import com.geoproof.pro.frames.CustomFrameStore
import com.geoproof.pro.location.AddressResolver
import com.geoproof.pro.location.CompassTracker
import com.geoproof.pro.location.LocationTracker
import com.geoproof.pro.location.MapTiles
import com.geoproof.pro.ocr.OcrEngine
import com.geoproof.pro.pdf.PdfBuilder
import com.geoproof.pro.pdf.PdfTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container (no reflection-based DI, keeps startup fast). */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    val appContext: Context get() = app
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase = AppDatabase.build(app)
    val settings = SettingsRepository(app)
    val library = MediaLibrary(app, db, settings)
    val location by lazy { LocationTracker(app) }
    val address by lazy { AddressResolver(app) }
    val compass by lazy { CompassTracker(app) }
    val mapTiles by lazy { MapTiles(app) }
    val ocr by lazy { OcrEngine() }
    val pdfBuilder by lazy { PdfBuilder(app) }
    val pdfTools by lazy { PdfTools(app) }
    val customFrames by lazy { CustomFrameStore(app, db, library) }
    val captureProcessor by lazy { CaptureProcessor(library, settings) }
    val batch by lazy { BatchProcessor(db, library) }
    val backup by lazy { BackupManager(app, db, settings, library) }
}

class GeoProofApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Housekeeping: purge expired recycle-bin items and stale temp files.
        container.scope.launch {
            runCatching { container.library.purgeExpired(container.settings.current().recycleRetentionDays) }
            runCatching {
                val cutoff = System.currentTimeMillis() - 24L * 3600 * 1000
                listOf(container.library.workDir, java.io.File(cacheDir, "share"), java.io.File(cacheDir, "capture")).forEach { dir ->
                    dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
                }
            }
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as GeoProofApp).container
