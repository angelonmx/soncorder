package com.angelonmx.soncorder.audio.effects

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

/** Filtro paso alto por canal, para quitar el retumbe. */
class HighPassProcessor(
    private val settings: EffectSettings.HighPass,
    sampleRate: Int,
) : AudioProcessor {

    private val filters: List<HighPassBiquad> = List(CHANNELS) {
        HighPassBiquad(sampleRate, settings.sanitized().cutoffHz)
    }

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        val usedChannels = channels.coerceIn(1, CHANNELS)
        for (frame in 0 until frames) {
            val base = frame * channels
            for (channel in 0 until usedChannels) {
                buffer[base + channel] = filters[channel].process(buffer[base + channel])
                    .coerceIn(-1f, 1f)
            }
        }
    }

    private companion object {
        const val CHANNELS = 2
    }
}

/** Compresor de picos con ataque y liberacion suaves y ganancia de compensacion. */
class CompressorProcessor(
    private val settings: EffectSettings.Compressor,
    sampleRate: Int,
) : AudioProcessor {

    /** La segunda etapa de compresion usa el mismo procesador. */
    constructor(
        settings: EffectSettings.VoiceCompressor,
        sampleRate: Int,
    ) : this(
        EffectSettings.Compressor(
            enabled = settings.enabled,
            thresholdDb = settings.thresholdDb,
            ratio = settings.ratio,
            attackMs = settings.attackMs,
            releaseMs = settings.releaseMs,
            makeupDb = settings.makeupDb,
        ),
        sampleRate,
    )

    private val clean = settings.sanitized()
    private val thresholdLinear = 10f.pow(clean.thresholdDb / 20f)
    private val makeupLinear = 10f.pow(clean.makeupDb / 20f)
    private val attackCoefficient = 1f - exp(-1f / (clean.attackMs / 1000f * sampleRate))
    private val releaseCoefficient = 1f - exp(-1f / (clean.releaseMs / 1000f * sampleRate))

    private var envelope = 0f

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        for (frame in 0 until frames) {
            val base = frame * channels

            var peak = 0f
            for (channel in 0 until channels) {
                val value = abs(buffer[base + channel])
                if (value > peak) peak = value
            }

            // sigue el nivel con ataque y liberacion distintos
            val coefficient = if (peak > envelope) attackCoefficient else releaseCoefficient
            envelope += (peak - envelope) * coefficient

            val gain = if (envelope > thresholdLinear && envelope > 0f) {
                val over = envelope / thresholdLinear
                // reduccion segun la proporcion: cuanto pasa del umbral se divide
                val reduced = over.pow(1f / clean.ratio - 1f)
                reduced
            } else {
                1f
            }

            for (channel in 0 until channels) {
                buffer[base + channel] = (buffer[base + channel] * gain * makeupLinear)
                    .coerceIn(-1f, 1f)
            }
        }
    }
}

/** Control automatico de ganancia: sube o baja despacio hasta el nivel objetivo. */
class AutoGainProcessor(
    private val settings: EffectSettings.AutoGain,
    sampleRate: Int,
) : AudioProcessor {

    private val clean = settings.sanitized()
    private val targetLinear = 10f.pow(clean.targetDb / 20f)
    private val maxGainLinear = 10f.pow(clean.maxGainDb / 20f)
    private val speedCoefficient = 1f - exp(-1f / (clean.speedMs / 1000f * sampleRate))

    private var currentGain = 1f

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        for (frame in 0 until frames) {
            val base = frame * channels

            var sum = 0f
            for (channel in 0 until channels) {
                val value = buffer[base + channel]
                sum += value * value
            }
            val level = sqrt(sum / channels)

            if (level > 0.0001f) {
                val wanted = (targetLinear / level).coerceIn(1f / maxGainLinear, maxGainLinear)
                currentGain += (wanted - currentGain) * speedCoefficient
            }

            for (channel in 0 until channels) {
                buffer[base + channel] = (buffer[base + channel] * currentGain).coerceIn(-1f, 1f)
            }
        }
    }
}

/**
 * Desesibilizador: mide la banda de las eses con un paso alto y, cuando pasa
 * del umbral, baja el nivel de ese momento. Se aplica a toda la señal y no solo
 * a la banda: es la forma sencilla y sin artefactos, y se nota poco en la voz
 * porque las eses duran muy poco.
 */
class DeEsserProcessor(
    private val settings: EffectSettings.DeEsser,
    sampleRate: Int,
) : AudioProcessor {

    private val clean = settings.sanitized()
    private val highFilters: List<HighPassBiquad> = List(CHANNELS) {
        HighPassBiquad(sampleRate, clean.centerHz)
    }
    private val thresholdLinear = 10f.pow(clean.thresholdDb / 20f)
    private val releaseCoefficient = 1f - exp(-1f / (0.06f * sampleRate))
    private var envelope = 0f

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        val usedChannels = channels.coerceIn(1, CHANNELS)
        for (frame in 0 until frames) {
            val base = frame * channels
            for (channel in 0 until usedChannels) {
                val sample = buffer[base + channel]
                val high = highFilters[channel].process(sample)
                val level = abs(high)

                if (level > envelope) {
                    envelope = level
                } else {
                    envelope += (level - envelope) * releaseCoefficient
                }

                val gain = if (envelope > thresholdLinear && envelope > 0f) {
                    (envelope / thresholdLinear).pow(1f / clean.ratio - 1f)
                } else {
                    1f
                }

                buffer[base + channel] = (sample * gain).coerceIn(-1f, 1f)
            }
        }
    }

    private companion object {
        const val CHANNELS = 2
    }
}

/** Compuerta suave para el ruido de fondo: atenua cuando no hay voz. */
class NoiseGateProcessor(
    private val settings: EffectSettings.NoiseGate,
    sampleRate: Int,
) : AudioProcessor {

    private val clean = settings.sanitized()
    private val thresholdLinear = 10f.pow(clean.thresholdDb / 20f)
    private val floorGain = 10f.pow(-clean.depthDb / 20f)
    private val attackCoefficient = 1f - exp(-1f / (clean.attackMs / 1000f * sampleRate))
    private val releaseCoefficient = 1f - exp(-1f / (clean.releaseMs / 1000f * sampleRate))

    private var envelope = 0f
    private var gain = 1f

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        for (frame in 0 until frames) {
            val base = frame * channels

            var peak = 0f
            for (channel in 0 until channels) {
                val value = abs(buffer[base + channel])
                if (value > peak) peak = value
            }

            envelope += (peak - envelope) *
                (if (peak > envelope) attackCoefficient else releaseCoefficient)

            val target = if (envelope < thresholdLinear) floorGain else 1f
            gain += (target - gain) *
                (if (target < gain) releaseCoefficient else attackCoefficient)

            for (channel in 0 until channels) {
                buffer[base + channel] = (buffer[base + channel] * gain).coerceIn(-1f, 1f)
            }
        }
    }
}

/**
 * Decide si un bloque de audio tiene voz. Lo usan los grabadores para no
 * escribir los silencios largos cuando el perfil tiene el eliminador activo.
 */
class SilenceDetector(
    private val settings: EffectSettings.SilenceRemover,
    private val sampleRate: Int,
) {

    private val clean = settings.sanitized()
    private val thresholdLinear = 10f.pow(clean.thresholdDb / 20f)
    private val holdBlocks = (clean.holdMs / 1000f * sampleRate).toInt()

    private var quietSamples = 0

    /** Igual que [shouldWrite] pero con muestras de 16 bits ya procesadas. */
    fun shouldWrite(samples: ShortArray, count: Int): Boolean {
        var peak = 0f
        for (index in 0 until count) {
            val value = kotlin.math.abs(samples[index].toInt()) / 32768f
            if (value > peak) peak = value
        }
        if (peak >= thresholdLinear) {
            quietSamples = 0
            return true
        }
        // se cuenta en muestras; el bloque aporta count / canales cuadros
        quietSamples += count / 2
        return quietSamples <= holdBlocks
    }

    /** true si hay que escribir el bloque (hay voz o aun no paso el tiempo de espera). */
    fun shouldWrite(buffer: FloatArray, frames: Int, channels: Int): Boolean {
        var peak = 0f
        for (index in 0 until frames * channels) {
            val value = abs(buffer[index])
            if (value > peak) peak = value
        }

        if (peak >= thresholdLinear) {
            quietSamples = 0
            return true
        }

        quietSamples += frames
        return quietSamples <= holdBlocks
    }
}

/** Saturacion suave con mezcla: agrega armonicos sin subir el volumen. */
class SaturationProcessor(
    private val settings: EffectSettings.Saturation,
) : AudioProcessor {

    private val clean = settings.sanitized()
    private val driveLinear = 10f.pow(clean.driveDb / 20f)
    private val mix = clean.mixPercent / 100f

    // compensa la subida de nivel que mete el drive, para que la mezcla no
    // cambie el volumen de la grabacion
    private val outputTrim = 1f / (1f + clean.driveDb / 12f)

    override fun process(buffer: FloatArray, frames: Int, channels: Int) {
        for (frame in 0 until frames) {
            val base = frame * channels
            for (channel in 0 until channels) {
                val dry = buffer[base + channel]
                val wet = tanh(dry * driveLinear) * outputTrim
                buffer[base + channel] = (dry * (1f - mix) + wet * mix).coerceIn(-1f, 1f)
            }
        }
    }
}
