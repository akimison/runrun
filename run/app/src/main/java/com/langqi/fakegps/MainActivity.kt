package com.langqi.fakegps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var permissionStatus: TextView
    private lateinit var btnGrant: MaterialButton
    private lateinit var hero: FrameLayout
    private lateinit var heroTitle: TextView
    private lateinit var heroDesc: TextView
    private var pending: (() -> Unit)? = null
    private var appliedTheme: String? = null

    private val requestPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshPermissionUi()
            if (hasLocation()) pending?.invoke()
            pending = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        hero = findViewById(R.id.hero)
        heroTitle = findViewById(R.id.home_title)
        heroDesc = findViewById(R.id.home_desc)
        permissionStatus = findViewById(R.id.permission_status)
        btnGrant = findViewById(R.id.btn_grant)

        ThemeManager.applyWindow(this)
        val p = ThemeManager.current(this)
        hero.background = ThemeManager.heroDrawable(p)
        val heroText = if (p.id == "yellow") p.onContainer else Color.WHITE
        heroTitle.setTextColor(heroText)
        heroDesc.setTextColor(heroText)
        findViewById<ImageView>(R.id.btn_settings).imageTintList = ColorStateList.valueOf(heroText)
        appliedTheme = p.id

        bindStep(R.id.step1, getString(R.string.prep_step1))
        bindStep(R.id.step2, getString(R.string.prep_step2))
        bindStep(R.id.step3, getString(R.string.prep_step3))

        findViewById<View>(R.id.btn_plan_route).setOnClickListener {
            withPermission { startActivity(Intent(this, RouteMapActivity::class.java)) }
        }
        findViewById<View>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        btnGrant.setOnClickListener { requestPermissions() }

        refreshPermissionUi()
    }

    private fun bindStep(id: Int, text: String) {
        findViewById<View>(id).findViewById<TextView>(R.id.prep_text).text = text
    }

    private fun withPermission(action: () -> Unit) {
        if (hasLocation()) action() else {
            pending = action
            requestPermissions()
        }
    }

    private fun hasLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        requestPerms.launch(perms.toTypedArray())
    }

    private fun refreshPermissionUi() {
        if (hasLocation()) {
            permissionStatus.text = getString(R.string.perm_granted)
            btnGrant.visibility = View.GONE
        } else {
            permissionStatus.text = getString(R.string.perm_need)
            btnGrant.visibility = View.VISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != ThemeManager.currentId(this)) recreate()
    }
}
