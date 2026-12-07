package com.langqi.fakegps.core

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.sqrt

/**
 * 读取手机自身的加速度计与陀螺仪，估计真实步频与动作强度。
 * 用于"跟随手机步频"：当用户带着手机真实走动/跑步时，模拟步频跟着人走。
 */
class MotionSensors(context: Context) : SensorEventListener {

    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    var cadence = 0.0
        private set
    var intensity = 0.0
        private set
    var stepCount = 0
        private set

    private var smoothMag = 9.81
    private var lastStepMs = 0L
    private var lastGyroMs = 0L

    fun start() {
        accelerometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gyroscope?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        manager.unregisterListener(this)
        cadence = 0.0
        intensity = 0.0
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> onAccelerometer(event)
            Sensor.TYPE_GYROSCOPE -> onGyroscope(event)
        }
    }

    private fun onAccelerometer(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val mag = sqrt(x * x + y * y + z * z)
        smoothMag += (mag - smoothMag) * 0.4
        val now = SystemClock.elapsedRealtime()
        if (smoothMag > 11.2 && now - lastStepMs > 240) {
            if (lastStepMs > 0 && now - lastStepMs < 2000) {
                val instant = 60000.0 / (now - lastStepMs)
                cadence = if (cadence < 30.0) instant else cadence * 0.7 + instant * 0.3
            }
            lastStepMs = now
            stepCount++
        }
        if (lastStepMs > 0 && now - lastStepMs > 2200) {
            cadence *= 0.85
            if (cadence < 25.0) cadence = 0.0
        }
    }

    private fun onGyroscope(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        val g = sqrt(event.values[0] * event.values[0] +
            event.values[1] * event.values[1] +
            event.values[2] * event.values[2])
        if (now - lastGyroMs > 80) {
            intensity = intensity * 0.8 + g * 0.2
            lastGyroMs = now
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
