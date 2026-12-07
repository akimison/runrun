package com.langqi.fakegps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.langqi.fakegps.core.AMapTileSource
import com.langqi.fakegps.core.CadenceEngine
import com.langqi.fakegps.core.CoordTransform
import com.langqi.fakegps.core.Format
import com.langqi.fakegps.core.MotionSensors
import com.langqi.fakegps.core.Route
import com.langqi.fakegps.core.getRoute
import com.langqi.fakegps.core.putRoute
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.util.Locale
import kotlin.math.abs

class RunActivity : AppCompatActivity() {

    private lateinit var map: MapView
    private lateinit var route: Route
    private lateinit var selfMarker: Marker

    private lateinit var tvDistance: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvPace: TextView
    private lateinit var tvSteps: TextView
    private lateinit var tvSpeed: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvCadenceVal: TextView
    private lateinit var tvStrideVal: TextView
    private lateinit var tvEstSpeed: TextView
    private lateinit var tvSensorCadence: TextView
    private lateinit var tvAccel: TextView
    private lateinit var tvGyro: TextView
    private lateinit var tvGaitEvent: TextView
    private lateinit var sliderCadence: Slider
    private lateinit var sliderStride: Slider
    private lateinit var etAltitude: EditText
    private lateinit var btnStart: MaterialButton
    private lateinit var btnPause: MaterialButton
    private lateinit var btnStop: MaterialButton
    private lateinit var btnRecenter: MaterialButton
    private lateinit var switchOverlay: SwitchMaterial
    private lateinit var switchFollow: SwitchMaterial
    private lateinit var palette: ThemeManager.Palette

    private lateinit var sensors: MotionSensors
    private val prefs by lazy { getSharedPreferences("run", MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())

    private var paused = false
    private var running = false
    private var suppressOverlay = false
    private var lastSentCadence = 0.0

    private val sensorTick = object : Runnable {
        override fun run() {
            val cadence = sensors.cadence
            val text = if (cadence >= 45.0) {
                String.format(Locale.US, "%d 步/分", cadence.toInt())
            } else {
                getString(R.string.gait_no_signal)
            }
            tvSensorCadence.text = text
            if (switchFollow.isChecked && running && cadence >= 60.0 &&
                abs(cadence - lastSentCadence) > 3.0) {
                lastSentCadence = cadence
                startService(Intent(this@RunActivity, LocationMockService::class.java).apply {
                    action = LocationMockService.ACTION_SET_CADENCE
                    putExtra(LocationMockService.EXTRA_CADENCE, cadence)
                })
            }
            main.postDelayed(this, 1000L)
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getBooleanExtra(LocationMockService.EXTRA_OVERLAY_DENIED, false)) {
                Toast.makeText(this@RunActivity, R.string.overlay_denied, Toast.LENGTH_LONG).show()
                suppressOverlay = true
                switchOverlay.isChecked = false
                suppressOverlay = false
            }
            if (intent.getBooleanExtra(LocationMockService.EXTRA_RESET, false) &&
                intent.hasExtra(LocationMockService.EXTRA_STATE)) {
                Toast.makeText(this@RunActivity, R.string.recentered, Toast.LENGTH_SHORT).show()
            }
            val state = intent.getStringExtra(LocationMockService.EXTRA_STATE) ?: return
            if (state == LocationMockService.STATE_ERROR) {
                Toast.makeText(
                    this@RunActivity,
                    "请先在开发者选项里把本应用设为「模拟位置信息应用」",
                    Toast.LENGTH_LONG
                ).show()
                applyState(LocationMockService.STATE_IDLE)
                return
            }
            val dist = intent.getDoubleExtra(LocationMockService.EXTRA_DISTANCE, 0.0)
            val elapsed = intent.getLongExtra(LocationMockService.EXTRA_ELAPSED, 0L)
            val speed = intent.getDoubleExtra(LocationMockService.EXTRA_SPEED, 0.0)
            val steps = intent.getDoubleExtra(LocationMockService.EXTRA_STEPS, 0.0)
            tvDistance.text = Format.distance(dist)
            tvTime.text = Format.duration(elapsed)
            tvPace.text = Format.pace(speed)
            tvSteps.text = steps.toInt().toString()
            tvSpeed.text = Format.speed(speed)
            tvAccel.text = String.format(Locale.US, "%.1f g",
                intent.getDoubleExtra(LocationMockService.EXTRA_ACCEL_G, 1.0))
            tvGyro.text = String.format(Locale.US, "%.0f °/s",
                intent.getDoubleExtra(LocationMockService.EXTRA_GYRO_DPS, 0.0))
            tvGaitEvent.text = getString(
                R.string.gait_event_prefix,
                intent.getStringExtra(LocationMockService.EXTRA_GAIT_EVENT) ?: "稳定巡航"
            )
            if (intent.hasExtra(LocationMockService.EXTRA_LAT)) {
                val lat = intent.getDoubleExtra(LocationMockService.EXTRA_LAT, route.start.lat)
                val lon = intent.getDoubleExtra(LocationMockService.EXTRA_LON, route.start.lon)
                val gp = toGcj(lat, lon)
                selfMarker.position = gp
                map.controller.setCenter(gp)
                map.invalidate()
            }
            applyState(state)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        route = intent.getRoute()
        if (route.isEmpty) {
            Toast.makeText(this, R.string.route_need_points, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        setContentView(R.layout.activity_run)
        palette = ThemeManager.current(this)
        ThemeManager.applyWindow(this)

        map = findViewById(R.id.map_run)
        tvDistance = findViewById(R.id.tv_distance)
        tvTime = findViewById(R.id.tv_time)
        tvPace = findViewById(R.id.tv_pace)
        tvSteps = findViewById(R.id.tv_steps)
        tvSpeed = findViewById(R.id.tv_speed)
        tvStatus = findViewById(R.id.tv_status)
        tvCadenceVal = findViewById(R.id.tv_cadence_val)
        tvStrideVal = findViewById(R.id.tv_stride_val)
        tvEstSpeed = findViewById(R.id.tv_est_speed)
        tvSensorCadence = findViewById(R.id.tv_sensor_cadence)
        tvAccel = findViewById(R.id.tv_accel)
        tvGyro = findViewById(R.id.tv_gyro)
        tvGaitEvent = findViewById(R.id.tv_gait_event)
        sliderCadence = findViewById(R.id.slider_cadence)
        sliderStride = findViewById(R.id.slider_stride)
        etAltitude = findViewById(R.id.et_altitude)
        btnStart = findViewById(R.id.btn_start)
        btnPause = findViewById(R.id.btn_pause)
        btnStop = findViewById(R.id.btn_stop)
        btnRecenter = findViewById(R.id.btn_recenter)
        switchOverlay = findViewById(R.id.switch_overlay)
        switchFollow = findViewById(R.id.switch_follow)

        sensors = MotionSensors(this)

        setupMap()
        setupPresets()
        sliderCadence.addOnChangeListener { _, _, _ -> updateCadenceLabels() }
        sliderStride.addOnChangeListener { _, _, _ -> updateCadenceLabels() }
        updateCadenceLabels()
        sliderCadence.trackActiveTintList = ThemeManager.sliderColors(palette)
        sliderCadence.thumbTintList = ThemeManager.sliderColors(palette)
        sliderStride.trackActiveTintList = ThemeManager.sliderColors(palette)
        sliderStride.thumbTintList = ThemeManager.sliderColors(palette)

        switchOverlay.isChecked = prefs.getBoolean("overlay", false) && Settings.canDrawOverlays(this)
        switchOverlay.setOnCheckedChangeListener { _, checked ->
            if (suppressOverlay) return@setOnCheckedChangeListener
            prefs.edit().putBoolean("overlay", checked).apply()
            if (checked && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, R.string.overlay_need_permission, Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + packageName)))
                suppressOverlay = true
                switchOverlay.isChecked = false
                suppressOverlay = false
            } else if (running) {
                sendCommand(if (checked) LocationMockService.ACTION_SHOW_OVERLAY
                    else LocationMockService.ACTION_HIDE_OVERLAY)
            }
        }

        switchFollow.setOnCheckedChangeListener { _, checked ->
            if (checked) Toast.makeText(this, R.string.gait_follow_on, Toast.LENGTH_SHORT).show()
        }

        btnStart.setOnClickListener { startRun() }
        btnPause.setOnClickListener {
            if (paused) sendCommand(LocationMockService.ACTION_RESUME)
            else sendCommand(LocationMockService.ACTION_PAUSE)
        }
        btnStop.setOnClickListener { sendCommand(LocationMockService.ACTION_STOP) }
        btnRecenter.setOnClickListener {
            sendCommand(LocationMockService.ACTION_RESET)
            map.controller.setCenter(selfMarker.position)
        }
        findViewById<View>(R.id.btn_back_run).setOnClickListener { finish() }

        applyState(LocationMockService.STATE_IDLE)
    }

    private fun toGcj(lat: Double, lon: Double): GeoPoint {
        val g = CoordTransform.wgs2gcj(lat, lon)
        return GeoPoint(g[0], g[1])
    }

    private fun setupMap() {
        map.setTileSource(AMapTileSource())
        map.setMultiTouchControls(true)
        val line = Polyline(map).apply {
            outlinePaint.color = palette.primary
            outlinePaint.strokeWidth = 9f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
            setPoints(route.points.map { toGcj(it.lat, it.lon) })
        }
        map.overlays.add(line)
        selfMarker = Marker(map).apply {
            position = toGcj(route.start.lat, route.start.lon)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon = ContextCompat.getDrawable(this@RunActivity, R.drawable.ic_map_pin)
        }
        map.overlays.add(selfMarker)
        map.controller.setZoom(17.0)
        map.controller.setCenter(toGcj(route.start.lat, route.start.lon))
    }

    private fun setupPresets() {
        val container = findViewById<LinearLayout>(R.id.preset_container)
        for (preset in CadenceEngine.PRESETS) {
            val chip = Chip(this)
            chip.text = preset.label
            chip.isCheckable = true
            chip.isChecked = false
            chip.chipBackgroundColor = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.primary, palette.container)
            )
            chip.setTextColor(ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.onPrimary, palette.onContainer)
            ))
            chip.chipStrokeColor = ColorStateList.valueOf(palette.primary)
            chip.chipStrokeWidth = dp(1).toFloat()
            chip.setOnClickListener {
                sliderCadence.value = preset.cadence.toFloat()
                sliderStride.value = preset.stride.toFloat()
                updateCadenceLabels()
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.marginEnd = dp(8)
            chip.layoutParams = lp
            container.addView(chip)
        }
    }

    private fun updateCadenceLabels() {
        val cad = sliderCadence.value
        val stride = sliderStride.value
        tvCadenceVal.text = String.format(Locale.US, "%.0f 步/分", cad)
        tvStrideVal.text = String.format(Locale.US, "%.2f m", stride)
        val v = cad / 60.0 * stride
        tvEstSpeed.text = String.format(Locale.US, "估算速度 %.2f m/s（%.1f km/h）", v, v * 3.6)
    }

    private fun startRun() {
        val overlay = switchOverlay.isChecked && Settings.canDrawOverlays(this)
        val i = Intent(this, LocationMockService::class.java).apply {
            action = LocationMockService.ACTION_START
            putRoute(route)
            putExtra(LocationMockService.EXTRA_CADENCE, sliderCadence.value.toDouble())
            putExtra(LocationMockService.EXTRA_STRIDE, sliderStride.value.toDouble())
            putExtra(LocationMockService.EXTRA_ALTITUDE, etAltitude.text.toString().toDoubleOrNull() ?: 0.0)
            putExtra(LocationMockService.EXTRA_OVERLAY, overlay)
        }
        ContextCompat.startForegroundService(this, i)
        lastSentCadence = 0.0
    }

    private fun sendCommand(action: String) {
        startService(Intent(this, LocationMockService::class.java).setAction(action))
    }

    private fun applyState(state: String) {
        when (state) {
            LocationMockService.STATE_RUNNING -> {
                paused = false
                running = true
                tvStatus.text = getString(R.string.run_running)
                btnStart.isEnabled = false
                btnPause.isEnabled = true
                btnPause.text = getString(R.string.btn_pause_run)
                btnStop.isEnabled = true
                btnRecenter.isEnabled = true
            }
            LocationMockService.STATE_PAUSED -> {
                paused = true
                running = true
                tvStatus.text = getString(R.string.run_paused)
                btnStart.isEnabled = false
                btnPause.isEnabled = true
                btnPause.text = getString(R.string.btn_resume_run)
                btnStop.isEnabled = true
                btnRecenter.isEnabled = true
            }
            LocationMockService.STATE_FINISHED -> {
                paused = false
                running = false
                tvStatus.text = getString(R.string.run_finished)
                btnStart.isEnabled = true
                btnPause.isEnabled = false
                btnPause.text = getString(R.string.btn_pause_run)
                btnStop.isEnabled = false
                btnRecenter.isEnabled = true
            }
            else -> {
                paused = false
                running = false
                tvStatus.text = getString(R.string.run_idle)
                btnStart.isEnabled = true
                btnPause.isEnabled = false
                btnPause.text = getString(R.string.btn_pause_run)
                btnStop.isEnabled = false
                btnRecenter.isEnabled = false
            }
        }
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v).toInt()

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            statusReceiver,
            IntentFilter(LocationMockService.ACTION_STATUS),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        sensors.start()
        main.post(sensorTick)
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(statusReceiver)
        sensors.stop()
        main.removeCallbacks(sensorTick)
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        if (prefs.getBoolean("overlay", false) && Settings.canDrawOverlays(this) && !switchOverlay.isChecked) {
            suppressOverlay = true
            switchOverlay.isChecked = true
            suppressOverlay = false
            if (running) sendCommand(LocationMockService.ACTION_SHOW_OVERLAY)
        }
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
    }
}
