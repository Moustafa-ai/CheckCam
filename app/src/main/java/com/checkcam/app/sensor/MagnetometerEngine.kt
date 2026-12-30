package com.checkcam.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

data class MagnetometerReading(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val magnitude: Float = 0f,
    val baseline: Float = 45f,
    val delta: Float = 0f,
    val isSensorAvailable: Boolean = true
)

class MagnetometerEngine(
    context: Context,
    private val onReading: (MagnetometerReading) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val magneticSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private var baseline: Float = 45f
    private var lastMagnitude: Float = 45f
    private var hasCalibratedOnce = false

    val isAvailable: Boolean
        get() = magneticSensor != null

    fun start() {
        if (magneticSensor == null) {
            onReading(MagnetometerReading(isSensorAvailable = false))
            return
        }
        sensorManager.registerListener(this, magneticSensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun calibrate() {
        baseline = lastMagnitude
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_MAGNETIC_FIELD) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val mag = sqrt(x * x + y * y + z * z)
        lastMagnitude = mag

        if (!hasCalibratedOnce) {
            baseline = mag
            hasCalibratedOnce = true
        }

        val delta = abs(mag - baseline)
        onReading(
            MagnetometerReading(
                x = x,
                y = y,
                z = z,
                magnitude = mag,
                baseline = baseline,
                delta = delta,
                isSensorAvailable = true
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
