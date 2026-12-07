package com.langqi.fakegps.core

import android.content.Intent

private const val EXTRA_LAT = "route_lat"
private const val EXTRA_LON = "route_lon"

fun Intent.putRoute(route: Route) {
    putExtra(EXTRA_LAT, route.points.map { it.lat }.toDoubleArray())
    putExtra(EXTRA_LON, route.points.map { it.lon }.toDoubleArray())
}

fun Intent.getRoute(): Route {
    val lat = getDoubleArrayExtra(EXTRA_LAT) ?: DoubleArray(0)
    val lon = getDoubleArrayExtra(EXTRA_LON) ?: DoubleArray(0)
    val pts = ArrayList<GeoPoint>(lat.size)
    for (i in lat.indices) pts.add(GeoPoint(lat[i], lon[i]))
    return Route(pts)
}
