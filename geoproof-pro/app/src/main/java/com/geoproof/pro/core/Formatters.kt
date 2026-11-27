package com.geoproof.pro.core

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@Serializable
enum class CoordinateFormat(val label: String) {
    DECIMAL("Decimal degrees (18.520430°)"),
    DMS("Degrees, minutes, seconds (18°31'13.5\"N)"),
}

@Serializable
enum class DateFormatChoice(val pattern: String, val label: String) {
    DD_MM_YYYY("dd/MM/yyyy", "27/11/2026"),
    MM_DD_YYYY("MM/dd/yyyy", "11/27/2026"),
    YYYY_MM_DD("yyyy-MM-dd", "2026-11-27"),
    D_MMM_YYYY("d MMM yyyy", "27 Nov 2026"),
    DD_MM_YYYY_DASH("dd-MM-yyyy", "27-11-2026"),
}

object Formatters {
    fun latitude(value: Double, format: CoordinateFormat): String = when (format) {
        CoordinateFormat.DECIMAL -> String.format(Locale.US, "%.6f°", value)
        CoordinateFormat.DMS -> dms(value, if (value >= 0) 'N' else 'S')
    }

    fun longitude(value: Double, format: CoordinateFormat): String = when (format) {
        CoordinateFormat.DECIMAL -> String.format(Locale.US, "%.6f°", value)
        CoordinateFormat.DMS -> dms(value, if (value >= 0) 'E' else 'W')
    }

    fun latLong(lat: Double, lon: Double, format: CoordinateFormat): String =
        "${latitude(lat, format)}, ${longitude(lon, format)}"

    /** Degrees, minutes, seconds with one decimal on seconds, e.g. 18°31'13.5"N. */
    fun dms(value: Double, hemisphere: Char): String {
        val a = abs(value)
        var deg = floor(a).toInt()
        val minFull = (a - deg) * 60.0
        var min = floor(minFull).toInt()
        var sec = ((minFull - min) * 60.0 * 10.0).roundToInt() / 10.0
        if (sec >= 60.0) { sec -= 60.0; min += 1 }
        if (min >= 60) { min -= 60; deg += 1 }
        return String.format(Locale.US, "%d°%02d'%04.1f\"%c", deg, min, sec, hemisphere)
    }

    fun date(millis: Long, choice: DateFormatChoice): String =
        SimpleDateFormat(choice.pattern, Locale.getDefault()).format(Date(millis))

    fun time(millis: Long, use24h: Boolean, seconds: Boolean = true): String {
        val p = if (use24h) (if (seconds) "HH:mm:ss" else "HH:mm") else (if (seconds) "hh:mm:ss a" else "hh:mm a")
        return SimpleDateFormat(p, Locale.getDefault()).format(Date(millis))
    }

    fun timeZone(millis: Long): String {
        val offsetMin = java.util.TimeZone.getDefault().getOffset(millis) / 60000
        val a = abs(offsetMin)
        return String.format(Locale.US, "GMT%c%02d:%02d", if (offsetMin >= 0) '+' else '-', a / 60, a % 60)
    }

    fun fileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun accuracy(meters: Float): String =
        if (meters < 10) String.format(Locale.US, "±%.1f m", meters) else String.format(Locale.US, "±%.0f m", meters)

    fun altitude(meters: Double): String = String.format(Locale.US, "%.0f m", meters)

    private val compassPoints = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

    fun compass(deg: Float): String {
        val d = ((deg % 360f) + 360f) % 360f
        val idx = ((d / 22.5f) + 0.5f).toInt() % 16
        return "${compassPoints[idx]} ${d.roundToInt()}°"
    }

    fun ageDescription(ageMillis: Long): String {
        val s = ageMillis / 1000
        return when {
            s < 60 -> "${s}s"
            s < 3600 -> "${s / 60} min"
            else -> "${s / 3600} h ${(s % 3600) / 60} min"
        }
    }
}
