package com.geoproof.pro.ui

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.GeoProofApp
import com.geoproof.pro.TestImages
import com.geoproof.pro.container
import com.geoproof.pro.scanner.ScanFilter
import com.geoproof.pro.scanner.ScanMode
import com.geoproof.pro.ui.scanner.ScannerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Multipage scanning session management and recovery after the app is restarted. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = GeoProofApp::class)
class ScannerSessionTest {
    private val app = ApplicationProvider.getApplicationContext<GeoProofApp>()

    private fun settle(ms: Long = 900) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(50) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun raw(i: Int) = TestImages.writeJpeg(TestImages.photo(1200, 1600, android.graphics.Color.rgb(20 * i, 90, 120)), File(app.cacheDir, "raw_$i.jpg"))

    @Test fun multipageEditingAndRecovery() = runBlocking {
        val c = app.container
        val vm = ScannerViewModel(c)
        settle(300)
        vm.setMode(ScanMode.MULTIPAGE)
        val ids = (1..3).map { vm.addCapture(raw(it)) }
        assertEquals(3, vm.state.value.pages.size)
        vm.state.value.pages.forEach { p -> assertTrue("preview rendered", p.processedPath != null && File(p.processedPath!!).exists()) }
        // Rearrange, rotate, filter, undo/redo, delete.
        vm.movePage(ids[2], -2)
        assertEquals(listOf(ids[2], ids[0], ids[1]), vm.state.value.pages.map { it.id })
        vm.rotate(ids[0], 90)
        assertEquals(90, vm.page(ids[0])!!.rotation)
        vm.setFilter(ids[0], ScanFilter.BLACK_WHITE)
        vm.undo(ids[0])
        assertEquals(ScanFilter.DOCUMENT_CLEAN, vm.page(ids[0])!!.filter)
        vm.redo(ids[0])
        assertEquals(ScanFilter.BLACK_WHITE, vm.page(ids[0])!!.filter)
        vm.deletePage(ids[1])
        assertEquals(2, vm.state.value.pages.size)
        // Replace (rescan) keeps the page id and position.
        vm.addCapture(raw(9), replaceId = ids[2])
        assertEquals(ids[2], vm.state.value.pages.first().id)
        vm.setTitle("Site report")
        settle()

        // Simulate an app restart: a fresh ViewModel finds the autosaved session.
        val restarted = ScannerViewModel(c)
        settle()
        val pending = restarted.pendingResume.value
        assertNotNull("autosaved session should be offered for recovery", pending)
        restarted.resume()
        val st = restarted.state.value
        assertEquals("Site report", st.title)
        assertEquals(ScanMode.MULTIPAGE, st.mode)
        assertEquals(listOf(ids[2], ids[0]), st.pages.map { it.id })
        assertEquals(90, st.pages[1].rotation)
        assertEquals(ScanFilter.BLACK_WHITE, st.pages[1].filter)

        // Finishing removes the session.
        restarted.finishSession()
        settle()
        assertEquals(null, c.db.scanSessions().latestActive())
    }
}
