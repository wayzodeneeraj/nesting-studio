package com.geoproof.pro.data.storage

import androidx.exifinterface.media.ExifInterface
import com.geoproof.pro.core.FileNamer
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.data.settings.AppSettings
import com.geoproof.pro.data.settings.CameraMode
import com.geoproof.pro.data.settings.SettingsRepository
import com.geoproof.pro.frames.FieldResolver
import com.geoproof.pro.frames.FrameCompositor
import com.geoproof.pro.frames.FrameDocument
import com.geoproof.pro.frames.FrameResources
import com.geoproof.pro.frames.PhotoMeta
import com.geoproof.pro.imaging.BitmapIO
import com.geoproof.pro.imaging.ExifTools
import com.geoproof.pro.location.AddressInfo
import com.geoproof.pro.location.LocationFix
import com.geoproof.pro.stamp.StampData
import com.geoproof.pro.stamp.StampRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

/** Input for turning a raw camera JPEG into a library item. */
data class CaptureInput(
    val rawFile: File,
    val mode: CameraMode,
    val settings: AppSettings,
    val timestamp: Long,
    /** Only a real, accepted fix. Null means "capture without location". */
    val fix: LocationFix?,
    val bearingDeg: Float?,
    val address: AddressInfo?,
    val project: ProjectEntity?,
    val remarks: String,
    val stampLogo: android.graphics.Bitmap? = null,
    val mapThumb: android.graphics.Bitmap? = null,
    val frameDoc: FrameDocument? = null,
    val frameRes: FrameResources? = null,
)

/**
 * Post-processes captures:
 *  - Normal: original JPEG kept as is; any GPS tags removed.
 *  - GPS: optional visible stamp, optional EXIF GPS (independent switches).
 *  - Frame: photo composed into the selected frame.
 * The unmodified capture is preserved in originals/ when "Keep originals" is on.
 */
class CaptureProcessor(private val library: MediaLibrary, private val settingsRepo: SettingsRepository) {

    suspend fun process(input: CaptureInput): MediaEntity = withContext(Dispatchers.Default) {
        val s = input.settings
        library.ensureSpace(input.rawFile.length() * 3)
        val year = Calendar.getInstance().apply { timeInMillis = input.timestamp }.get(Calendar.YEAR)
        val ref = settingsRepo.nextReference(year)
        val seq = settingsRepo.nextSequence()
        val name = FileNamer.build(s.naming, input.timestamp, seq, input.project?.name, input.address?.city)
        val geotagWanted = input.mode == CameraMode.GPS && (s.visibleStamp || s.exifGps) || input.mode == CameraMode.FRAME && s.exifGps
        val fix = if (input.mode == CameraMode.NORMAL) null else input.fix
        val writeGps = s.exifGps && fix != null && input.mode != CameraMode.NORMAL
        val sourceExif = runCatching { ExifInterface(input.rawFile.absolutePath) }.getOrNull()

        val out = library.newFile(library.mediaDir, "jpg")
        var original: File? = null
        val type: MediaType
        when {
            input.mode == CameraMode.NORMAL || (input.mode == CameraMode.GPS && !s.visibleStamp) -> {
                // No pixel changes: keep camera JPEG quality, only adjust metadata.
                input.rawFile.copyTo(out, overwrite = true)
                val e = ExifInterface(out.absolutePath)
                ExifTools.LOCATION_TAGS.forEach { e.setAttribute(it, null) }
                e.setAttribute(ExifInterface.TAG_SOFTWARE, "GeoProof Pro")
                if (writeGps) {
                    e.setGpsInfo(with(ExifTools) { fix!!.toLocation() })
                    fix!!.accuracyM?.let { e.setAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR, "${(it * 1000).toLong()}/1000") }
                    e.setAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD, fix.provider.uppercase())
                    input.bearingDeg?.let { b -> e.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, "${(b * 1000).toLong()}/1000"); e.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T") }
                }
                e.saveAttributes()
                type = if (input.mode == CameraMode.GPS && writeGps) MediaType.GPS_PHOTO else MediaType.PHOTO
            }
            input.mode == CameraMode.GPS -> {
                val photo = BitmapIO.mutableCopy(BitmapIO.decodeFile(input.rawFile))
                val formats = StampRenderer.formatsFor(s.stampConfig, s.dateFormat, s.use24h, s.coordinateFormat)
                val data = StampData(
                    timestamp = input.timestamp, fix = fix, address = input.address, bearingDeg = input.bearingDeg,
                    projectName = input.project?.name, organization = input.project?.organization?.takeIf { it.isNotBlank() } ?: s.profileOrganization,
                    remarks = input.remarks, referenceNo = ref, logo = input.stampLogo, map = input.mapThumb,
                )
                val stamped = StampRenderer.stampBitmap(photo, s.stampConfig, data, formats)
                BitmapIO.saveJpeg(stamped, out, s.jpegQuality)
                stamped.recycle()
                ExifTools.writeOutputExif(out, sourceExif, ExifTools.OutputExif(input.timestamp, fix, input.bearingDeg, writeGps, input.remarks.ifBlank { null }))
                original = input.rawFile
                type = MediaType.GPS_PHOTO
            }
            else -> {
                val doc = input.frameDoc ?: FrameDocument()
                val res = input.frameRes ?: FrameResources()
                val photo = BitmapIO.decodeFile(input.rawFile)
                val meta = PhotoMeta(input.timestamp, fix?.latitude, fix?.longitude, input.address?.fullAddress, ref, input.remarks.ifBlank { null })
                val values = FieldResolver.resolve(doc, s, input.project, meta)
                val framed = FrameCompositor.renderToBitmap(doc, photo, values, res)
                photo.recycle()
                BitmapIO.saveJpeg(framed, out, s.jpegQuality)
                framed.recycle()
                ExifTools.writeOutputExif(out, sourceExif, ExifTools.OutputExif(input.timestamp, fix, input.bearingDeg, writeGps, input.remarks.ifBlank { null }))
                original = input.rawFile
                type = MediaType.FRAMED_PHOTO
            }
        }
        var originalRel: String? = null
        if (original != null && s.keepOriginals) {
            val keep = library.newFile(library.originalsDir, "jpg")
            original.copyTo(keep, overwrite = true)
            // The preserved original never carries GPS unless EXIF geotagging is enabled.
            if (!writeGps) ExifTools.stripLocation(keep)
            originalRel = library.rel(keep)
        }
        input.rawFile.delete()
        val storeLocation = fix != null && geotagWanted
        val now = System.currentTimeMillis()
        library.register(MediaEntity(
            type = type, displayName = name, fileName = library.rel(out), mimeType = "image/jpeg", sizeBytes = out.length(),
            createdAt = input.timestamp, modifiedAt = now, projectId = input.project?.id, originalFileName = originalRel,
            latitude = if (storeLocation) fix!!.latitude else null, longitude = if (storeLocation) fix!!.longitude else null,
            accuracyM = if (storeLocation) fix!!.accuracyM else null, altitudeM = if (storeLocation) fix!!.altitudeM else null,
            bearingDeg = if (storeLocation) input.bearingDeg else null, locationProvider = if (storeLocation) fix!!.provider else null,
            locationTime = if (storeLocation) fix!!.timeMillis else null, mockLocation = storeLocation && fix!!.isMock,
            address = if (storeLocation) input.address?.fullAddress else null, remarks = input.remarks.ifBlank { null },
            referenceNo = ref, source = "Camera",
        ))
    }
}
