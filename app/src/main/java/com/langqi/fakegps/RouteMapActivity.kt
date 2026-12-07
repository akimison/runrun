package com.langqi.fakegps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Paint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.langqi.fakegps.core.AMapTileSource
import com.langqi.fakegps.core.CoordTransform
import com.langqi.fakegps.core.Format
import com.langqi.fakegps.core.GeoPoint as CoreGeo
import com.langqi.fakegps.core.Route
import com.langqi.fakegps.core.putRoute
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

class RouteMapActivity : AppCompatActivity() {

    private lateinit var map: MapView
    private lateinit var tvDistance: TextView
    private lateinit var tvPoints: TextView
    private lateinit var polyline: Polyline
    private lateinit var lm: LocationManager
    private lateinit var palette: ThemeManager.Palette

    private val main = Handler(Looper.getMainLooper())
    private var locateListener: LocationListener? = null

    /** 云塘校区田径场（WGS-84）。地图初始一定落在这里。 */
    private val campus = doubleArrayOf(28.067918, 112.99985)

    /** 路线点一律保存 WGS-84；画到高德底图前才转成 GCJ-02。 */
    private val points = ArrayList<GeoPoint>()

    private val kmlPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        val route = if (text == null) Route(emptyList()) else Route.fromKml(text)
        if (route.points.size < 2) {
            Toast.makeText(this, R.string.kml_empty, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        points.clear()
        route.points.forEach { points.add(GeoPoint(it.lat, it.lon)) }
        redraw()
        zoomToPoints()
        Toast.makeText(this, getString(R.string.kml_loaded, points.size), Toast.LENGTH_SHORT).show()
    }

    private val oneShot = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            centerOn(location)
            Toast.makeText(this@RouteMapActivity, R.string.autocenter_done, Toast.LENGTH_SHORT).show()
            stopLocate()
        }
    }

    private val eventsOverlay by lazy {
        MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                val w = CoordTransform.gcj2wgs(p.latitude, p.longitude)
                points.add(GeoPoint(w[0], w[1]))
                redraw()
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean = false
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_route_map)
        ThemeManager.applyWindow(this)
        palette = ThemeManager.current(this)

        map = findViewById(R.id.map_route)
        tvDistance = findViewById(R.id.tv_distance)
        tvPoints = findViewById(R.id.tv_points)
        lm = getSystemService(LOCATION_SERVICE) as LocationManager

        map.setTileSource(AMapTileSource())
        map.setMultiTouchControls(true)
        map.controller.setZoom(17.0)
        val center = CoordTransform.wgs2gcj(campus[0], campus[1])
        map.controller.setCenter(GeoPoint(center[0], center[1]))

        polyline = Polyline(map).apply {
            outlinePaint.color = palette.primary
            outlinePaint.strokeWidth = 9f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }

        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_undo).setOnClickListener {
            if (points.isNotEmpty()) {
                points.removeAt(points.size - 1)
                redraw()
            }
        }
        findViewById<View>(R.id.btn_clear).setOnClickListener {
            points.clear()
            redraw()
        }
        findViewById<View>(R.id.btn_autocenter).setOnClickListener { autoRecenter() }
        findViewById<View>(R.id.btn_import_kml).setOnClickListener { kmlPicker.launch(arrayOf("*/*")) }
        findViewById<View>(R.id.btn_next).setOnClickListener { goNext() }

        redraw()
        main.post { autoLocateIfNearCampus() }
    }

    private fun lastKnown(): Location? {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED) return null
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                val l = lm.getLastKnownLocation(provider)
                if (l != null) return l
            } catch (ignored: Exception) {
            }
        }
        return null
    }

    /** 只在校区附近时自动跟随手机定位；人在外地时保持云塘初始点位。 */
    private fun autoLocateIfNearCampus() {
        val last = lastKnown() ?: return
        val d = FloatArray(1)
        Location.distanceBetween(last.latitude, last.longitude, campus[0], campus[1], d)
        if (d[0] < 30000f) centerOn(last)
    }

    private fun centerOn(location: Location) {
        val g = CoordTransform.wgs2gcj(location.latitude, location.longitude)
        map.controller.setCenter(GeoPoint(g[0], g[1]))
    }

    private fun autoRecenter() {
        if (points.isNotEmpty()) {
            zoomToPoints()
            Toast.makeText(this, R.string.autocenter_route, Toast.LENGTH_SHORT).show()
            return
        }
        val last = lastKnown()
        if (last != null) {
            centerOn(last)
            Toast.makeText(this, R.string.autocenter_done, Toast.LENGTH_SHORT).show()
        } else {
            locateOnce()
        }
    }

    private fun locateOnce() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.autocenter_no_location, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, oneShot, Looper.getMainLooper())
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 0f, oneShot, Looper.getMainLooper())
            locateListener = oneShot
            main.postDelayed({ stopLocate() }, 8000L)
        } catch (ignored: Exception) {
            Toast.makeText(this, R.string.autocenter_no_location, Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopLocate() {
        val listener = locateListener ?: return
        try {
            lm.removeUpdates(listener)
        } catch (ignored: Exception) {
        }
        locateListener = null
    }

    private fun toGcj(p: GeoPoint): GeoPoint {
        val g = CoordTransform.wgs2gcj(p.latitude, p.longitude)
        return GeoPoint(g[0], g[1])
    }

    private fun totalDistance(): Double {
        var d = 0.0
        for (i in 1 until points.size) d += points[i - 1].distanceToAsDouble(points[i])
        return d
    }

    private fun redraw() {
        map.overlays.clear()
        val display = points.map { toGcj(it) }
        if (display.size >= 2) {
            polyline.setPoints(display)
            map.overlays.add(polyline)
        }
        display.forEachIndexed { index, p ->
            val marker = Marker(map)
            marker.position = p
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            marker.icon = ContextCompat.getDrawable(this, R.drawable.ic_map_pin)
            marker.title = "点 " + (index + 1)
            map.overlays.add(marker)
        }
        map.overlays.add(eventsOverlay)
        tvDistance.text = Format.distance(totalDistance())
        tvPoints.text = points.size.toString()
        map.invalidate()
    }

    private fun zoomToPoints() {
        if (points.isEmpty()) return
        if (points.size == 1) {
            map.controller.setCenter(toGcj(points[0]))
            return
        }
        map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points.map { toGcj(it) }), true, 120)
    }

    private fun goNext() {
        if (points.size < 2) {
            Toast.makeText(this, R.string.route_need_points, Toast.LENGTH_SHORT).show()
            return
        }
        val route = Route(points.map { CoreGeo(it.latitude, it.longitude) })
        startActivity(Intent(this, RunActivity::class.java).apply { putRoute(route) })
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
    }

    override fun onDestroy() {
        stopLocate()
        super.onDestroy()
    }
}
