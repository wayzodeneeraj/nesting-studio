package com.geoproof.pro.backup

import android.content.Context
import android.net.Uri
import com.geoproof.pro.core.AppJson
import com.geoproof.pro.data.db.AppDatabase
import com.geoproof.pro.data.db.FrameAssetEntity
import com.geoproof.pro.data.db.FrameTemplateEntity
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.data.db.StampTemplateEntity
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.settings.SettingsRepository
import com.geoproof.pro.data.storage.MediaLibrary
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.stamp.StampConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupManifest(val format: Int = 1, val app: String = "GeoProof Pro", val createdAt: Long, val includesMedia: Boolean)

data class RestoreReport(val projects: Int, val stampTemplates: Int, val frameTemplates: Int, val frames: Int, val media: Int, val settingsRestored: Boolean)

/**
 * Local backup to a user-chosen ZIP (Storage Access Framework). Contains
 * projects, stamp & frame templates, custom frames, logos, settings and,
 * optionally, all library media. Nothing is uploaded anywhere.
 */
class BackupManager(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository, private val library: MediaLibrary) {
    private val libPrefix = "lib:"

    private fun toPortable(path: String?): String? {
        path ?: return null
        val root = library.root.absolutePath
        return if (path.startsWith(root)) libPrefix + path.removePrefix(root).trimStart('/') else path
    }

    private fun fromPortable(path: String?): String? {
        path ?: return null
        return if (path.startsWith(libPrefix)) File(library.root, path.removePrefix(libPrefix)).absolutePath else path
    }

    private fun portableStamp(c: StampConfig, f: (String?) -> String?) = c.copy(logoPath = f(c.logoPath))
    private fun portableFrame(d: FrameDocument, f: (String?) -> String?) = d.copy(logo = d.logo.copy(path = f(d.logo.path)))

    suspend fun createBackup(dest: Uri, includeMedia: Boolean, onProgress: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(dest, "w")?.use { write(it, includeMedia, onProgress) } ?: error("Cannot write backup file")
        settings.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
    }

    suspend fun write(out: OutputStream, includeMedia: Boolean, onProgress: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        val s = settings.current()
        val portableSettings = s.copy(profileLogoPath = toPortable(s.profileLogoPath), stampConfig = portableStamp(s.stampConfig, ::toPortable))
        val projects = db.projects().all().map { it.copy(logoPath = toPortable(it.logoPath)) }
        val stamps = db.stampTemplates().all().map { t ->
            val c = runCatching { AppJson.decodeFromString(StampConfig.serializer(), t.configJson) }.getOrNull()
            if (c != null) t.copy(configJson = AppJson.encodeToString(StampConfig.serializer(), portableStamp(c, ::toPortable))) else t
        }
        val frameTemplates = db.frameTemplates().all().map { t ->
            val d = runCatching { AppJson.decodeFromString(FrameDocument.serializer(), t.configJson) }.getOrNull()
            if (d != null) t.copy(configJson = AppJson.encodeToString(FrameDocument.serializer(), portableFrame(d, ::toPortable))) else t
        }
        val frames = db.frameAssets().all()
        val media = if (includeMedia) db.media().everything() else emptyList()
        ZipOutputStream(out.buffered()).use { zos ->
            fun text(name: String, body: String) { zos.putNextEntry(ZipEntry(name)); zos.write(body.toByteArray()); zos.closeEntry() }
            fun file(f: File) {
                if (!f.exists() || !f.isFile) return
                zos.putNextEntry(ZipEntry("files/" + f.relativeTo(library.root).path)); f.inputStream().use { it.copyTo(zos) }; zos.closeEntry()
            }
            text("manifest.json", AppJson.encodeToString(BackupManifest.serializer(), BackupManifest(createdAt = System.currentTimeMillis(), includesMedia = includeMedia)))
            text("settings.json", AppJson.encodeToString(AppSettings.serializer(), portableSettings))
            text("projects.json", AppJson.encodeToString(ListSerializer(ProjectEntity.serializer()), projects))
            text("stamp_templates.json", AppJson.encodeToString(ListSerializer(StampTemplateEntity.serializer()), stamps))
            text("frame_templates.json", AppJson.encodeToString(ListSerializer(FrameTemplateEntity.serializer()), frameTemplates))
            text("frame_assets.json", AppJson.encodeToString(ListSerializer(FrameAssetEntity.serializer()), frames))
            onProgress("Frames and logos")
            frames.forEach { file(library.file(it.filePath)) }
            library.logosDir.listFiles()?.forEach { file(it) }
            if (includeMedia) {
                text("media.json", AppJson.encodeToString(ListSerializer(MediaEntity.serializer()), media))
                media.forEachIndexed { i, m ->
                    onProgress("Media ${i + 1}/${media.size}")
                    listOfNotNull(m.fileName, m.originalFileName, m.thumbFileName).forEach { file(library.file(it)) }
                }
            }
        }
    }

    suspend fun restore(src: Uri, restoreSettings: Boolean): RestoreReport = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(src)?.use { read(it, restoreSettings) } ?: error("Cannot read backup file")
    }

    suspend fun read(input: InputStream, restoreSettings: Boolean): RestoreReport = withContext(Dispatchers.IO) {
        val texts = mutableMapOf<String, String>()
        ZipInputStream(input.buffered()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                val name = e.name
                if (name.contains("..")) continue // zip-slip protection
                if (name.startsWith("files/") && !e.isDirectory) {
                    val target = File(library.root, name.removePrefix("files/"))
                    require(target.canonicalPath.startsWith(library.root.canonicalPath)) { "Invalid backup entry" }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zis.copyTo(it) }
                } else if (name.endsWith(".json")) texts[name] = zis.readBytes().decodeToString()
            }
        }
        val manifest = texts["manifest.json"]?.let { AppJson.decodeFromString(BackupManifest.serializer(), it) } ?: error("Not a GeoProof Pro backup")
        require(manifest.format <= 1) { "This backup was made by a newer version of GeoProof Pro" }

        val projectMap = mutableMapOf<Long, Long>()
        val projects = texts["projects.json"]?.let { AppJson.decodeFromString(ListSerializer(ProjectEntity.serializer()), it) } ?: emptyList()
        projects.forEach { p -> projectMap[p.id] = db.projects().insert(p.copy(id = 0, logoPath = fromPortable(p.logoPath))) }

        val frameMap = mutableMapOf<Long, Long>()
        val frames = texts["frame_assets.json"]?.let { AppJson.decodeFromString(ListSerializer(FrameAssetEntity.serializer()), it) } ?: emptyList()
        frames.forEach { f -> if (library.file(f.filePath).exists()) frameMap[f.id] = db.frameAssets().insert(f.copy(id = 0)) }

        val stamps = texts["stamp_templates.json"]?.let { AppJson.decodeFromString(ListSerializer(StampTemplateEntity.serializer()), it) } ?: emptyList()
        stamps.forEach { t ->
            val c = runCatching { AppJson.decodeFromString(StampConfig.serializer(), t.configJson) }.getOrNull()
            val json = c?.let { AppJson.encodeToString(StampConfig.serializer(), portableStamp(it, ::fromPortable)) } ?: t.configJson
            db.stampTemplates().insert(t.copy(id = 0, configJson = json))
        }
        fun remapKey(k: String?): String? = k?.let { if (it.startsWith("custom:")) it.removePrefix("custom:").toLongOrNull()?.let { id -> frameMap[id]?.let { n -> "custom:$n" } } ?: "none" else it }
        val fts = texts["frame_templates.json"]?.let { AppJson.decodeFromString(ListSerializer(FrameTemplateEntity.serializer()), it) } ?: emptyList()
        fts.forEach { t ->
            val d = runCatching { AppJson.decodeFromString(FrameDocument.serializer(), t.configJson) }.getOrNull()
            val json = d?.let { AppJson.encodeToString(FrameDocument.serializer(), portableFrame(it, ::fromPortable).copy(frameKey = remapKey(it.frameKey) ?: "none")) } ?: t.configJson
            db.frameTemplates().insert(t.copy(id = 0, configJson = json))
        }
        var mediaCount = 0
        texts["media.json"]?.let { AppJson.decodeFromString(ListSerializer(MediaEntity.serializer()), it) }?.forEach { m ->
            if (library.file(m.fileName).exists()) {
                db.media().insert(m.copy(id = 0, projectId = m.projectId?.let { projectMap[it] }, galleryUri = null)); mediaCount++
            }
        }
        var settingsRestored = false
        if (restoreSettings) texts["settings.json"]?.let { json ->
            val restored = settings.importJson(json)
            val current = settings.current()
            settings.replace(restored.copy(
                profileLogoPath = fromPortable(restored.profileLogoPath),
                stampConfig = portableStamp(restored.stampConfig, ::fromPortable),
                activeProjectId = restored.activeProjectId?.let { projectMap[it] },
                activeFrameKey = remapKey(restored.activeFrameKey) ?: "builtin:corporate_navy",
                sequenceCounter = maxOf(current.sequenceCounter, restored.sequenceCounter),
                referenceCounter = maxOf(current.referenceCounter, restored.referenceCounter),
                onboardingDone = true,
            ))
            settingsRestored = true
        }
        RestoreReport(projects.size, stamps.size, fts.size, frameMap.size, mediaCount, settingsRestored)
    }
}
