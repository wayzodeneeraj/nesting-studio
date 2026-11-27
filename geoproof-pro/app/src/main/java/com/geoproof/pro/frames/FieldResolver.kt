package com.geoproof.pro.frames

import com.geoproof.pro.core.CoordinateFormat
import com.geoproof.pro.core.DateFormatChoice
import com.geoproof.pro.core.Formatters
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.data.settings.AppSettings

/** Facts about a specific photo. Location is only present when really known. */
data class PhotoMeta(
    val timeMillis: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null,
    val referenceNo: String? = null,
    val remarks: String? = null,
)

/**
 * Resolves dynamic field values. Priority: values typed into the document →
 * project → profile defaults → photo metadata. Location fields are taken only
 * from the photo's real metadata (or a value the user typed); never invented.
 */
object FieldResolver {
    fun resolve(
        doc: FrameDocument,
        settings: AppSettings,
        project: ProjectEntity?,
        meta: PhotoMeta,
        dateFormat: DateFormatChoice = settings.dateFormat,
        coord: CoordinateFormat = settings.coordinateFormat,
    ): Map<DynamicField, String> {
        val v = doc.values
        val m = mutableMapOf<DynamicField, String>()
        fun put(f: DynamicField, s: String?) { s?.trim()?.takeIf { it.isNotEmpty() }?.let { m[f] = it } }
        put(DynamicField.ORGANIZATION, v.organization ?: project?.organization?.takeIf { it.isNotBlank() } ?: settings.profileOrganization)
        put(DynamicField.EVENT, v.event)
        put(DynamicField.PROJECT, v.project ?: project?.name)
        put(DynamicField.DEPARTMENT, v.department ?: settings.profileDepartment)
        put(DynamicField.USER_NAME, v.userName ?: settings.profileUserName)
        put(DynamicField.DATE, Formatters.date(meta.timeMillis, dateFormat))
        put(DynamicField.TIME, Formatters.time(meta.timeMillis, settings.use24h, seconds = false))
        if (meta.latitude != null && meta.longitude != null) {
            put(DynamicField.LATITUDE, Formatters.latitude(meta.latitude, coord))
            put(DynamicField.LONGITUDE, Formatters.longitude(meta.longitude, coord))
        }
        put(DynamicField.LOCATION, v.location ?: meta.address
            ?: if (meta.latitude != null && meta.longitude != null) Formatters.latLong(meta.latitude, meta.longitude, coord) else null)
        put(DynamicField.REMARKS, v.remarks ?: meta.remarks)
        put(DynamicField.REFERENCE, meta.referenceNo)
        put(DynamicField.LOGO, "logo")
        return m
    }
}
