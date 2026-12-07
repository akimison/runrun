package com.langqi.fakegps.core

import java.util.Random

/**
 * 拟人步态信号发生器。
 *
 * 跑步时脚掌落地会在垂直方向产生明显的冲击尖峰，身体同时有左右摆动与
 * 轻微扭转。这里用步态相位驱动一组加速度/角速度公式，并在随机时刻切换
 * 冲击强度、步频系数与侧向偏移，模拟真实跑者配速和动作的自然变化。
 *
 * 注意：这些数据用于本应用的步态相位与状态展示；Android 不允许普通应用
 * 向系统传感器注入事件（那需要 root/Xposed），所以不会伪造其他应用的读数。
 */
class GaitSimulator(seed: Long = System.nanoTime()) {

    private val rng = Random(seed)
    private var phase = 0.0
    private var eventLeft = 0.0
    private var noisePhase = rng.nextDouble() * Math.PI * 2.0

    /** 随机状态：整体冲击强度系数。 */
    var ampScale = 1.0
        private set

    /** 随机状态：步频系数。 */
    var cadenceScale = 1.0
        private set

    /** 随机状态：步幅系数。 */
    var strideScale = 1.0
        private set

    private var sideBias = 0.0

    var accelX = 0.0
        private set
    var accelY = 0.0
        private set
    var accelZ = 9.81
        private set
    var gyroX = 0.0
        private set
    var gyroY = 0.0
        private set
    var gyroZ = 0.0
        private set

    /** 当前随机状态的一句话描述，给界面显示。 */
    var event = "稳定巡航"
        private set

    val accelG: Double get() = Math.sqrt(accelX * accelX + accelY * accelY + accelZ * accelZ) / 9.81
    val gyroDps: Double get() = Math.sqrt(gyroX * gyroX + gyroY * gyroY + gyroZ * gyroZ) * 180.0 / Math.PI

    init {
        rollEvent()
        eventLeft = 2.0 + rng.nextDouble() * 4.0
    }

    /** 推进 dt 秒，cadence 为当前步频（步/分），返回这段时间新增的步数。 */
    fun advance(dt: Double, cadence: Double): Double {
        if (eventLeft <= 0.0) rollEvent()
        eventLeft -= dt
        val steps = cadence / 60.0 * dt
        phase += steps
        if (phase >= 1.0) phase -= Math.floor(phase)
        sample()
        return steps
    }

    /** 每 4–14 秒切换一次随机状态，让配速与动作不会机械地一成不变。 */
    private fun rollEvent() {
        ampScale = 0.85 + rng.nextDouble() * 0.35
        cadenceScale = 0.96 + rng.nextDouble() * 0.08
        strideScale = 0.97 + rng.nextDouble() * 0.06
        sideBias = (rng.nextDouble() - 0.5) * 0.9
        val roll = rng.nextDouble()
        event = when {
            roll < 0.22 -> "轻微提速"
            roll < 0.44 -> "重心下沉"
            roll < 0.62 -> "步幅放开"
            roll < 0.80 -> "侧向修正"
            roll < 0.92 -> "呼吸调整"
            else -> "稳定巡航"
        }
        eventLeft = 4.0 + rng.nextDouble() * 10.0
    }

    /** 按当前相位计算六轴信号。加速度单位 m/s²（含重力），角速度单位 rad/s。 */
    private fun sample() {
        val p = phase
        val impact = Math.exp(-(p - 0.06) * (p - 0.06) / (2.0 * 0.035 * 0.035))
        val swing = 0.5 + 0.5 * Math.cos(2.0 * Math.PI * p)
        val n1 = rng.nextGaussian() * 0.35
        val n2 = rng.nextGaussian() * 0.35
        val n3 = rng.nextGaussian() * 0.35

        accelX = ampScale * 2.6 * Math.sin(2.0 * Math.PI * p + 0.5) + sideBias + n1 * 0.4
        accelY = ampScale * 1.5 * Math.cos(2.0 * Math.PI * p) + n2 * 0.3
        accelZ = 9.81 + ampScale * (16.0 * impact + 3.2 * swing) + n3 * 0.6

        gyroX = ampScale * 0.62 * Math.sin(2.0 * Math.PI * p + 0.2)
        gyroY = ampScale * 0.28 * Math.cos(2.0 * Math.PI * p + 0.4)
        gyroZ = ampScale * 0.18 * Math.sin(Math.PI * p + noisePhase) + sideBias * 0.2
    }
}
