package com.angelonmx.soncorder.data.recorder

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Build
import android.os.ParcelFileDescriptor
import com.angelonmx.soncorder.audio.effects.EffectChain
import com.angelonmx.soncorder.audio.encode.EncodedAudioSink
import com.angelonmx.soncorder.audio.encode.StreamingSinkFactory
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorder
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/**
 * Graba comprimido en vivo: captura PCM con AudioRecord, pasa cada bloque por
 * el motor de efectos del perfil y lo entrega al codificador, que escribe el
 * archivo conforme avanza la grabacion. No usa MediaRecorder, asi que ningun
 * formato depende de lo que acepte el telefono por esa via.
 *
 * Si el codificador no arranca, la grabacion sigue en WAV y se avisa, en vez
 * de perder el audio.
 */
class StreamingAudioRecorder(
    private val cacheDir: File,
    private val outputFile: OutputFile,
    private val container: ContainerId,
    private val bitrateKbps: Int,
    private val audioSource: Int,
    private val sampleRate: Int,
    private val channels: AudioChannels,
    private val coroutineScope: CoroutineScope,
    private val cpuDispatcher: CoroutineDispatcher,
    private val effectChain: EffectChain?,
    /** Dispositivo de entrada que pide el perfil; null = decision de Android. */
    private val preferredInput: android.media.AudioDeviceInfo? = null,
    private val onFallbackToWav: () -> Unit = {},
) : AudioRecorder {

    private val channelsCount = channels.numberOfChannels()

    private val inputChannel = when (channels) {
        AudioChannels.MONO -> AudioFormat.CHANNEL_IN_MONO
        AudioChannels.STEREO -> AudioFormat.CHANNEL_IN_STEREO
    }

    private val minBufSize = AudioRecord.getMinBufferSize(
        sampleRate, inputChannel, AudioFormat.ENCODING_PCM_16BIT,
    )

    private val bufSize = max(minBufSize * 4, 4096)

    private lateinit var audioRecord: AudioRecord

    private var readingJob: Job? = null

    private val isPausedState = MutableStateFlow(false)

    private var maxAmplitudeValue = 0

    private var sink: EncodedAudioSink? = null

    private var tempMuxFile: File? = null

    private var directStream: FileOutputStream? = null

    /** Si el codificador no arranco, se graba en WAV a un temporal. */
    private var fallbackWav: File? = null

    @SuppressLint("MissingPermission")
    override fun start() {
        val opened = try {
            openSink()
            true
        } catch (e: Throwable) {
            Timber.e(e, "No se pudo abrir el codificador %s; se graba en WAV", container)
            onFallbackToWav()
            false
        }

        audioRecord = AudioRecord(
            audioSource,
            sampleRate,
            inputChannel,
            AudioFormat.ENCODING_PCM_16BIT,
            bufSize,
        )

        preferredInput?.let { device ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching { audioRecord.setPreferredDevice(device) }
            }
        }

        audioRecord.startRecording()

        if (!opened) {
            fallbackWav = File(cacheDir, "rec-${System.currentTimeMillis()}.wav")
            directStream = FileOutputStream(fallbackWav).also {
                it.channel.position(WAV_HEADER_LENGTH_BYTES.toLong())
            }
        }

        readingJob = coroutineScope.launch(cpuDispatcher) {
            val buffer = ByteBuffer.allocateDirect(bufSize).order(ByteOrder.LITTLE_ENDIAN)
            var floatScratch = FloatArray(0)
            var shortScratch = ShortArray(0)
            var wavBytes = 0

            while (isActive) {
                if (isPausedState.value) {
                    try {
                        isPausedState.first { paused -> !paused }
                    } catch (_: CancellationException) {
                        break
                    }
                }

                val bytesRead = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audioRecord.read(buffer, bufSize, AudioRecord.READ_NON_BLOCKING)
                } else {
                    audioRecord.read(buffer, bufSize)
                }

                if (bytesRead <= 0) continue

                buffer.limit(bytesRead)
                buffer.position(0)

                val samples = bytesRead / 2
                if (shortScratch.size < samples) {
                    shortScratch = ShortArray(samples)
                    floatScratch = FloatArray(samples)
                }
                buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shortScratch, 0, samples)

                // efectos del perfil, en vivo
                val chain = effectChain
                if (chain != null && !chain.isEmpty) {
                    val frames = samples / channelsCount
                    for (index in 0 until samples) {
                        floatScratch[index] = shortScratch[index] / 32768f
                    }
                    chain.process(floatScratch, frames, channelsCount)
                    for (index in 0 until samples) {
                        shortScratch[index] = (floatScratch[index] * 32767f)
                            .toInt().coerceIn(-32768, 32767).toShort()
                    }
                }

                var peak = 0
                for (index in 0 until samples) {
                    val value = abs(shortScratch[index].toInt())
                    if (value > peak) peak = value
                }
                maxAmplitudeValue = max(maxAmplitudeValue, peak)

                // eliminador de silencios: si no hay voz, no se escribe nada
                val detector = effectChain?.silenceDetector
                if (detector != null && !detector.shouldWrite(shortScratch, samples)) {
                    buffer.clear()
                    continue
                }

                val currentSink = sink
                if (currentSink != null) {
                    currentSink.write(shortScratch, samples)
                } else {
                    // respaldo WAV: se escribe tal cual llego
                    val bytes = ByteArray(samples * 2)
                    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer().put(shortScratch, 0, samples)
                    directStream?.write(bytes)
                    wavBytes += bytes.size
                }

                buffer.clear()
            }

            audioRecord.apply {
                runCatching { stop() }
                runCatching { release() }
            }

            // cerrar el codificador (o el WAV de respaldo)
            runCatching { sink?.close() }
            sink = null

            directStream?.let { stream ->
                runCatching {
                    stream.channel.position(0)
                    stream.write(
                        wavHeader(wavBytes, channelsCount, sampleRate)
                    )
                    stream.close()
                }
                directStream = null
            }
        }
    }

    private fun openSink() {
        if (container == ContainerId.WAV) return
        val temp = File(cacheDir, "enc-${System.currentTimeMillis()}")
        tempMuxFile = temp
        val stream = FileOutputStream(temp)
        sink = StreamingSinkFactory.create(
            container = container,
            output = stream,
            outputPath = temp,
            sampleRate = sampleRate,
            channels = channelsCount,
            bitrateKbps = bitrateKbps,
        ).also { it.open() }
    }

    override suspend fun stop() {
        readingJob?.cancelAndJoin()
        readingJob = null

        // el codificador escribio en un temporal; al cerrarse ya esta completo
        val temp = tempMuxFile
        if (temp != null) {
            if (temp.length() > 0) {
                outputFile.writeFrom(temp)
            }
            temp.delete()
            tempMuxFile = null
        }

        val wav = fallbackWav
        if (wav != null) {
            outputFile.switchToWav()
            outputFile.writeFrom(wav)
            wav.delete()
            fallbackWav = null
        }
    }

    override fun pause() {
        isPausedState.value = true
    }

    override fun resume() {
        isPausedState.value = false
    }

    override fun maxAmplitude(): Int {
        val value = maxAmplitudeValue
        maxAmplitudeValue = 0
        return value
    }

    override fun supportsPausing() = true

    private fun wavHeader(bytesRecorded: Int, numOfChannels: Int, sampleRateHz: Int): ByteArray {
        val byteRate = sampleRateHz * numOfChannels * 2
        val data = ByteBuffer.allocate(WAV_HEADER_LENGTH_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray())
        data.putInt(36 + bytesRecorded)
        data.put("WAVE".toByteArray())
        data.put("fmt ".toByteArray())
        data.putInt(16)
        data.putShort(1)
        data.putShort(numOfChannels.toShort())
        data.putInt(sampleRateHz)
        data.putInt(byteRate)
        data.putShort((numOfChannels * 2).toShort())
        data.putShort(16)
        data.put("data".toByteArray())
        data.putInt(bytesRecorded)
        return data.array()
    }

    private companion object {
        const val WAV_HEADER_LENGTH_BYTES = 44
    }
}
