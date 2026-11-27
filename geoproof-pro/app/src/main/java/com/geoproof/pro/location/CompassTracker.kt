package com.geoproof.pro.location

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Device heading from the rotation-vector sensor, corrected to true north
 * when a location fix is known. Emits null when the device has no compass.
 */
class CompassTracker(context: Context) : SensorEventListener {
    private val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val _heading = MutableStateFlow<Float?>(null)
    val heading: StateFlow<Float?> = _heading.asStateFlow()
    val isSupported: Boolean get() = sensor != null

    var displayRotation: Int = Surface.ROTATION_0
    private var declination = 0f
    private var sinAvg = 0.0
    private var cosAvg = 1.0
    private var started = false

    fun start() {
        if (started || sensor == null) return
        started = true
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        if (!started) return
        started = false
        sm.unregisterListener(this)
        _heading.value = null
    }

    fun updateDeclination(fix: LocationFix?) {
        if (fix == null) return
        declination = GeomagneticField(fix.latitude.toFloat(), fix.longitude.toFloat(), (fix.altitudeM ?: 0.0).toFloat(), fix.timeMillis).declination
    }

    override fun onSensorChanged(event: SensorEvent) {
        val r = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(r, event.values)
        val remapped = FloatArray(9)
        // Heading of the camera's viewing direction (device -Z axis) for a phone held upright.
        val (ax, ay) = when (displayRotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Z to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Z
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Z to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Z
        }
        SensorManager.remapCoordinateSystem(r, ax, ay, remapped)
        val o = FloatArray(3)
        SensorManager.getOrientation(remapped, o)
        val deg = Math.toDegrees(o[0].toDouble()) + declination
        // Smooth on the unit circle to avoid 359°/0° jumps.
        val rad = Math.toRadians(deg)
        sinAvg = sinAvg * 0.85 + sin(rad) * 0.15
        cosAvg = cosAvg * 0.85 + cos(rad) * 0.15
        val smoothed = (Math.toDegrees(atan2(sinAvg, cosAvg)) + 360.0) % 360.0
        _heading.value = smoothed.toFloat()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
