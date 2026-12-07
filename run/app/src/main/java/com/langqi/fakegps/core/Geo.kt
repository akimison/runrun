package com.langqi.fakegps.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 一个 WGS84 地理坐标点。 */
data class GeoPoint(val lat: Double, val lon: Double)

private const val EARTH_RADIUS = 6371008.8

/** 两点球面距离（米）。 */
fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS * Math.asin(sqrt(h))
}

/** 从 a 指向 b 的方位角（度，0=正北，顺时针）。 */
fun bearingDegrees(a: GeoPoint, b: GeoPoint): Float {
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val y = sin(dLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
    val deg = Math.toDegrees(atan2(y, x))
    return ((deg + 360.0) % 360.0).toFloat()
}

/** 把"米"换算成纬度偏移（度）。 */
fun metersToLatDegrees(m: Double): Double = m / 111320.0

/** 把"米"换算成经度偏移（度），随纬度收缩。 */
fun metersToLonDegrees(m: Double, atLat: Double): Double =
    m / (111320.0 * cos(Math.toRadians(atLat)).coerceAtLeast(1e-6))

/** 线性插值。 */
fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
