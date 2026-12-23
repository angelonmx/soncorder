package com.angelonmx.soncorder.audio.effects

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Procesa audio en punto flotante (rango -1..1), en bloques intercalados
 * por canal. El mismo procesador se usa en vivo (ruta PCM/WAV) y al
 * terminar de grabar (formatos comprimidos).
 */
interface AudioProcessor {
    /** Procesa [frames] muestras por canal, en sitio. */
    fun process(buffer: FloatArray, frames: Int, channels: Int)
}

/** Ecualizador en cascada: una banda de pico por frecuencia. */
class EqualizerProcessor(
    private val settings: EffectSettings.Equalizer,
    sampleRate: Int,
) : AudioProcessor {

    private val preampLinear: Float = 10f.pow(settings.preampDb / 20f)

    // un juego de filtros por canal
    private val bandsPerChannel: List<List<PeakingBiquad>> = run {
        val gains = settings.sanitized().gainsDb
        List(CHANNELS) {
            EffectSettings.Equalizer.BANDS_HZ.mapIndexed { bandIndex, frequency ->
                PeakingBiquad(
                    sampleRate = sampleRate,
                    centerHz = frequency,
                    gainDb = gains.getOrElse(bandIndex) { 0f },
                )
            }
        }
    }

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        val usedChannels = channels.coerceIn(1, CHANNELS)
        for (frame in 0 until frames) {
            val base = frame * channels
            for (channel in 0 until usedChannels) {
                var sample = buffer[base + channel] * preampLinear
                val chain = bandsPerChannel[channel]
                for (band in chain) {
                    sample = band.process(sample)
                }
                buffer[base + channel] = sample.coerceIn(-1f, 1f)
            }
        }
    }

    private companion object {
        const val CHANNELS = 2
    }
}

/** Limitador de picos con ataque inmediato y liberacion progresiva. */
class LimiterProcessor(
    private val settings: EffectSettings.Limiter,
    sampleRate: Int,
) : AudioProcessor {

    private val thresholdLinear: Float = 10f.pow(settings.sanitized().thresholdDb / 20f)

    private val releaseCoefficient: Float =
        1f - exp(-1f / (settings.sanitized().releaseMs / 1000f * sampleRate))

    private var currentGain = 1f

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        for (frame in 0 until frames) {
            val base = frame * channels

            var peak = 0f
            for (channel in 0 until channels) {
                val value = abs(buffer[base + channel])
                if (value > peak) peak = value
            }

            val targetGain = if (peak > thresholdLinear) thresholdLinear / peak else 1f

            if (targetGain < currentGain) {
                currentGain = targetGain // ataque inmediato
            } else {
                currentGain += (1f - currentGain) * releaseCoefficient
                if (currentGain > 1f) currentGain = 1f
            }

            for (channel in 0 until channels) {
                buffer[base + channel] = (buffer[base + channel] * currentGain).coerceIn(-1f, 1f)
            }
        }
    }
}

/**
 * Cadena de efectos de un perfil, en orden fijo: primero ecualizador y
 * despues limitador (asi el limitador atrapa lo que el ecualizador suba).
 */
class EffectChain(
    effects: List<EffectSettings>,
    sampleRate: Int,
) : AudioProcessor {

    private val processors: List<AudioProcessor> = buildList {
        // El orden importa: primero se limpia (paso alto y ruido), luego se
        // moldea el tono, y al final se controla el nivel y se limitan los picos.
        effects.filterIsInstance<EffectSettings.HighPass>()
            .firstOrNull { it.enabled }
            ?.let { add(HighPassProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.NoiseGate>()
            .firstOrNull { it.enabled }
            ?.let { add(NoiseGateProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.Equalizer>()
            .firstOrNull { it.enabled }
            ?.let { add(EqualizerProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.DeEsser>()
            .firstOrNull { it.enabled }
            ?.let { add(DeEsserProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.Saturation>()
            .firstOrNull { it.enabled }
            ?.let { add(SaturationProcessor(it)) }
        effects.filterIsInstance<EffectSettings.Compressor>()
            .firstOrNull { it.enabled }
            ?.let { add(CompressorProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.VoiceCompressor>()
            .firstOrNull { it.enabled }
            ?.let { add(CompressorProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.AutoGain>()
            .firstOrNull { it.enabled }
            ?.let { add(AutoGainProcessor(it, sampleRate)) }
        effects.filterIsInstance<EffectSettings.Limiter>()
            .firstOrNull { it.enabled }
            ?.let { add(LimiterProcessor(it, sampleRate)) }
    }

    /** Eliminador de silencios del perfil, si esta encendido. */
    val silenceDetector: SilenceDetector? = effects
        .filterIsInstance<EffectSettings.SilenceRemover>()
        .firstOrNull { it.enabled }
        ?.let { SilenceDetector(it, sampleRate) }

    val isEmpty: Boolean get() = processors.isEmpty()

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        for (processor in processors) {
            processor.process(buffer, frames, channels)
        }
    }
}
