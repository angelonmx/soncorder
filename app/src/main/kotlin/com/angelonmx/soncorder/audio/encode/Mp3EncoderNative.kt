package com.angelonmx.soncorder.audio.encode

/**
 * Puente con el codificador MP3 libre Shine (LGPL-2.1), compilado como
 * biblioteca nativa. Android no trae codificador MP3, asi que es la unica
 * forma de grabar en ese formato.
 */
object Mp3EncoderNative {

    private var loaded = false

    val isAvailable: Boolean
        get() = loaded

    init {
        loaded = try {
            System.loadLibrary("soncorder_mp3")
            true
        } catch (e: Throwable) {
            false
        }
    }

    /** Devuelve un manejador, o 0 si la combinacion no es valida. */
    external fun open(sampleRate: Int, channels: Int, bitrateKbps: Int): Long

    /** Muestras por canal que hay que entregar en cada llamada a [encode]. */
    external fun samplesPerPass(handle: Long): Int

    external fun encode(handle: Long, pcm: ShortArray, sampleCount: Int): ByteArray?

    external fun flush(handle: Long): ByteArray?

    external fun close(handle: Long)

    /** Frecuencias que acepta el codificador. */
    val supportedSampleRates: List<Int> = listOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000)

    /** Bitrates (kbps) validos segun la frecuencia de muestreo. */
    fun supportedBitrates(sampleRate: Int): List<Int> = when (sampleRate) {
        32000, 44100, 48000 -> listOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        else -> listOf(8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
    }

    fun closestBitrate(sampleRate: Int, kbps: Int): Int =
        supportedBitrates(sampleRate).minByOrNull { kotlin.math.abs(it - kbps) } ?: 128

    fun closestSampleRate(rate: Int): Int =
        supportedSampleRates.minByOrNull { kotlin.math.abs(it - rate) } ?: 44100
}
