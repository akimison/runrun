package com.langqi.fakegps

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.langqi.fakegps.core.Format

/**
 * 悬浮窗：后台运行时也能看到里程/用时/配速，并可直接暂停、结束。
 * 视图由前台服务持有，随服务生命周期创建与销毁。
 */
class OverlayController(private val service: LocationMockService) {

    private val main = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var windowManager: WindowManager? = null

    private var tvState: TextView? = null
    private var tvDistance: TextView? = null
    private var tvPace: TextView? = null
    private var tvTime: TextView? = null
    private var tvPause: TextView? = null

    fun show(): Boolean {
        if (root != null) return true
        if (!Settings.canDrawOverlays(service)) return false

        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(service).inflate(R.layout.overlay_window, null)
        val lp = WindowManager.LayoutParams(
            service.dp(238),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = service.dp(16)
        lp.y = service.dp(80)

        tvState = view.findViewById(R.id.ov_state)
        tvDistance = view.findViewById(R.id.ov_distance)
        tvPace = view.findViewById(R.id.ov_pace)
        tvTime = view.findViewById(R.id.ov_time)
        tvPause = view.findViewById(R.id.ov_pause)

        val p = ThemeManager.current(service)
        tvDistance?.setTextColor(p.dark)
        tvState?.setTextColor(p.dark)
        tvPause?.backgroundTintList = ColorStateList.valueOf(p.container)
        tvPause?.setTextColor(p.onContainer)

        view.findViewById<View>(R.id.ov_pause).setOnClickListener { service.overlayTogglePause() }
        view.findViewById<View>(R.id.ov_stop).setOnClickListener { service.overlayStop() }
        view.findViewById<View>(R.id.ov_close).setOnClickListener { hide() }

        val drag = view.findViewById<View>(R.id.ov_drag)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        drag.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (event.rawX - downX).toInt()
                    lp.y = startY + (event.rawY - downY).toInt()
                    wm.updateViewLayout(view, lp)
                    true
                }
                else -> false
            }
        }

        wm.addView(view, lp)
        root = view
        windowManager = wm
        return true
    }

    fun hide() {
        val view = root ?: return
        val wm = windowManager ?: return
        wm.removeView(view)
        root = null
        windowManager = null
    }

    fun update(distance: Double, elapsedMs: Long, speed: Double, paused: Boolean) {
        main.post {
            tvState?.text = if (paused) "已暂停" else "运行中"
            tvDistance?.text = Format.distance(distance)
            tvPace?.text = "配速 " + Format.pace(speed)
            tvTime?.text = "用时 " + Format.duration(elapsedMs)
            tvPause?.text = if (paused) "继续" else "暂停"
        }
    }
}
