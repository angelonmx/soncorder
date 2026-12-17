package com.angelonmx.soncorder.audio.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class EffectChainTest {

    private val sampleRate = 48_000

    private fun sine(frequencyHz: Double, frames: Int, amplitude: Float = 0.5f): FloatArray =
        FloatArray(frames) { index ->
            (amplitude * sin(2.0 * PI * frequencyHz * index / sampleRate)).toFloat()
        }

    private fun rms(buffer: FloatArray): Float {
        var sum = 0.0
        for (value in buffer) sum += value.toDouble() * value
        return kotlin.math.sqrt(sum / buffer.size).toFloat()
    }

    @Test
    fun `equalizer apagado no cambia la senal`() {
        val input = sine(1_000.0, 4_800)
        val chain = EffectChain(EffectSettings.defaults(), sampleRate)
        assertTrue(chain.isEmpty)

        val buffer = input.copyOf()
        chain.process(buffer, buffer.size, 1)
        for (index in input.indices) {
            assertEquals(input[index], buffer[index], 0f)
        }
    }

    @Test
    fun `equalizer con refuerzo sube la banda central`() {
        val gains = EffectSettings.Equalizer.DEFAULT_GAINS.toMutableList()
        gains[3] = 6f // 1 kHz +6 dB
        val eq = EffectSettings.Equalizer(enabled = true, gainsDb = gains)
        val chain = EffectChain(listOf(eq), sampleRate)

        val input = sine(1_000.0, 48_000)
        val buffer = input.copyOf()
        // deja que el filtro se estabilice
        chain.process(buffer, buffer.size, 1)

        val before = rms(input.copyOfRange(24_000, 48_000))
        val after = rms(buffer.copyOfRange(24_000, 48_000))
        val gainDb = 20.0 * kotlin.math.log10((after / before).toDouble())
        assertTrue("ganancia medida: $gainDb dB", gainDb > 3.5 && gainDb < 8.5)
    }

    @Test
    fun `limitador baja los picos que pasan del umbral`() {
        val limiter = EffectSettings.Limiter(enabled = true, thresholdDb = -6f, releaseMs = 50)
        val chain = EffectChain(listOf(limiter), sampleRate)

        val input = sine(440.0, 4_800, amplitude = 0.95f)
        val buffer = input.copyOf()
        chain.process(buffer, buffer.size, 1)

        val peak = buffer.maxOf { abs(it) }
        // umbral -6 dB = 0.5011
        assertTrue("pico despues del limitador: $peak", peak <= 0.52f)
    }

    @Test
    fun `la cadena aplica primero el ecualizador y despues el limitador`() {
        val gains = EffectSettings.Equalizer.DEFAULT_GAINS.toMutableList()
        gains.forEachIndexed { index, _ -> gains[index] = 12f }
        val effects = listOf(
            EffectSettings.Equalizer(enabled = true, gainsDb = gains),
            EffectSettings.Limiter(enabled = true, thresholdDb = -3f, releaseMs = 20),
        )
        val chain = EffectChain(effects, sampleRate)
        assertTrue(!chain.isEmpty)

        val buffer = sine(1_000.0, 24_000, amplitude = 0.4f)
        chain.process(buffer, buffer.size, 1)

        val peak = buffer.maxOf { abs(it) }
        assertTrue("pico: $peak", peak <= 0.71f)
    }

    @Test
    fun `el limitador tambien funciona en estereo`() {
        val limiter = EffectSettings.Limiter(enabled = true, thresholdDb = -6f, releaseMs = 50)
        val chain = EffectChain(listOf(limiter), sampleRate)

        val frames = 2_400
        val buffer = FloatArray(frames * 2) { index ->
            if (index % 2 == 0) 0.9f else -0.95f
        }
        chain.process(buffer, frames, 2)

        val peak = buffer.maxOf { abs(it) }
        assertTrue("pico estereo: $peak", peak <= 0.52f)
    }
}
