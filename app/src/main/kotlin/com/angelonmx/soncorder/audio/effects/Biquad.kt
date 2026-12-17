package com.angelonmx.soncorder.audio.effects

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Filtro biquad de pico (RBJ Audio EQ Cookbook), el mismo tipo de banda que
 * usa cualquier ecualizador grafico. Un estado por canal.
 */
class PeakingBiquad(
    private val sampleRate: Int,
    private val centerHz: Float,
    private val gainDb: Float,
    private val q: Float = 1.0f,
) {

    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    init {
        recalculate(gainDb)
    }

    fun recalculate(newGainDb: Float) {
        val a = 10f.pow(newGainDb / 40f)
        val w0 = 2.0 * PI * (centerHz.toDouble() / sampleRate.toDouble())
        val alpha = sin(w0) / (2.0 * q.toDouble())
        val cosW0 = cos(w0)

        val a0 = 1.0 + alpha / a
        b0 = ((1.0 + alpha * a) / a0).toFloat()
        b1 = ((-2.0 * cosW0) / a0).toFloat()
        b2 = ((1.0 - alpha * a) / a0).toFloat()
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha / a) / a0).toFloat()
    }

    fun reset() {
        x1 = 0f; x2 = 0f; y1 = 0f; y2 = 0f
    }

    fun process(input: Float): Float {
        val output = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = input
        y2 = y1
        y1 = output
        return output
    }
}
