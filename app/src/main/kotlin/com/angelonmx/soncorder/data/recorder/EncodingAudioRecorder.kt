package com.angelonmx.soncorder.data.recorder

import android.os.ParcelFileDescriptor
import com.angelonmx.soncorder.audio.effects.EffectChain
import com.angelonmx.soncorder.audio.encode.AudioFormatEncoder
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorder
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFile
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber
import java.io.File

/**
 * Graba siempre en PCM (WAV) a un archivo temporal y, al detener, convierte el
 * audio al formato del perfil con los codificadores propios de la app.
 *
 * Se hace asi porque el MediaRecorder del telefono rechaza varios formatos
 * (OGG/Opus entre ellos) sin decir por que. Grabar en PCM nunca falla, y si la
 * conversion no sale, la grabacion se guarda como WAV en vez de perderse.
 */
class EncodingAudioRecorder(
    cacheDir: File,
    private val outputFile: OutputFile,
    private val container: ContainerId,
    private val bitrateKbps: Int?,
    audioSource: Int,
    sampleRate: Int,
    channels: AudioChannels,
    bitDepth: PcmBitDepthOption,
    scope: CoroutineScope,
    effectChain: EffectChain?,
    private val encoder: AudioFormatEncoder,
) : AudioRecorder {

    private val tempWav = File(cacheDir, "rec-${System.currentTimeMillis()}.wav")

    private val pcm = PcmAudioRecorder(
        descriptor = ParcelFileDescriptor.open(
            tempWav,
            ParcelFileDescriptor.MODE_READ_WRITE
                    or ParcelFileDescriptor.MODE_CREATE
                    or ParcelFileDescriptor.MODE_TRUNCATE,
        ),
        audioSource = audioSource,
        sampleRate = sampleRate,
        monoOrStereo = channels,
        bitDepth = bitDepth,
        coroutineScope = scope,
        effectChain = effectChain,
    )

    override fun start() = pcm.start()

    override fun pause() = pcm.pause()

    override fun resume() = pcm.resume()

    override fun maxAmplitude() = pcm.maxAmplitude()

    override fun supportsPausing() = pcm.supportsPausing()

    override suspend fun stop() {
        pcm.stop()

        val encoded = File(tempWav.parentFile, "enc-${System.currentTimeMillis()}")
        try {
            val ok = encoder.encodeToFile(tempWav, encoded, container, bitrateKbps)
            if (ok) {
                outputFile.writeFrom(encoded)
            } else {
                Timber.w("No se pudo codificar a %s; la grabacion se guarda en WAV", container)
                outputFile.switchToWav()
                outputFile.writeFrom(tempWav)
            }
        } finally {
            encoded.delete()
            tempWav.delete()
        }
    }
}
