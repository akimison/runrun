package com.langqi.fakegps.core

import java.util.Locale

object Format {
    fun distance(m: Double): String =
        if (m < 1000.0) String.format(Locale.US, "%.0f m", m)
        else String.format(Locale.US, "%.2f km", m / 1000.0)

    fun duration(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun pace(speed: Double): String {
        if (speed <= 0.1) return "--'--\""
        val secPerKm = 1000.0 / speed
        val m = (secPerKm / 60).toInt()
        val s = (secPerKm % 60).toInt()
        return String.format(Locale.US, "%d'%02d\"", m, s)
    }

    fun speed(speed: Double): String = String.format(Locale.US, "%.2f m/s", speed)
}
