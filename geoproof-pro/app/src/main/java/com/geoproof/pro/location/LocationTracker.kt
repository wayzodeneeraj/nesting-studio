package com.geoproof.pro.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground-only location updates from Android's LocationManager (GPS and
 * network providers). No Google Play services dependency, works offline with
 * GPS. Never produces a location that the platform did not report.
 */
class LocationTracker(context: Context) {
    private val appContext = context.applicationContext
    private val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<LocationState>(LocationState.Idle)
    val state: StateFlow<LocationState> = _state.asStateFlow()

    private var best: LocationFix? = null
    private var satUsed = 0
    private var satVisible = 0
    private var running = false
    private var ticker: Job? = null
    private var gnssCallback: GnssStatus.Callback? = null

    private val listener = object : LocationListenerCompat {
        override fun onLocationChanged(location: Location) = onLocation(location)
        override fun onProviderEnabled(provider: String) = publish()
        override fun onProviderDisabled(provider: String) = publish()
    }

    fun hasFinePermission() = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasCoarsePermission() = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun isLocationEnabled() = LocationManagerCompat.isLocationEnabled(lm)

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) { publish(); return }
        if (!hasFinePermission() && !hasCoarsePermission()) { _state.value = LocationState.NoPermission; return }
        running = true
        val request = LocationRequestCompat.Builder(1000L)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(500L)
            .build()
        val providers = buildList {
            if (hasFinePermission() && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        providers.forEach { p ->
            runCatching { LocationManagerCompat.requestLocationUpdates(lm, p, request, listener, Looper.getMainLooper()) }
            runCatching { lm.getLastKnownLocation(p)?.let { onLocation(it, fromCache = true) } }
        }
        if (hasFinePermission()) {
            val cb = object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    var used = 0
                    for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                    satUsed = used; satVisible = status.satelliteCount
                    publish()
                }
                override fun onStopped() { satUsed = 0; satVisible = 0; publish() }
            }
            gnssCallback = cb
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) lm.registerGnssStatusCallback(ContextCompat.getMainExecutor(appContext), cb)
                else @Suppress("DEPRECATION") lm.registerGnssStatusCallback(cb, handler)
            }
        }
        // Refresh ages / staleness once per second.
        ticker = scope.launch { while (isActive) { publish(); delay(1000) } }
        publish()
    }

    // removeUpdates never needs a permission check; any SecurityException is caught below.
    @SuppressLint("MissingPermission")
    fun stop() {
        if (!running) return
        running = false
        runCatching { LocationManagerCompat.removeUpdates(lm, listener) }
        gnssCallback?.let { runCatching { lm.unregisterGnssStatusCallback(it) } }
        gnssCallback = null
        ticker?.cancel()
        _state.value = LocationState.Idle
    }

    private fun onLocation(loc: Location, fromCache: Boolean = false) {
        val fix = LocationFix(
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyM = if (loc.hasAccuracy()) loc.accuracy else null,
            altitudeM = if (loc.hasAltitude()) loc.altitude else null,
            provider = loc.provider ?: "unknown",
            timeMillis = loc.time,
            elapsedRealtimeNanos = loc.elapsedRealtimeNanos,
            speedMps = if (loc.hasSpeed()) loc.speed else null,
            bearingDeg = if (loc.hasBearing()) loc.bearing else null,
            isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) loc.isMock else @Suppress("DEPRECATION") loc.isFromMockProvider,
        )
        best = choose(best, fix)
        publish()
    }

    /** Prefer newer fixes; within 10 s prefer the more accurate one. */
    internal fun choose(current: LocationFix?, candidate: LocationFix): LocationFix {
        if (current == null) return candidate
        val dt = (candidate.elapsedRealtimeNanos - current.elapsedRealtimeNanos) / 1_000_000L
        val ca = candidate.accuracyM ?: Float.MAX_VALUE
        val cu = current.accuracyM ?: Float.MAX_VALUE
        return when {
            dt > 10_000 -> candidate
            dt < -10_000 -> current
            ca <= cu -> candidate
            dt > 0 && ca <= cu * 1.5f -> candidate
            else -> current
        }
    }

    private fun publish() {
        if (!running) return
        if (!hasFinePermission() && !hasCoarsePermission()) { _state.value = LocationState.NoPermission; return }
        if (!isLocationEnabled()) { _state.value = LocationState.ProviderDisabled; return }
        val fix = best
        if (fix == null) { _state.value = LocationState.Searching(satUsed, satVisible, null); return }
        val age = (SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos) / 1_000_000L
        val fixed = LocationState.Fixed(fix, age.coerceAtLeast(0), satUsed, approximateOnly = !hasFinePermission())
        _state.value = if (fixed.ageMillis > LocationState.MAX_FIX_AGE_MS) LocationState.Searching(satUsed, satVisible, fix) else fixed
    }
}
