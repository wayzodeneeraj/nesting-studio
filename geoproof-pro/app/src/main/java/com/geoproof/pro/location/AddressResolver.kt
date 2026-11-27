package com.geoproof.pro.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToLong

/**
 * Reverse geocoding through the platform Geocoder. This usually needs internet
 * and sends coordinates to the device's geocoding provider, so it is only used
 * when the user enables "Address lookup". Failures return null (shown as
 * "Address unavailable") — an address is never guessed.
 */
class AddressResolver(context: Context) {
    private val appContext = context.applicationContext
    private val cache = object : LinkedHashMap<String, AddressInfo>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AddressInfo>?) = size > 64
    }

    val isAvailable: Boolean get() = Geocoder.isPresent()

    private fun key(lat: Double, lon: Double) = "${(lat * 5000).roundToLong()}:${(lon * 5000).roundToLong()}"

    suspend fun resolve(lat: Double, lon: Double, timeoutMs: Long = 6000): AddressInfo? {
        if (!Geocoder.isPresent()) return null
        val k = key(lat, lon)
        synchronized(cache) { cache[k] }?.let { return it }
        val result = withTimeoutOrNull(timeoutMs) { lookup(lat, lon) } ?: return null
        synchronized(cache) { cache[k] = result }
        return result
    }

    private suspend fun lookup(lat: Double, lon: Double): AddressInfo? {
        val geocoder = Geocoder(appContext, Locale.getDefault())
        val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) { if (cont.isActive) cont.resume(addresses.firstOrNull()) }
                    override fun onError(errorMessage: String?) { if (cont.isActive) cont.resume(null) }
                })
            }
        } else withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() }.getOrNull()
        }
        return address?.toInfo()
    }

    private fun Address.toInfo(): AddressInfo {
        val lines = (0..maxAddressLineIndex).mapNotNull { getAddressLine(it) }.filter { it.isNotBlank() }
        return AddressInfo(
            fullAddress = lines.joinToString(", ").ifBlank { null },
            city = locality ?: subAdminArea,
            state = adminArea,
            country = countryName,
            postalCode = postalCode,
        )
    }
}
