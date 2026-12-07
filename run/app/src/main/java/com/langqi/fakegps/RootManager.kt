package com.langqi.fakegps

import android.content.Context
import java.util.concurrent.TimeUnit

/**
 * root 增强：先确认 su 可用，再执行系统级模拟位置/传感器相关设置。
 * 没有 root 时这里不会执行任何命令。
 */
object RootManager {

    fun hasRoot(): Boolean {
        val process = try {
            ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        } catch (e: Exception) {
            return false
        }
        return try {
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                process.destroy()
                return false
            }
            val out = process.inputStream.bufferedReader().readText()
            out.contains("uid=0")
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 通过 root 调整系统层设置：授予安全设置权限、允许本应用模拟位置、
     * 打开系统模拟位置开关，并写入传感器调试标记。
     * 返回实际成功的命令数，便于设置页如实显示。
     */
    fun applySystemSensorMode(context: Context): Int {
        val pkg = context.packageName
        val commands = listOf(
            "pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS",
            "appops set " + pkg + " android:mock_location allow",
            "settings put secure mock_location 1",
            "setprop debug.sensors.mock 1",
            "cmd sensor_privacy set-toggles 0"
        )
        var ok = 0
        for (cmd in commands) {
            if (runSu(cmd)) ok++
        }
        return ok
    }

    fun clearSystemSensorMode() {
        runSu("setprop debug.sensors.mock 0")
    }

    private fun runSu(command: String): Boolean {
        val process = try {
            ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return false
        }
        return try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroy()
                return false
            }
            process.exitValue() == 0
        } catch (e: Exception) {
            false
        }
    }
}
