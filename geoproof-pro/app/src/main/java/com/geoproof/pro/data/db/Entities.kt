package com.geoproof.pro.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class MediaType(val label: String) {
    PHOTO("Photo"),
    GPS_PHOTO("GPS photo"),
    FRAMED_PHOTO("Framed photo"),
    SCAN("Scanned document"),
    PDF("PDF"),
    TEXT("Text"),
}

/**
 * One file in the GeoProof library. Files live in app-private storage
 * (filesDir/library); [galleryUri] points at an optional copy exported to the
 * shared device gallery / Downloads through MediaStore.
 *
 * Location columns are only ever filled from a real Android location fix
 * (or read from a file's own EXIF); they are never estimated.
 */
@Serializable
@Entity(
    tableName = "media",
    indices = [Index("projectId"), Index("type"), Index("deletedAt"), Index("createdAt")],
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.SET_NULL,
    )],
)
data class MediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MediaType,
    val displayName: String,
    /** Path relative to the library root. */
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val pageCount: Int = 0,
    val createdAt: Long,
    val modifiedAt: Long,
    val projectId: Long? = null,
    val favorite: Boolean = false,
    /** Non-null while the item is in the recycle bin. */
    val deletedAt: Long? = null,
    /** Unmodified original (e.g. photo before stamping/framing), relative path. */
    val originalFileName: String? = null,
    val thumbFileName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyM: Float? = null,
    val altitudeM: Double? = null,
    val bearingDeg: Float? = null,
    /** Android location provider name ("gps", "network", "fused") or "exif" when read from a file. */
    val locationProvider: String? = null,
    val locationTime: Long? = null,
    val mockLocation: Boolean = false,
    val address: String? = null,
    val remarks: String? = null,
    val referenceNo: String? = null,
    val ocrText: String? = null,
    val galleryUri: String? = null,
    /** Where the item came from: Camera, Scanner, Import, Frame editor, Batch, PDF tools. */
    val source: String? = null,
    /** Hidden helper files (e.g. scan page sources) that should not show in the gallery. */
    val hidden: Boolean = false,
)

@Serializable
@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val code: String = "",
    val clientName: String = "",
    val organization: String = "",
    val location: String = "",
    val description: String = "",
    val logoPath: String? = null,
    val defaultStampTemplateId: Long? = null,
    /** "builtin:<key>", "custom:<id>" or "template:<id>". */
    val defaultFrameKey: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "stamp_templates")
data class StampTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** JSON of [com.geoproof.pro.stamp.StampConfig]. */
    val configJson: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "frame_assets")
data class FrameAssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    /** Relative path under the library root. */
    val filePath: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val hasTransparency: Boolean,
    val createdAt: Long,
)

@Serializable
@Entity(tableName = "frame_templates")
data class FrameTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** JSON of [com.geoproof.pro.frames.FrameDocument]. */
    val configJson: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Persisted scanner session so unsaved multipage scans survive restarts. */
@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** JSON of [com.geoproof.pro.scanner.ScanSessionState]. */
    val stateJson: String,
    val active: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

data class ProjectWithCount(
    val id: Long,
    val name: String,
    val code: String,
    val clientName: String,
    val organization: String,
    val location: String,
    val logoPath: String?,
    val createdAt: Long,
    val itemCount: Int,
)
