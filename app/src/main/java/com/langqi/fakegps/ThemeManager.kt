package com.langqi.fakegps

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.android.material.button.MaterialButton

/**
 * 主题：只换强调色，不改变布局和信息层级。
 * 颜色存 SharedPreferences，Activity 重建后全量生效。
 */
object ThemeManager {

    const val PREFS = "ui"
    const val KEY = "accent"

    data class Palette(
        val id: String,
        val label: String,
        val primary: Int,
        val dark: Int,
        val light: Int,
        val secondary: Int,
        val container: Int,
        val onContainer: Int,
        val onPrimary: Int,
        val heroStart: Int,
        val heroEnd: Int
    )

    val palettes = listOf(
        Palette("blue", "蓝色", c("#2563EB"), c("#1D4ED8"), c("#60A5FA"), c("#0EA5E9"), c("#DBE7FF"), c("#0B2A6B"), c("#FFFFFF"), c("#1D4ED8"), c("#0EA5E9")),
        Palette("teal", "青绿色", c("#0F9D8A"), c("#0B7A6C"), c("#5EEAD4"), c("#14B8A6"), c("#CCFBF1"), c("#134E4A"), c("#FFFFFF"), c("#0B7A6C"), c("#14B8A6")),
        Palette("sky", "天蓝色", c("#0EA5E9"), c("#0284C7"), c("#7DD3FC"), c("#38BDF8"), c("#E0F2FE"), c("#0C4A6E"), c("#FFFFFF"), c("#0284C7"), c("#38BDF8")),
        Palette("yellow", "亮黄色", c("#EAB308"), c("#A16207"), c("#FDE047"), c("#FACC15"), c("#FEF9C3"), c("#713F12"), c("#3A2A00"), c("#CA8A04"), c("#FACC15")),
        Palette("purple", "浅紫色", c("#8B5CF6"), c("#6D28D9"), c("#C4B5FD"), c("#A78BFA"), c("#EDE9FE"), c("#4C1D95"), c("#FFFFFF"), c("#7C3AED"), c("#A78BFA")),
        Palette("orange", "橘红色", c("#F97316"), c("#C2410C"), c("#FDBA74"), c("#FB923C"), c("#FFEDD5"), c("#7C2D12"), c("#FFFFFF"), c("#EA580C"), c("#FB923C"))
    )

    fun current(context: Context): Palette {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "blue")
        return palettes.firstOrNull { it.id == id } ?: palettes[0]
    }

    fun currentId(context: Context): String = current(context).id

    fun select(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, id).apply()
    }

    fun applyWindow(activity: AppCompatActivity) {
        val p = current(activity)
        activity.window.statusBarColor = p.dark
        activity.window.navigationBarColor = Color.WHITE
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = true
        applyTags(activity.findViewById(android.R.id.content), p)
    }

    fun heroDrawable(p: Palette): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(p.heroStart, p.heroEnd)
        ).apply { cornerRadius = 0f }

    fun sliderColors(p: Palette): ColorStateList = ColorStateList.valueOf(p.primary)

    private fun applyTags(v: View, p: Palette) {
        when (v.tag as? String) {
            "accent" -> if (v is MaterialButton) {
                v.backgroundTintList = ColorStateList.valueOf(p.primary)
                v.setTextColor(p.onPrimary)
                v.iconTint = ColorStateList.valueOf(p.onPrimary)
            }
            "accentText" -> if (v is TextView) v.setTextColor(p.dark)
            "accentSoft" -> if (v is TextView) {
                v.backgroundTintList = ColorStateList.valueOf(p.container)
                v.setTextColor(p.onContainer)
            }
            "accentIcon" -> if (v is ImageView) {
                v.imageTintList = ColorStateList.valueOf(p.dark)
            }
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) applyTags(v.getChildAt(i), p)
        }
    }

    private fun c(hex: String): Int = Color.parseColor(hex)
}
