package com.angelonmx.soncorder.data.recorder

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.angelonmx.soncorder.audio.effects.EffectChain
import com.angelonmx.soncorder.recording.RecordingSetup
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Procesa con los efectos del perfil una grabacion ya hecha en un formato
 * comprimido: decodifica, pasa el audio por el mismo motor de efectos que se
 * usa en vivo y vuelve a comprimir. Si algo falla, el archivo original queda
 * intacto.
 */
@Singleton
class CompressedAudioPostProcessor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val setup: RecordingSetup,
) {

    /**
     * Devuelve true si el archivo se proceso. Los WAV no se tocan aqui:
     * esos ya salen procesados en vivo.
     */
    suspend fun processIfNeeded(uri: Uri): Boolean = withContext(Dispatchers.Default) {
        if (!setup.hasEffects) return@withContext false

        val mimeType = context.contentResolver.getType(uri) ?: return@withContext false
        if (mimeType.contains("wav", ignoreCase = true)) return@withContext false
        // MP3, M4A y OGG ya se graban con los efectos aplicados en vivo
        if (mimeType.contains("mpeg", ignoreCase = true) ||
            mimeType.contains("mp4", ignoreCase = true) ||
            mimeType.contains("ogg", ignoreCase = true)
        ) {
            return@withContext false
        }

        val tempFile = File(context.cacheDir, "post-${System.currentTimeMillis()}")
        try {
            val processed = runCatching { process(uri, mimeType, tempFile) }.getOrElse { error ->
                Timber.e(error, "No se pudo procesar el audio comprimido")
                false
            }

            if (!processed) {
                tempFile.delete()
                return@withContext false
            }

            context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                tempFile.inputStream().use { input -> input.copyTo(output) }
            }
            true
        } finally {
            tempFile.delete()
        }
    }

    private fun process(uri: Uri, mimeType: String, output: File): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null

        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                extractor.setDataSource(descriptor.fileDescriptor)
            } ?: return false

            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index)
                    .getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return false

            extractor.selectTrack(trackIndex)
            val inputFormat = extractor.getTrackFormat(trackIndex)
            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return false
            val sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val chain = EffectChain(setup.effects, sampleRate).takeIf { !it.isEmpty }
                ?: return false

            decoder = MediaCodec.createDecoderByType(inputMime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val outputFormat = MediaFormat.createAudioFormat(
                mimeType, sampleRate, channels,
            ).apply {
                val bitRate = setup.bitRateKbps?.times(1000) ?: 128_000
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                if (mimeType.contains("mp4a")) {
                    setInteger(
                        MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                    )
                }
            }

            encoder = MediaCodec.createEncoderByType(mimeType)
            encoder.configure(outputFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            val muxerFormat = MediaFormat.createAudioFormat(mimeType, sampleRate, channels)
            val muxerOutputFormat = when {
                mimeType.contains("opus") -> MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                mimeType.contains("3gpp") -> MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP
                else -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            muxer = MediaMuxer(output.path, muxerOutputFormat)
            var muxerTrack = -1
            var muxerStarted = false

            val info = MediaCodec.BufferInfo()
            var decoderDone = false
            var encoderDone = false
            var inputDone = false

            var floatScratch = FloatArray(0)
            var shortScratch = ShortArray(0)

            while (!encoderDone) {
                // --- alimentar al decodificador ---
                if (!decoderDone) {
                    val inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex)!!
                        val size = if (inputDone) -1 else extractor.readSampleData(buffer, 0)

                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                // --- sacar PCM del decodificador y pasarlo al codificador ---
                if (!decoderDone) {
                    val outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (outIndex >= 0) {
                        val pcm = decoder.getOutputBuffer(outIndex)!!

                        if (info.size > 0) {
                            val samples = info.size / 2
                            if (shortScratch.size < samples) {
                                shortScratch = ShortArray(samples)
                                floatScratch = FloatArray(samples)
                            }
                            pcm.position(info.offset)
                            pcm.order(ByteOrder.LITTLE_ENDIAN)
                            pcm.asShortBuffer().get(shortScratch, 0, samples)
                            for (i in 0 until samples) {
                                floatScratch[i] = shortScratch[i] / 32768f
                            }

                            chain.process(floatScratch, samples / channels, channels)

                            for (i in 0 until samples) {
                                shortScratch[i] = (floatScratch[i] * 32767f)
                                    .toInt().coerceIn(-32768, 32767).toShort()
                            }

                            feedEncoder(encoder, shortScratch, samples, info.presentationTimeUs)
                        }

                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outIndex, false)
                        if (eos) decoderDone = true
                    }
                }

                // --- sacar del codificador y escribir en el archivo ---
                while (true) {
                    val outIndex = encoder.dequeueOutputBuffer(info, 0)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxerTrack = muxer!!.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }

                        outIndex >= 0 -> {
                            val encoded = encoder.getOutputBuffer(outIndex)!!
                            if (info.size > 0 && muxerStarted) {
                                encoded.position(info.offset)
                                encoded.limit(info.offset + info.size)
                                muxer!!.writeSampleData(muxerTrack, encoded, info)
                            }
                            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            encoder.releaseOutputBuffer(outIndex, false)
                            if (eos) {
                                encoderDone = true
                                break
                            }
                        }
                    }
                }
            }

            return muxerStarted
        } finally {
            runCatching { extractor.release() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun feedEncoder(
        encoder: MediaCodec,
        samples: ShortArray,
        sampleCount: Int,
        presentationTimeUs: Long,
    ) {
        var offset = 0
        while (offset < sampleCount) {
            val inputIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
            if (inputIndex < 0) continue

            val buffer = encoder.getInputBuffer(inputIndex)!!
            buffer.clear()
            val maxShorts = buffer.capacity() / 2
            val toWrite = minOf(maxShorts, sampleCount - offset)

            val shortBuffer = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            shortBuffer.put(samples, offset, toWrite)

            encoder.queueInputBuffer(inputIndex, 0, toWrite * 2, presentationTimeUs, 0)
            offset += toWrite
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}
