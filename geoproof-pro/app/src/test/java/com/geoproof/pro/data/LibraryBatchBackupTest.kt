package com.geoproof.pro.data

import com.geoproof.pro.TestEnv
import com.geoproof.pro.TestImages
import com.geoproof.pro.backup.BackupManager
import com.geoproof.pro.batch.BatchProcessor
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.FrameTemplateEntity
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.data.db.StampTemplateEntity
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.frames.WatermarkConfig
import com.geoproof.pro.frames.WatermarkMode
import com.geoproof.pro.stamp.StampConfig
import com.geoproof.pro.stamp.StampStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryBatchBackupTest {
    private val env = TestEnv()
    @After fun tearDown() = env.close()

    private fun addPhoto(name: String, projectId: Long? = null, lat: Double? = null): MediaEntity = runBlocking {
        val f = env.library.newFile(env.library.mediaDir, "jpg")
        TestImages.writeJpeg(TestImages.photo(640, 480), f)
        env.library.register(MediaEntity(type = MediaType.PHOTO, displayName = name, fileName = env.library.rel(f), mimeType = "image/jpeg", sizeBytes = 0,
            createdAt = System.currentTimeMillis(), modifiedAt = System.currentTimeMillis(), projectId = projectId, latitude = lat, longitude = lat?.let { 73.8 }), exportToGallery = false)
    }

    @Test fun registerCreatesThumbnailAndUniqueNames() {
        val a = addPhoto("Site"); val b = addPhoto("Site")
        assertEquals("Site", a.displayName); assertEquals("Site (2)", b.displayName)
        assertTrue(env.library.file(a.thumbFileName!!).exists())
        assertEquals(640, a.width); assertEquals(480, a.height)
    }

    @Test fun renameDuplicateBinRestorePurge() = runBlocking {
        val a = addPhoto("One")
        val renamed = env.library.rename(a, "Renamed/With:Bad*Chars")
        assertEquals("RenamedWithBadChars", renamed.displayName)
        val dup = env.library.duplicate(renamed)
        assertTrue(dup.id != renamed.id && env.library.file(dup.fileName).exists())
        env.library.moveToBin(listOf(dup.id))
        assertEquals(1, env.db.media().observeActive().first().size)
        assertEquals(1, env.db.media().observeBin().first().size)
        env.library.restore(listOf(dup.id))
        assertEquals(2, env.db.media().observeActive().first().size)
        env.library.moveToBin(listOf(dup.id))
        env.db.media().update(env.db.media().get(dup.id)!!.copy(deletedAt = System.currentTimeMillis() - 40L * 86_400_000))
        assertEquals(1, env.library.purgeExpired(30))
        assertNull(env.db.media().get(dup.id))
        assertTrue(!env.library.file(dup.fileName).exists())
    }

    @Test fun deletingProjectKeepsItemsUnassigned() = runBlocking {
        val pid = env.db.projects().insert(ProjectEntity(name = "P", createdAt = 0, updatedAt = 0))
        val a = addPhoto("InProject", pid)
        assertEquals(pid, env.db.media().get(a.id)!!.projectId)
        env.db.projects().delete(env.db.projects().get(pid)!!)
        val after = env.db.media().get(a.id)
        assertNotNull(after); assertNull(after!!.projectId)
    }

    @Test fun shareCopyStripsLocationButKeepsLibraryFile() = runBlocking {
        val f = env.library.newFile(env.library.mediaDir, "jpg")
        TestImages.writeJpeg(TestImages.photo(300, 200), f)
        com.geoproof.pro.imaging.ExifTools.writeOutputExif(f, null, com.geoproof.pro.imaging.ExifTools.OutputExif(0L, TestImages.fix(), null, true))
        val m = env.library.register(MediaEntity(type = MediaType.GPS_PHOTO, displayName = "Geo", fileName = env.library.rel(f), mimeType = "image/jpeg", sizeBytes = 0, createdAt = 0, modifiedAt = 0), exportToGallery = false)
        val copy = env.library.preparedCopy(m, stripLocation = true, stripAll = false)
        assertTrue(!com.geoproof.pro.imaging.ExifTools.hasLocation(copy))
        assertTrue(com.geoproof.pro.imaging.ExifTools.hasLocation(f))
        assertEquals("Geo.jpg", copy.name)
    }

    @Test fun batchProcessesPreservesOriginalsAndZips() = runBlocking {
        val items = listOf(addPhoto("A"), addPhoto("B", lat = 18.5), addPhoto("C"))
        val hashes = items.map { TestImages.sha(env.library.file(it.fileName)) }
        val doc = FrameDocument(frameKey = "builtin:min_white", watermark = WatermarkConfig(WatermarkMode.TEXT, "GeoProof", opacity = 0.5f))
        val progress = mutableListOf<Int>()
        val out = BatchProcessor(env.db, env.library).run(items, doc, FrameResources(), env.settings.current(), keepExifLocation = true) { progress += it.done }
        assertEquals(3, out.size)
        assertTrue(out.all { it.type == MediaType.FRAMED_PHOTO && env.library.file(it.fileName).exists() })
        assertEquals(hashes, items.map { TestImages.sha(env.library.file(it.fileName)) })
        assertTrue(com.geoproof.pro.imaging.ExifTools.hasLocation(env.library.file(out[1].fileName)))
        assertTrue(!com.geoproof.pro.imaging.ExifTools.hasLocation(env.library.file(out[0].fileName)))
        assertEquals(3, progress.last())
        val bos = ByteArrayOutputStream()
        BatchProcessor(env.db, env.library).zip(out.map { "same.jpg" to env.library.file(it.fileName) }, bos)
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bos.toByteArray())).use { z -> while (true) { val e = z.nextEntry ?: break; names += e.name } }
        assertEquals(listOf("same.jpg", "same (2).jpg", "same (3).jpg"), names)
    }

    @Test fun batchCanBeCancelled() = runBlocking {
        val items = (1..12).map { addPhoto("P$it") }
        val processor = BatchProcessor(env.db, env.library)
        val job = async(Dispatchers.Default) {
            runCatching { processor.run(items, FrameDocument(frameKey = "builtin:corporate_navy"), FrameResources(), env.settings.current(), false) { } }
        }
        kotlinx.coroutines.delay(150)
        job.cancel()
        runCatching { job.await() }
        val framed = env.db.media().observeActive().first().count { it.type == MediaType.FRAMED_PHOTO }
        assertTrue("cancelled batch should stop early ($framed of 12)", framed < 12)
    }

    @Test fun backupRoundTrip() = runBlocking {
        val pid = env.db.projects().insert(ProjectEntity(name = "Bridge", code = "BR-1", createdAt = 1, updatedAt = 1))
        env.db.stampTemplates().insert(StampTemplateEntity(name = "Corp", configJson = AppJson.encodeToString(StampConfig.serializer(), StampConfig.preset(StampStyle.CORPORATE)), createdAt = 1, updatedAt = 1))
        env.db.frameTemplates().insert(FrameTemplateEntity(name = "Event", configJson = AppJson.encodeToString(FrameDocument.serializer(), FrameDocument(frameKey = "builtin:evt_ribbon")), createdAt = 1, updatedAt = 1))
        addPhoto("Photo", pid)
        env.settings.update { it.copy(profileOrganization = "Acme", referenceCounter = 42) }
        val bos = ByteArrayOutputStream()
        BackupManager(env.context, env.db, env.settings, env.library).write(bos, includeMedia = true)

        val target = TestEnv()
        try {
            val report = BackupManager(target.context, target.db, target.settings, target.library).read(ByteArrayInputStream(bos.toByteArray()), restoreSettings = true)
            assertEquals(1, report.projects); assertEquals(1, report.stampTemplates); assertEquals(1, report.frameTemplates); assertEquals(1, report.media)
            assertEquals("Acme", target.settings.current().profileOrganization)
            assertEquals(42, target.settings.current().referenceCounter)
            val m = target.db.media().observeActive().first().single()
            assertEquals("Bridge", target.db.projects().get(m.projectId!!)!!.name)
        } finally { target.close() }
    }

    @Test fun backupRejectsZipSlip() = runBlocking {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("manifest.json")); z.write("""{"format":1,"createdAt":0,"includesMedia":false}""".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("files/../../evil.txt")); z.write("x".toByteArray()); z.closeEntry()
        }
        BackupManager(env.context, env.db, env.settings, env.library).read(ByteArrayInputStream(bos.toByteArray()), false)
        assertTrue(!java.io.File(env.library.root.parentFile!!.parentFile, "evil.txt").exists())
        assertTrue(!java.io.File(env.library.root.parentFile, "evil.txt").exists())
    }
}
