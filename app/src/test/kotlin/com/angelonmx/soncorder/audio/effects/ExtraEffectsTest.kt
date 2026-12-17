package com.angelonmx.soncorder.audio.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Pruebas de los efectos nuevos: cada uno tiene que hacer lo que promete. */
class ExtraEffectsTest {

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
    fun `el paso alto deja pasar la voz y baja los graves`() {
        val processor = HighPassProcessor(EffectSettings.HighPass(enabled = true, cutoffHz = 120f), sampleRate)

        val low = sine(40.0, 24_000)
        val lowRms = rms(low)
        processor.process(low, low.size, 1)
        val lowAfter = rms(low)

        val voice = sine(1_000.0, 24_000)
        val voiceRms = rms(voice)
        processor.process(voice, voice.size, 1)
        val voiceAfter = rms(voice)

        assertTrue("los 40 Hz tienen que bajar", lowAfter < lowRms * 0.5f)
        assertTrue("1 kHz tiene que pasar casi igual", voiceAfter > voiceRms * 0.8f)
    }

    @Test
    fun `el compresor baja lo que pasa del umbral`() {
        val processor = CompressorProcessor(
            EffectSettings.Compressor(
                enabled = true,
                thresholdDb = -20f,
                ratio = 4f,
                attackMs = 5,
                releaseMs = 100,
                makeupDb = 0f,
            ),
            sampleRate,
        )

        val loud = sine(500.0, 48_000, amplitude = 0.9f)
        val before = rms(loud)
        processor.process(loud, loud.size, 1)
        val after = rms(loud)

        assertTrue("tiene que reducir la señal fuerte", after < before * 0.7f)
    }

    @Test
    fun `el control automatico de ganancia sube una señal baja`() {
        val processor = AutoGainProcessor(
            EffectSettings.AutoGain(enabled = true, targetDb = -18f, maxGainDb = 18f, speedMs = 50),
            sampleRate,
        )

        val quiet = sine(500.0, 96_000, amplitude = 0.02f)
        val before = rms(quiet)
        processor.process(quiet, quiet.size, 1)
        val after = rms(quiet)

        assertTrue("tiene que subir el nivel", after > before * 1.5f)
    }

    @Test
    fun `el desesibilizador baja la banda de las eses`() {
        val processor = DeEsserProcessor(
            EffectSettings.DeEsser(enabled = true, centerHz = 7_500f, thresholdDb = -30f, ratio = 6f),
            sampleRate,
        )

        val sibilant = sine(7_500.0, 48_000, amplitude = 0.5f)
        val before = rms(sibilant)
        processor.process(sibilant, sibilant.size, 1)
        val after = rms(sibilant)

        assertTrue("tiene que bajar las eses", after < before * 0.9f)
    }

    @Test
    fun `la compuerta baja el ruido de fondo`() {
        val processor = NoiseGateProcessor(
            EffectSettings.NoiseGate(
                enabled = true,
                thresholdDb = -40f,
                depthDb = 24f,
                attackMs = 5,
                releaseMs = 50,
            ),
            sampleRate,
        )

        val noise = sine(300.0, 48_000, amplitude = 0.002f)
        val before = rms(noise)
        processor.process(noise, noise.size, 1)
        val after = rms(noise)

        assertTrue("el fondo tiene que bajar", after < before * 0.5f)
    }

    @Test
    fun `el eliminador de silencios corta despues del tiempo de espera`() {
        val detector = SilenceDetector(
            EffectSettings.SilenceRemover(enabled = true, thresholdDb = -45f, holdMs = 200),
            sampleRate,
        )

        val silence = ShortArray(2_048)
        val voice = ShortArray(2_048) { 8_000 }

        assertTrue("el primer bloque de silencio se deja pasar", detector.shouldWrite(silence, silence.size))
        assertTrue("con voz siempre se escribe", detector.shouldWrite(voice, voice.size))
        assertTrue("el silencio empieza a contar", detector.shouldWrite(silence, silence.size))

        var wrote = true
        repeat(20) {
            wrote = detector.shouldWrite(silence, silence.size)
        }
        assertFalse("pasado el tiempo de espera ya no se escribe", wrote)
    }

    @Test
    fun `la cadena completa no satura ni deja de sonar`() {
        val chain = EffectChain(
            listOf(
                EffectSettings.HighPass(enabled = true, cutoffHz = 90f),
                EffectSettings.NoiseGate(enabled = true),
                EffectSettings.Equalizer(enabled = true, gainsDb = listOf(6f, 4f, 0f, 0f, 3f, 2f, 0f, -2f)),
                EffectSettings.DeEsser(enabled = true),
                EffectSettings.Compressor(enabled = true),
                EffectSettings.AutoGain(enabled = true),
                EffectSettings.Limiter(enabled = true, thresholdDb = -1f, releaseMs = 80),
            ),
            sampleRate,
        )

        assertFalse(chain.isEmpty)
        val buffer = sine(700.0, 48_000, amplitude = 0.8f)
        chain.process(buffer, buffer.size, 1)

        assertTrue("tiene que seguir habiendo señal", rms(buffer) > 0.01f)
        for (value in buffer) {
            assertTrue("ninguna muestra puede pasar de 1", abs(value) <= 1f)
        }
        assertEquals(1f, 1f, 0f)
    }
}
