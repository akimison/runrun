package com.langqi.fakegps

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial

class SettingsActivity : AppCompatActivity() {

    private val rootPrefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var suppressRoot = false

    private lateinit var switchRoot: SwitchMaterial
    private lateinit var tvRootStatus: TextView
    private lateinit var paletteContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        ThemeManager.applyWindow(this)

        switchRoot = findViewById(R.id.switch_root)
        tvRootStatus = findViewById(R.id.tv_root_status)
        paletteContainer = findViewById(R.id.palette_container)

        findViewById<View>(R.id.btn_back_settings).setOnClickListener { finish() }
        bindRootSwitch()
        buildPalette()
    }

    private fun bindRootSwitch() {
        suppressRoot = true
        switchRoot.isChecked = rootPrefs.getBoolean("root_enabled", false)
        suppressRoot = false
        updateRootStatus()
        switchRoot.setOnCheckedChangeListener { _, checked ->
            if (suppressRoot) return@setOnCheckedChangeListener
            if (!checked) {
                rootPrefs.edit().putBoolean("root_enabled", false).apply()
                RootManager.clearSystemSensorMode()
                updateRootStatus()
                return@setOnCheckedChangeListener
            }
            switchRoot.isEnabled = false
            tvRootStatus.text = getString(R.string.settings_root_checking)
            Thread {
                val root = RootManager.hasRoot()
                val applied = if (root) RootManager.applySystemSensorMode(this) else 0
                runOnUiThread {
                    switchRoot.isEnabled = true
                    if (root && applied > 0) {
                        rootPrefs.edit().putBoolean("root_enabled", true).apply()
                        suppressRoot = true
                        switchRoot.isChecked = true
                        suppressRoot = false
                        updateRootStatus()
                        Toast.makeText(this, getString(R.string.settings_root_on), Toast.LENGTH_LONG).show()
                    } else {
                        rootPrefs.edit().putBoolean("root_enabled", false).apply()
                        suppressRoot = true
                        switchRoot.isChecked = false
                        suppressRoot = false
                        updateRootStatus()
                        Toast.makeText(this, getString(R.string.settings_root_denied), Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }

    private fun updateRootStatus() {
        val on = rootPrefs.getBoolean("root_enabled", false)
        tvRootStatus.text = getString(if (on) R.string.settings_root_on else R.string.settings_root_off)
    }

    private fun buildPalette() {
        paletteContainer.removeAllViews()
        val current = ThemeManager.currentId(this)
        ThemeManager.palettes.chunked(3).forEach { rowPalettes ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }
            for (p in rowPalettes) row.addView(swatchItem(p, p.id == current))
            paletteContainer.addView(row)
        }
    }

    private fun swatchItem(p: ThemeManager.Palette, selected: Boolean): View {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val circle = View(this)
        val size = dp(46)
        circle.layoutParams = LinearLayout.LayoutParams(size, size)
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.OVAL
            setColor(p.primary)
        }
        if (selected) shape.setStroke(dp(3), p.dark)
        circle.background = shape
        circle.contentDescription = p.label
        circle.setOnClickListener {
            ThemeManager.select(this, p.id)
            recreate()
        }
        val label = TextView(this).apply {
            text = p.label
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(getColor(R.color.ink_soft))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        item.addView(circle)
        item.addView(label)
        return item
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()
}
