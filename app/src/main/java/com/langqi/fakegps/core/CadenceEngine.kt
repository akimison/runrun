package com.langqi.fakegps.core

import java.util.Random
import kotlin.math.sin

/** 单步输出：运动学 + 当前步态信号。 */
data class StepSample(
    val speed: Double,
    val cadence: Double,
    val stride: Double,
    val steps: Double,
    val accelG: Double,
    val gyroDps: Double,
    val event: String
)

/**
 * 人类步频模型：速度由"步频 × 步幅"推导，叠加缓慢漂移（热身/疲劳）、
 * 随机步态状态与逐样本高斯抖动；六轴数据由 [GaitSimulator] 按相位生成。
 */
class CadenceEngine(
    baseCadence: Double,
    baseStride: Double,
    private val variability: Double = 0.045
) {
    private val rng = Random()
    private val gait = GaitSimulator()
    private var elapsed = 0.0

    var baseCadence: Double = baseCadence
        private set
    var baseStride: Double = baseStride
        private set

    val currentSpeed: Double get() = lastSpeed
    private var lastSpeed = 0.0

    /** 运行中跟随手机实测步频时更新基准步频，不打断已跑里程。 */
    fun setBaseCadence(value: Double) {
        baseCadence = value.coerceIn(50.0, 240.0)
    }

    fun step(dt: Double): StepSample {
        elapsed += dt
        val drift = 1.0 + 0.05 * sin(2.0 * Math.PI * elapsed / 150.0)
        val cadence = (baseCadence * drift * gait.cadenceScale *
            (1.0 + rng.nextGaussian() * variability)).coerceIn(50.0, 240.0)
        val stride = (baseStride * gait.strideScale *
            (1.0 + rng.nextGaussian() * 0.02)).coerceIn(0.35, 2.2)
        val steps = gait.advance(dt, cadence)
        val speed = cadence / 60.0 * stride
        lastSpeed = speed
        return StepSample(speed, cadence, stride, steps, gait.accelG, gait.gyroDps, gait.event)
    }

    fun reset() {
        elapsed = 0.0
        lastSpeed = 0.0
    }

    companion object {
        data class Preset(val label: String, val cadence: Double, val stride: Double) {
            val approxSpeed: Double get() = cadence / 60.0 * stride
        }

        val PRESETS = listOf(
            Preset("走路", 112.0, 0.72),
            Preset("快走", 126.0, 0.82),
            Preset("慢跑", 150.0, 1.02),
            Preset("跑步", 170.0, 1.18),
            Preset("冲刺", 188.0, 1.38)
        )
    }
}
