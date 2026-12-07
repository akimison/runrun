package com.langqi.fakegps

import android.app.Application
import org.osmdroid.config.Configuration
import java.io.File

/**
 * 进程启动时初始化 osmdroid：把瓦片缓存放到应用私有目录，
 * 无需外部存储写权限即可缓存/离线加载地图。
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("osmdroid", MODE_PRIVATE)
        val config = Configuration.getInstance()
        config.load(this, prefs)
        config.userAgentValue = packageName
        val base = File(cacheDir, "osmdroid")
        config.osmdroidBasePath = base
        config.osmdroidTileCache = File(base, "tiles")
    }
}
