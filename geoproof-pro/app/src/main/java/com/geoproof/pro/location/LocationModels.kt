package com.geoproof.pro.location

import kotlinx.serialization.Serializable

/** A real fix reported by Android's LocationManager. Never synthesised. */
@Serializable
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val altitudeM: Double?,
    val provider: String,
    /** UTC wall-clock time of the fix (Location.getTime()). */
    val timeMillis: Long,
    /** Location.getElapsedRealtimeNanos(), used to compute age reliably. */
    val elapsedRealtimeNanos: Long,
    val speedMps: Float? = null,
    val bearingDeg: Float? = null,
    val isMock: Boolean = false,
)

@Serializable
data class AddressInfo(
    val fullAddress: String? = null,
    val city: String? = null,
    val state: String? = null,
    val country: String? = null,
    val postalCode: String? = null,
)

sealed interface LocationState {
    data object Idle : LocationState
    data object NoPermission : LocationState
    data object ProviderDisabled : LocationState
    data class Searching(val satellitesUsed: Int, val satellitesVisible: Int, val lastKnown: LocationFix?) : LocationState
    data class Fixed(
        val fix: LocationFix,
        val ageMillis: Long,
        val satellitesUsed: Int,
        val approximateOnly: Boolean,
    ) : LocationState {
        /** A fix is considered current for stamping when fresh and reasonably accurate. */
        val isCurrent: Boolean get() = ageMillis <= MAX_FIX_AGE_MS && (fix.accuracyM ?: Float.MAX_VALUE) <= MAX_ACCURACY_M
    }

    companion object {
        const val MAX_FIX_AGE_MS = 120_000L
        const val MAX_ACCURACY_M = 100f
    }
}
