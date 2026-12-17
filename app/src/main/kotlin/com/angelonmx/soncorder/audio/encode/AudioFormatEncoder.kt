package com.angelonmx.soncorder.audio.encode

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Convierte la grabacion PCM (WAV) al formato elegido usando codificadores
 * propios: Shine para MP3 y MediaCodec para M4A/AAC y OGG/Opus. Asi grabar no
 * depende del MediaRecorder del telefono, que es lo que fallaba con OGG.
 */
@Singleton
class AudioFormatEncoder @Inject constructor() {

    /**
     * @return true si el archivo [target] quedo escrito con el formato pedido.
     */
    suspend fun encodeToFile(
        wav: File,
        target: File,
        container: ContainerId,
        bitrateKbps: Int?,
    ): Boolean = withContext(Dispatchers.Default) {
        try {
            when (container) {
                ContainerId.MP3 -> encodeMp3(wav, target, bitrateKbps ?: 192)
                ContainerId.MPEG4 -> encodeWithMediaCodec(
                    wav, target, MIME_AAC, bitrateKbps ?: 192,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                )

                ContainerId.OGG -> encodeWithMediaCodec(
                    wav, target, MIME_OPUS, bitrateKbps ?: 128,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
                )

                else -> false
            }
        } catch (e: Throwable) {
            Timber.e(e, "No se pudo codificar a %s", container)
            false
        }
    }

    /** Si esta app sabe codificar ese contenedor por su cuenta. */
    fun handles(container: ContainerId): Boolean = when (container) {
        ContainerId.MP3, ContainerId.MPEG4 -> true
        ContainerId.OGG -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasEncoder(MIME_OPUS)
        else -> false
    }

    /** Motivo en espanol por el que no se puede codificar, o null si se puede. */
    fun unavailableReason(container: ContainerId): String? = when (container) {
        ContainerId.MP3 -> if (Mp3EncoderNative.isAvailable) null
        else "Falta la biblioteca MP3 en esta instalacion"

        ContainerId.MPEG4 -> if (hasEncoder(MIME_AAC)) null
        else "Este telefono no tiene codificador AAC"

        ContainerId.OGG -> when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                "OGG necesita Android 10 o mas nuevo"

            !hasEncoder(MIME_OPUS) -> "Este telefono no tiene codificador Opus"
            else -> null
        }

        else -> null
    }

    private fun hasEncoder(mime: String): Boolean = try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    } catch (e: Throwable) {
        Timber.e(e, "No se pudo consultar el codificador %s", mime)
        false
    }

    // ---------------- MP3 con Shine ----------------

    private fun encodeMp3(wav: File, target: File, bitrateKbps: Int): Boolean {
        if (!Mp3EncoderNative.isAvailable) return false

        val source = WavPcmSource(wav)
        try {
            val sampleRate = Mp3EncoderNative.closestSampleRate(source.sampleRate)
            val channels = if (source.channels >= 2) 2 else 1
            val bitrate = Mp3EncoderNative.closestBitrate(sampleRate, bitrateKbps)

            val handle = Mp3EncoderNative.open(sampleRate, channels, bitrate)
            if (handle == 0L) return false

            val perPass = Mp3EncoderNative.samplesPerPass(handle)
            if (perPass <= 0) {
                Mp3EncoderNative.close(handle)
                return false
            }

            FileOutputStream(target).use { output ->
                val blockSize = perPass * channels
                val block = ShortArray(blockSize)
                val pending = ShortArray(blockSize)
                var pendingCount = 0

                while (true) {
                    val read = source.read(pending, blockSize)
                    if (read <= 0) break
                    pendingCount = read
                    if (pendingCount < blockSize) break

                    val encoded = Mp3EncoderNative.encode(handle, pending, blockSize)
                    if (encoded != null && encoded.isNotEmpty()) output.write(encoded)
                }

                // Relleno con silencio lo que falte para completar el ultimo bloque
                if (pendingCount in 1 until blockSize) {
                    for (i in pendingCount until blockSize) block[i] = 0
                    for (i in 0 until pendingCount) block[i] = pending[i]
                    val encoded = Mp3EncoderNative.encode(handle, block, blockSize)
                    if (encoded != null && encoded.isNotEmpty()) output.write(encoded)
                }

                val tail = Mp3EncoderNative.flush(handle)
                if (tail != null && tail.isNotEmpty()) output.write(tail)
            }

            Mp3EncoderNative.close(handle)
            return target.length() > 0
        } finally {
            source.close()
        }
    }

    // ---------------- M4A / OGG con MediaCodec ----------------

    private fun encodeWithMediaCodec(
        wav: File,
        target: File,
        mime: String,
        bitrateKbps: Int,
        muxerFormat: Int,
    ): Boolean {
        val source = WavPcmSource(wav)
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        try {
            val format = MediaFormat.createAudioFormat(mime, source.sampleRate, source.channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateKbps * 1000)
                if (mime == MIME_AAC) {
                    setInteger(
                        MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                    )
                }
            }

            encoder = MediaCodec.createEncoderByType(mime)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(target.path, muxerFormat)
            var track = -1
            var muxerStarted = false

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var samplesPerFrame = source.channels
            var presentationUs = 0L

            val pcm = ShortArray(4096)

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = encoder.getInputBuffer(inIndex)!!
                        buffer.clear()
                        val capacityShorts = buffer.capacity() / 2
                        val read = source.read(pcm, minOf(capacityShorts, pcm.size))
                        if (read <= 0) {
                            encoder.queueInputBuffer(
                                inIndex, 0, 0, presentationUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            val shorts = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            shorts.put(pcm, 0, read)
                            val frames = read / samplesPerFrame
                            encoder.queueInputBuffer(inIndex, 0, read * 2, presentationUs, 0)
                            presentationUs += frames * 1_000_000L / source.sampleRate
                        }
                    }
                }

                when (val outIndex = encoder.dequeueOutputBuffer(info, TIMEOUT_US)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit

                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            track = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }

                    else -> if (outIndex >= 0) {
                        val encoded = encoder.getOutputBuffer(outIndex)!!
                        if (info.size > 0 && muxerStarted) {
                            encoded.position(info.offset)
                            encoded.limit(info.offset + info.size)
                            muxer.writeSampleData(track, encoded, info)
                        }
                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        encoder.releaseOutputBuffer(outIndex, false)
                        if (eos) outputDone = true
                    }
                }
            }

            return muxerStarted && target.length() > 0
        } finally {
            source.close()
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
        const val MIME_AAC = "audio/mp4a-latm"
        const val MIME_OPUS = "audio/opus"
    }
}
