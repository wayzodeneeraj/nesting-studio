package com.geoproof.pro.location

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.geoproof.pro.TestImages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LocationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun withoutPermissionReportsNoPermission() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val t = LocationTracker(app)
        t.start()
        assertTrue(t.state.value is LocationState.NoPermission)
        t.stop()
    }

    @Test fun reportsExactPlatformFixUnchanged() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val t = LocationTracker(app)
        t.start()
        val loc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 18.5204303; longitude = 73.8567437; accuracy = 3.2f; altitude = 561.0
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        shadowOf(lm).simulateLocation(loc)
        shadowOf(Looper.getMainLooper()).idle()
        val st = t.state.value
        assertTrue("state was $st", st is LocationState.Fixed)
        val fix = (st as LocationState.Fixed).fix
        assertEquals(18.5204303, fix.latitude, 0.0)
        assertEquals(73.8567437, fix.longitude, 0.0)
        assertEquals(3.2f, fix.accuracyM!!, 0f)
        assertEquals("gps", fix.provider)
        assertTrue(st.isCurrent)
        t.stop()
    }

    @Test fun locationOffReported() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setLocationEnabled(false)
        val t = LocationTracker(app)
        t.start()
        assertTrue(t.state.value is LocationState.ProviderDisabled)
        t.stop()
    }

    @Test fun inaccurateOrOldFixIsNotCurrent() {
        val fresh = LocationState.Fixed(TestImages.fix(acc = 4f), ageMillis = 5_000, satellitesUsed = 8, approximateOnly = false)
        val vague = LocationState.Fixed(TestImages.fix(acc = 1500f), ageMillis = 5_000, satellitesUsed = 0, approximateOnly = true)
        val old = LocationState.Fixed(TestImages.fix(acc = 4f), ageMillis = 10 * 60_000, satellitesUsed = 8, approximateOnly = false)
        assertTrue(fresh.isCurrent); assertTrue(!vague.isCurrent); assertTrue(!old.isCurrent)
    }

    @Test fun choosesNewerOrMoreAccurateFix() {
        val t = LocationTracker(app)
        val a = LocationFix(1.0, 1.0, 50f, null, "network", 0, 1_000_000_000L)
        val b = LocationFix(1.0001, 1.0, 5f, null, "gps", 0, 2_000_000_000L)
        val c = LocationFix(1.0002, 1.0, 80f, null, "network", 0, 3_000_000_000L)
        assertEquals(b, t.choose(a, b))
        assertEquals(b, t.choose(b, c)) // only 1 s newer and much less accurate
        val d = LocationFix(1.0003, 1.0, 80f, null, "network", 0, 20_000_000_000L)
        assertEquals(d, t.choose(b, d)) // much newer wins
    }
}
