package com.langqi.fakegps

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.langqi.fakegps.core.CadenceEngine
import com.langqi.fakegps.core.Format
import com.langqi.fakegps.core.GeoPoint
import com.langqi.fakegps.core.Route
import com.langqi.fakegps.core.StepSample
import com.langqi.fakegps.core.distanceMeters
import com.langqi.fakegps.core.getRoute
import com.langqi.fakegps.core.metersToLatDegrees
import com.langqi.fakegps.core.metersToLonDegrees
import com.langqi.fakegps.core.putRoute
import java.util.Random

/**
 * 前台服务：持有模拟引擎，沿路线按"步频×步幅"推进坐标，
 * 通过 setTestProviderLocation 写入 GPS / NETWORK 两个模拟提供者。
 * 引擎在服务里跑，配合悬浮窗可以在后台完整运行。
 */
class LocationMockService : Service() {

    private lateinit var locationManager: LocationManager
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private val rng = Random()

    private var route: Route? = null
    private var engine: CadenceEngine? = null
    private var lastSample: StepSample? = null
    private var altitude = 0.0
    private var overlay: OverlayController? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var running = false
    private var paused = false
    private var distance = 0.0
    private var steps = 0.0
    private var elapsedMs = 0L
    private var lastTick = 0L
    private var publishAcc = 0L
    private var lastGeo: GeoPoint? = null

    /** 路径随机曲线的固定相位，保证一次运行里曲线连续而不是每帧乱跳。 */
    private val jitterA = rng.nextDouble() * Math.PI * 2.0
    private val jitterB = rng.nextDouble() * Math.PI * 2.0
    private val jitterC = rng.nextDouble() * Math.PI * 2.0

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.elapsedRealtime()
            var dt = (now - lastTick) / 1000.0
            if (dt > 0.5) dt = 0.5
            lastTick = now

            if (!paused) {
                val sample = engine!!.step(dt)
                lastSample = sample
                distance += sample.speed * dt
                steps += sample.steps
                elapsedMs += (dt * 1000).toLong()
                recenterIfDrifted()
            }

            publishAcc += TICK_MS
            if (publishAcc >= PUBLISH_MS) {
                publishAcc = 0
                publish()
            }

            val total = route!!.totalMeters
            if (total > 0 && distance >= total) {
                distance = total
                publish()
                broadcastStatus(STATE_FINISHED, null)
                stopSimulation()
                stopSelf()
                return
            }
            handler?.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY
        when (action) {
            ACTION_START -> handleStart(intent)
            ACTION_PAUSE -> {
                if (running) {
                    paused = true
                    broadcastStatus(STATE_PAUSED, null)
                    overlay?.update(distance, elapsedMs, engine?.currentSpeed ?: 0.0, true)
                }
            }
            ACTION_RESUME -> {
                if (running) {
                    paused = false
                    lastTick = SystemClock.elapsedRealtime()
                    broadcastStatus(STATE_RUNNING, null)
                    overlay?.update(distance, elapsedMs, engine?.currentSpeed ?: 0.0, false)
                }
            }
            ACTION_STOP -> {
                broadcastStatus(STATE_FINISHED, null)
                stopSimulation()
                stopSelf()
            }
            ACTION_RESET -> recenterAndPublish()
            ACTION_SET_CADENCE -> engine?.setBaseCadence(intent.getDoubleExtra(EXTRA_CADENCE, 150.0))
            ACTION_SHOW_OVERLAY -> showOverlay()
            ACTION_HIDE_OVERLAY -> {
                overlay?.hide()
                overlay = null
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        route = intent.getRoute()
        engine = CadenceEngine(
            intent.getDoubleExtra(EXTRA_CADENCE, 150.0),
            intent.getDoubleExtra(EXTRA_STRIDE, 1.0)
        )
        altitude = intent.getDoubleExtra(EXTRA_ALTITUDE, 0.0)
        distance = 0.0
        steps = 0.0
        elapsedMs = 0L
        publishAcc = 0L
        lastGeo = null
        lastSample = null
        running = true
        paused = false

        startForeground(NOTIF_ID, buildNotification("正在沿路线以拟人步频前进"))

        if (!addTestProviders()) {
            running = false
            broadcastStatus(STATE_ERROR, null)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        acquireWakeLock()

        handlerThread = HandlerThread("mock-sim").also { it.start() }
        handler = Handler(handlerThread!!.looper)
        lastTick = SystemClock.elapsedRealtime()
        publish()
        handler?.postDelayed(tickRunnable, TICK_MS)
        broadcastStatus(STATE_RUNNING, null)

        if (intent.getBooleanExtra(EXTRA_OVERLAY, false)) showOverlay()
    }

    private fun showOverlay() {
        if (overlay != null) return
        val controller = OverlayController(this)
        if (controller.show()) {
            overlay = controller
            overlay?.update(distance, elapsedMs, engine?.currentSpeed ?: 0.0, paused)
        } else {
            broadcastStatus(if (paused) STATE_PAUSED else STATE_RUNNING, null, overlayDenied = true)
        }
    }

    /** 悬浮窗按钮：暂停 / 继续。 */
    fun overlayTogglePause() {
        if (!running) return
        paused = !paused
        if (!paused) lastTick = SystemClock.elapsedRealtime()
        broadcastStatus(if (paused) STATE_PAUSED else STATE_RUNNING, null)
        overlay?.update(distance, elapsedMs, engine?.currentSpeed ?: 0.0, paused)
    }

    /** 悬浮窗按钮：结束。 */
    fun overlayStop() {
        broadcastStatus(STATE_FINISHED, null)
        stopSimulation()
        stopSelf()
    }

    fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

    private fun publish(reset: Boolean = false) {
        val r = route ?: return
        val pos = r.pointAt(distance)
        val bearing = r.bearingAt(distance)
        val wander = applyPathNoise(pos, distance, bearing)
        lastGeo = wander
        val speed = engine?.currentSpeed ?: 0.0
        setProviderLocation(LocationManager.GPS_PROVIDER, wander, bearing, speed, 3.5f)
        setProviderLocation(LocationManager.NETWORK_PROVIDER, wander, bearing, speed, 8.0f)
        broadcastStatus(if (paused) STATE_PAUSED else STATE_RUNNING, wander, reset)
        overlay?.update(distance, elapsedMs, engine?.currentSpeed ?: 0.0, paused)
        val text = Format.distance(distance) + " · " + Format.duration(elapsedMs)
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID, buildNotification(text))
    }

    /**
     * 在路线两侧叠加连续、平滑的横向/纵向随机偏移：
     * 离开途经点越远幅度越大，正好落在途经点时偏移归零，
     * 因此轨迹是弯曲的，但仍然经过手绘/KML 的每一个点。
     */
    private fun applyPathNoise(base: GeoPoint, s: Double, bearing: Float): GeoPoint {
        val r = route ?: return base
        val taper = r.vertexTaper(s)
        val lateral = taper * (2.2 * Math.sin(s / 16.0 * 2.0 * Math.PI + jitterA) +
            0.9 * Math.sin(s / 6.1 * 2.0 * Math.PI + jitterB))
        val along = taper * 0.8 * Math.sin(s / 11.0 * 2.0 * Math.PI + jitterC)
        val theta = Math.toRadians(bearing.toDouble())
        val east = lateral * Math.cos(theta) + along * Math.sin(theta) + rng.nextGaussian() * 0.25
        val north = -lateral * Math.sin(theta) + along * Math.cos(theta) + rng.nextGaussian() * 0.25
        return GeoPoint(
            base.lat + metersToLatDegrees(north),
            base.lon + metersToLonDegrees(east, base.lat)
        )
    }

    /** 如果模拟点意外偏离路线（例如外部写入/长时间漂移），自动拉回最近点。 */
    private fun recenterIfDrifted() {
        val r = route ?: return
        val anchor = lastGeo ?: return
        if (distanceMeters(anchor, r.pointAt(distance)) > 8.0) {
            distance = r.nearestDistance(anchor)
        }
    }

    private fun recenterAndPublish() {
        val r = route ?: return
        val anchor = lastGeo
        if (anchor != null) distance = r.nearestDistance(anchor)
        publish(reset = true)
    }

    private fun setProviderLocation(provider: String, p: GeoPoint, bearing: Float, speed: Double, accuracy: Float) {
        val loc = Location(provider)
        loc.latitude = p.lat
        loc.longitude = p.lon
        loc.altitude = altitude
        loc.accuracy = accuracy
        loc.bearing = bearing
        loc.speed = speed.toFloat()
        loc.time = System.currentTimeMillis()
        loc.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        val extras = Bundle()
        extras.putInt("satellites", if (provider == LocationManager.GPS_PROVIDER) 9 else 6)
        loc.extras = extras
        locationManager.setTestProviderLocation(provider, loc)
    }

    private fun addTestProviders(): Boolean {
        return try {
            removeTestProviders()
            addProvider(LocationManager.GPS_PROVIDER, false, true)
            addProvider(LocationManager.NETWORK_PROVIDER, true, false)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    private fun addProvider(name: String, requiresNetwork: Boolean, requiresSatellite: Boolean) {
        val power = if (requiresSatellite) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ProviderProperties.POWER_USAGE_HIGH else Criteria.POWER_HIGH
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ProviderProperties.POWER_USAGE_LOW else Criteria.POWER_LOW
        }
        val accuracy = if (requiresSatellite) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ProviderProperties.ACCURACY_FINE else Criteria.ACCURACY_FINE
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ProviderProperties.ACCURACY_COARSE else Criteria.ACCURACY_COARSE
        }
        locationManager.addTestProvider(
            name, requiresNetwork, requiresSatellite, false, false,
            true, true, true, power, accuracy
        )
        locationManager.setTestProviderEnabled(name, true)
    }

    private fun removeTestProviders() {
        for (name in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                locationManager.setTestProviderEnabled(name, false)
                locationManager.removeTestProvider(name)
            } catch (ignored: Exception) {
            }
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "run:mock-gps").apply {
            acquire(6L * 60L * 60L * 1000L)
        }
    }

    private fun stopSimulation() {
        running = false
        handler?.removeCallbacksAndMessages(null)
        handlerThread?.quitSafely()
        handler = null
        handlerThread = null
        overlay?.hide()
        overlay = null
        wakeLock?.release()
        wakeLock = null
        removeTestProviders()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun broadcastStatus(
        state: String,
        pos: GeoPoint?,
        reset: Boolean = false,
        overlayDenied: Boolean = false
    ) {
        val i = Intent(ACTION_STATUS).setPackage(packageName)
        i.putExtra(EXTRA_STATE, state)
        i.putExtra(EXTRA_DISTANCE, distance)
        i.putExtra(EXTRA_ELAPSED, elapsedMs)
        i.putExtra(EXTRA_SPEED, engine?.currentSpeed ?: 0.0)
        i.putExtra(EXTRA_STEPS, steps)
        i.putExtra(EXTRA_CADENCE_ACTUAL, lastSample?.cadence ?: 0.0)
        i.putExtra(EXTRA_ACCEL_G, lastSample?.accelG ?: 1.0)
        i.putExtra(EXTRA_GYRO_DPS, lastSample?.gyroDps ?: 0.0)
        i.putExtra(EXTRA_GAIT_EVENT, lastSample?.event ?: "稳定巡航")
        i.putExtra(EXTRA_OVERLAY, overlay != null)
        if (overlayDenied) i.putExtra(EXTRA_OVERLAY_DENIED, true)
        if (reset) i.putExtra(EXTRA_RESET, true)
        if (pos != null) {
            i.putExtra(EXTRA_LAT, pos.lat)
            i.putExtra(EXTRA_LON, pos.lon)
        }
        sendBroadcast(i)
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW
        )
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): android.app.Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, RunActivity::class.java).apply { putRoute(route!!) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, LocationMockService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_route)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(0, "结束", stopPending)
            .build()
    }

    override fun onDestroy() {
        stopSimulation()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.langqi.fakegps.action.START"
        const val ACTION_PAUSE = "com.langqi.fakegps.action.PAUSE"
        const val ACTION_RESUME = "com.langqi.fakegps.action.RESUME"
        const val ACTION_STOP = "com.langqi.fakegps.action.STOP"
        const val ACTION_RESET = "com.langqi.fakegps.action.RESET"
        const val ACTION_SET_CADENCE = "com.langqi.fakegps.action.SET_CADENCE"
        const val ACTION_SHOW_OVERLAY = "com.langqi.fakegps.action.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.langqi.fakegps.action.HIDE_OVERLAY"
        const val ACTION_STATUS = "com.langqi.fakegps.action.STATUS"

        const val EXTRA_STATE = "state"
        const val EXTRA_DISTANCE = "distance"
        const val EXTRA_ELAPSED = "elapsed"
        const val EXTRA_SPEED = "speed"
        const val EXTRA_STEPS = "steps"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val EXTRA_CADENCE = "cadence"
        const val EXTRA_STRIDE = "stride"
        const val EXTRA_ALTITUDE = "altitude"
        const val EXTRA_OVERLAY = "overlay"
        const val EXTRA_CADENCE_ACTUAL = "cadence_actual"
        const val EXTRA_ACCEL_G = "accel_g"
        const val EXTRA_GYRO_DPS = "gyro_dps"
        const val EXTRA_GAIT_EVENT = "gait_event"
        const val EXTRA_RESET = "reset"
        const val EXTRA_OVERLAY_DENIED = "overlay_denied"

        const val STATE_IDLE = "IDLE"
        const val STATE_RUNNING = "RUNNING"
        const val STATE_PAUSED = "PAUSED"
        const val STATE_FINISHED = "FINISHED"
        const val STATE_ERROR = "ERROR"

        private const val CHANNEL_ID = "mock_gps_channel"
        private const val NOTIF_ID = 1
        private const val TICK_MS = 50L
        private const val PUBLISH_MS = 1000L
    }
}
