package com.angelonmx.soncorder.audio.effects

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Filtro biquad paso alto de segundo orden (RBJ Audio EQ Cookbook).
 * Quita el retumbe y el ruido de baja frecuencia sin tocar la voz.
 */
class HighPassBiquad(
    private val sampleRate: Int,
    private val cutoffHz: Float,
    private val q: Float = 0.707f,
) {

    private val b0: Float
    private val b1: Float
    private val b2: Float
    private val a1: Float
    private val a2: Float

    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    init {
        val w0 = 2.0 * PI * (cutoffHz.toDouble() / sampleRate.toDouble())
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.toDouble())
        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosW0) / 2.0 / a0).toFloat()
        b1 = (-(1.0 + cosW0) / a0).toFloat()
        b2 = ((1.0 + cosW0) / 2.0 / a0).toFloat()
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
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
