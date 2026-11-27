package com.geoproof.pro.stamp

import android.graphics.Bitmap
import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.location.AddressInfo
import com.geoproof.pro.location.LocationFix
import kotlinx.serialization.Serializable

@Serializable
enum class StampStyle(val label: String, val defaultTitle: String) {
    MINIMAL("Minimal GPS", ""),
    ENGINEERING("Engineering site inspection", "SITE INSPECTION"),
    CONSTRUCTION("Construction site", "CONSTRUCTION SITE"),
    EDUCATIONAL("Educational institute", "FIELD VISIT"),
    INDUSTRIAL("Industrial inspection", "INDUSTRIAL INSPECTION"),
    RESEARCH("Research documentation", "RESEARCH DOCUMENTATION"),
    MAP("Map style", ""),
    CORPORATE("Corporate branding", ""),
}

/** [fromGps] marks values derived from the location fix / sensors rather than typed by the user. */
@Serializable
enum class StampField(val label: String, val fromGps: Boolean) {
    LATITUDE("Latitude", true),
    LONGITUDE("Longitude", true),
    ACCURACY("GPS accuracy", true),
    ALTITUDE("Altitude", true),
    DATE("Date", false),
    TIME("Time", false),
    ADDRESS("Full address", true),
    CITY("City", true),
    STATE("State", true),
    COUNTRY("Country", true),
    POSTAL_CODE("Postal code", true),
    COMPASS("Compass direction", true),
    PROJECT("Project name", false),
    ORGANIZATION("Organization name", false),
    REMARKS("Remarks", false),
    REFERENCE("Photo reference no.", false),
    LOGO("Custom logo", false),
}

@Serializable
enum class StampPosition(val label: String) {
    TOP_LEFT("Top left"), TOP_CENTER("Top centre"), TOP_RIGHT("Top right"),
    BOTTOM_LEFT("Bottom left"), BOTTOM_CENTER("Bottom centre"), BOTTOM_RIGHT("Bottom right"),
}

@Serializable
enum class LogoPlacement(val label: String) { LEFT("Left of text"), RIGHT("Right of text"), HEADER("In header"), NONE("Hidden") }

@Serializable
enum class StampFont(val label: String) { SANS("Sans"), SANS_MEDIUM("Sans medium"), CONDENSED("Condensed"), SERIF("Serif"), MONO("Monospace") }

@Serializable
data class StampConfig(
    val style: StampStyle = StampStyle.ENGINEERING,
    val title: String = StampStyle.ENGINEERING.defaultTitle,
    val fields: List<StampField> = DEFAULT_FIELDS,
    val position: StampPosition = StampPosition.BOTTOM_LEFT,
    val logoPlacement: LogoPlacement = LogoPlacement.LEFT,
    val font: StampFont = StampFont.SANS,
    val fontScale: Float = 1f,
    val textColor: Long = 0xFFFFFFFF,
    val labelColor: Long = 0xFFB9C7D8,
    val backgroundColor: Long = 0xFF0B2545,
    val backgroundOpacity: Float = 0.74f,
    val accentColor: Long = 0xFF2EC4B6,
    /** Stamp width as a fraction of the image's shorter side ... clamped to image width. */
    val widthFraction: Float = 0.72f,
    val showLabels: Boolean = true,
    val dateFormat: DateFormatChoice? = null,
    val use24h: Boolean? = null,
    val coordinateFormat: CoordinateFormat? = null,
    val logoPath: String? = null,
    val showMapThumbnail: Boolean = false,
) {
    companion object {
        val DEFAULT_FIELDS = listOf(
            StampField.LATITUDE, StampField.LONGITUDE, StampField.ACCURACY, StampField.ALTITUDE,
            StampField.DATE, StampField.TIME, StampField.ADDRESS, StampField.COMPASS,
            StampField.PROJECT, StampField.ORGANIZATION, StampField.REMARKS, StampField.LOGO,
        )

        fun preset(style: StampStyle): StampConfig {
            val base = StampConfig(style = style, title = style.defaultTitle)
            return when (style) {
                StampStyle.MINIMAL -> base.copy(
                    fields = listOf(StampField.LATITUDE, StampField.LONGITUDE, StampField.ACCURACY, StampField.DATE, StampField.TIME, StampField.ADDRESS),
                    backgroundColor = 0xFF000000, backgroundOpacity = 0.45f, showLabels = false,
                    logoPlacement = LogoPlacement.NONE, widthFraction = 0.62f, textColor = 0xFFFFFFFF,
                    labelColor = 0xFFDDDDDD,
                )
                StampStyle.ENGINEERING -> base
                StampStyle.CONSTRUCTION -> base.copy(
                    backgroundColor = 0xFF111111, backgroundOpacity = 0.78f, accentColor = 0xFFFFC107,
                    textColor = 0xFFFFFFFF, labelColor = 0xFFFFD54F, font = StampFont.CONDENSED,
                    fields = listOf(StampField.PROJECT, StampField.REFERENCE, StampField.DATE, StampField.TIME, StampField.LATITUDE, StampField.LONGITUDE, StampField.ACCURACY, StampField.ADDRESS, StampField.REMARKS, StampField.LOGO),
                )
                StampStyle.EDUCATIONAL -> base.copy(
                    backgroundColor = 0xFFFFFFFF, backgroundOpacity = 0.9f, accentColor = 0xFF0B2545,
                    textColor = 0xFF14213D, labelColor = 0xFF5C6B7E, font = StampFont.SERIF,
                    fields = listOf(StampField.ORGANIZATION, StampField.PROJECT, StampField.DATE, StampField.TIME, StampField.ADDRESS, StampField.LATITUDE, StampField.LONGITUDE, StampField.REMARKS, StampField.LOGO),
                    logoPlacement = LogoPlacement.HEADER,
                )
                StampStyle.INDUSTRIAL -> base.copy(
                    backgroundColor = 0xFF22262B, backgroundOpacity = 0.82f, accentColor = 0xFFF57C00,
                    textColor = 0xFFF2F2F2, labelColor = 0xFFFFB74D, font = StampFont.MONO,
                    fields = listOf(StampField.REFERENCE, StampField.PROJECT, StampField.DATE, StampField.TIME, StampField.LATITUDE, StampField.LONGITUDE, StampField.ALTITUDE, StampField.ACCURACY, StampField.COMPASS, StampField.REMARKS, StampField.LOGO),
                )
                StampStyle.RESEARCH -> base.copy(
                    backgroundColor = 0xFFFFFFFF, backgroundOpacity = 0.92f, accentColor = 0xFF1B998B,
                    textColor = 0xFF1F2933, labelColor = 0xFF6B7785, font = StampFont.SANS,
                    fields = listOf(StampField.REFERENCE, StampField.PROJECT, StampField.DATE, StampField.TIME, StampField.LATITUDE, StampField.LONGITUDE, StampField.ALTITUDE, StampField.ACCURACY, StampField.ADDRESS, StampField.REMARKS),
                    logoPlacement = LogoPlacement.NONE,
                )
                StampStyle.MAP -> base.copy(
                    backgroundColor = 0xFF000000, backgroundOpacity = 0.6f, showMapThumbnail = true,
                    fields = listOf(StampField.ADDRESS, StampField.LATITUDE, StampField.LONGITUDE, StampField.ACCURACY, StampField.DATE, StampField.TIME, StampField.COMPASS),
                    logoPlacement = LogoPlacement.NONE, widthFraction = 0.9f, showLabels = false,
                )
                StampStyle.CORPORATE -> base.copy(
                    backgroundColor = 0xFFFFFFFF, backgroundOpacity = 0.9f, accentColor = 0xFF0B2545,
                    textColor = 0xFF1F2933, labelColor = 0xFF607080, font = StampFont.SANS_MEDIUM,
                    fields = listOf(StampField.ORGANIZATION, StampField.PROJECT, StampField.DATE, StampField.TIME, StampField.ADDRESS, StampField.LATITUDE, StampField.LONGITUDE, StampField.LOGO),
                    logoPlacement = LogoPlacement.HEADER,
                )
            }
        }
    }
}

/** Values to print in a stamp. Location members are null when no real fix is available. */
data class StampData(
    val timestamp: Long,
    val fix: LocationFix?,
    val address: AddressInfo?,
    val bearingDeg: Float?,
    val projectName: String?,
    val organization: String?,
    val remarks: String?,
    val referenceNo: String?,
    val logo: Bitmap?,
    val map: Bitmap?,
)
