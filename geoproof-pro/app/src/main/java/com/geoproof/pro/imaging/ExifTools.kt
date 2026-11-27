package com.geoproof.pro.imaging

import android.location.Location
import androidx.exifinterface.media.ExifInterface
import com.geoproof.pro.location.LocationFix
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * EXIF handling with privacy guarantees:
 *  - Output images are re-encoded (no metadata) and only [CAMERA_TAGS] are copied back.
 *  - GPS tags are written only when the user enabled EXIF geotagging AND a real fix exists.
 *  - [stripLocation] / [stripSensitive] remove metadata before sharing.
 */
object ExifTools {
    val CAMERA_TAGS = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_PROGRAM, ExifInterface.TAG_METERING_MODE, ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE, ExifInterface.TAG_BRIGHTNESS_VALUE, ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SCENE_CAPTURE_TYPE,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
    )

    val LOCATION_TAGS = listOf(
        ExifInterface.TAG_GPS_VERSION_ID, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS, ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_TRACK_REF, ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF, ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_BEARING_REF, ExifInterface.TAG_GPS_DEST_BEARING, ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
        ExifInterface.TAG_GPS_DEST_DISTANCE, ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION,
        ExifInterface.TAG_GPS_DIFFERENTIAL, ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
    )

    val OTHER_SENSITIVE_TAGS = listOf(
        ExifInterface.TAG_XMP, ExifInterface.TAG_MAKER_NOTE, ExifInterface.TAG_BODY_SERIAL_NUMBER,
        ExifInterface.TAG_LENS_SERIAL_NUMBER, ExifInterface.TAG_CAMERA_OWNER_NAME, ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_IMAGE_UNIQUE_ID,
    )

    data class OutputExif(
        val timeMillis: Long,
        val fix: LocationFix?,
        val bearingDeg: Float?,
        val writeGps: Boolean,
        val description: String? = null,
        val software: String = "GeoProof Pro",
    )

    private fun exifDate(millis: Long): String =
        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(millis))

    private fun exifOffset(millis: Long): String {
        val offsetMin = TimeZone.getDefault().getOffset(millis) / 60000
        val sign = if (offsetMin >= 0) '+' else '-'
        val a = kotlin.math.abs(offsetMin)
        return String.format(Locale.US, "%c%02d:%02d", sign, a / 60, a % 60)
    }

    /**
     * Writes metadata to a freshly encoded JPEG. Camera tags are copied from [source]
     * (the camera's original file) when available. Orientation is always NORMAL
     * because outputs are stored upright.
     */
    fun writeOutputExif(dest: File, source: ExifInterface?, info: OutputExif) {
        val exif = ExifInterface(dest.absolutePath)
        source?.let { src -> CAMERA_TAGS.forEach { tag -> src.getAttribute(tag)?.let { exif.setAttribute(tag, it) } } }
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        exif.setAttribute(ExifInterface.TAG_SOFTWARE, info.software)
        exif.setAttribute(ExifInterface.TAG_DATETIME, exifDate(info.timeMillis))
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME, exifOffset(info.timeMillis))
        if (exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDate(info.timeMillis))
            exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, exifOffset(info.timeMillis))
        }
        info.description?.takeIf { it.isNotBlank() }?.let { exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, it.take(500)) }
        val fix = info.fix
        if (info.writeGps && fix != null) {
            exif.setGpsInfo(fix.toLocation())
            fix.accuracyM?.let { exif.setAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR, rational(it.toDouble())) }
            exif.setAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD, fix.provider.uppercase(Locale.US))
            info.bearingDeg?.let {
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, rational(((it % 360f) + 360f) % 360f.toDouble()))
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T")
            }
        } else {
            LOCATION_TAGS.forEach { exif.setAttribute(it, null) }
        }
        exif.saveAttributes()
    }

    private fun rational(v: Double): String = "${(v * 1000).toLong()}/1000"

    fun LocationFix.toLocation(): Location = Location(provider).apply {
        latitude = this@toLocation.latitude
        longitude = this@toLocation.longitude
        time = timeMillis
        altitudeM?.let { altitude = it }
        accuracyM?.let { accuracy = it }
        speedMps?.let { speed = it }
    }

    fun hasLocation(file: File): Boolean = runCatching {
        val e = ExifInterface(file.absolutePath)
        e.latLong != null || LOCATION_TAGS.any { e.getAttribute(it) != null }
    }.getOrDefault(false)

    /** Capture time from EXIF (DateTimeOriginal, else DateTime), honouring OffsetTime when present. */
    fun readDateTime(e: ExifInterface): Long? {
        val raw = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME) ?: return null
        val offset = e.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_OFFSET_TIME)
        return runCatching {
            val fmt = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
            if (offset != null && Regex("[+-]\\d{2}:\\d{2}").matches(offset)) fmt.timeZone = TimeZone.getTimeZone("GMT$offset")
            fmt.parse(raw.trim())?.time
        }.getOrNull()
    }

    fun readLatLong(file: File): DoubleArray? = runCatching { ExifInterface(file.absolutePath).latLong }.getOrNull()

    /** Remove every GPS tag (and XMP, which can duplicate location). Returns true when the file is clean. */
    fun stripLocation(file: File): Boolean = runCatching {
        val e = ExifInterface(file.absolutePath)
        LOCATION_TAGS.forEach { e.setAttribute(it, null) }
        e.setAttribute(ExifInterface.TAG_XMP, null)
        e.saveAttributes()
        !hasLocation(file)
    }.getOrDefault(false)

    /** Remove location plus identifying metadata (serial numbers, owner, comments, maker notes, XMP). */
    fun stripSensitive(file: File): Boolean = runCatching {
        val e = ExifInterface(file.absolutePath)
        (LOCATION_TAGS + OTHER_SENSITIVE_TAGS).forEach { e.setAttribute(it, null) }
        e.saveAttributes()
        !hasLocation(file)
    }.getOrDefault(false)

    /** Readable metadata summary for the info sheet. */
    fun summary(file: File): List<Pair<String, String>> = runCatching {
        val e = ExifInterface(file.absolutePath)
        buildList {
            fun add(label: String, tag: String) { e.getAttribute(tag)?.takeIf { it.isNotBlank() }?.let { add(label to it) } }
            add("Camera make", ExifInterface.TAG_MAKE)
            add("Camera model", ExifInterface.TAG_MODEL)
            add("Lens", ExifInterface.TAG_LENS_MODEL)
            add("Date taken", ExifInterface.TAG_DATETIME_ORIGINAL)
            add("Time zone", ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
            add("Exposure time", ExifInterface.TAG_EXPOSURE_TIME)
            add("F-number", ExifInterface.TAG_F_NUMBER)
            add("ISO", ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
            add("Focal length", ExifInterface.TAG_FOCAL_LENGTH)
            add("Software", ExifInterface.TAG_SOFTWARE)
            add("Description", ExifInterface.TAG_IMAGE_DESCRIPTION)
            e.latLong?.let { add("EXIF GPS" to String.format(Locale.US, "%.6f, %.6f", it[0], it[1])) }
            add("EXIF GPS method", ExifInterface.TAG_GPS_PROCESSING_METHOD)
            add("EXIF GPS accuracy (m)", ExifInterface.TAG_GPS_H_POSITIONING_ERROR)
            add("EXIF image direction", ExifInterface.TAG_GPS_IMG_DIRECTION)
            if (e.latLong == null) add("EXIF GPS" to "None")
        }
    }.getOrDefault(emptyList())
}
