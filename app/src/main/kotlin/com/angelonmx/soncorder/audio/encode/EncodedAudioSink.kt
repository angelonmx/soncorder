package com.angelonmx.soncorder.audio.encode

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Recibe PCM de 16 bits conforme se graba y lo va escribiendo ya codificado.
 * Asi el archivo final se va formando durante la grabacion y no hace falta
 * guardar un WAV gigante para convertir al final.
 */
interface EncodedAudioSink {

    fun open()

    /** [samples] son valores entrelazados de 16 bits, [count] cuantos son validos. */
    fun write(samples: ShortArray, count: Int)

    /** Cierra el codificador y deja el archivo listo. */
    fun close()
}

/** MP3 en vivo con Shine (LGPL-2.1). */
class Mp3StreamingSink(
    private val output: FileOutputStream,
    private val sampleRate: Int,
    private val channels: Int,
    private val bitrateKbps: Int,
) : EncodedAudioSink {

    private var handle = 0L
    private var blockSize = 0
    private lateinit var pending: ShortArray
    private var pendingCount = 0

    override fun open() {
        val rate = Mp3EncoderNative.closestSampleRate(sampleRate)
        val bitrate = Mp3EncoderNative.closestBitrate(rate, bitrateKbps)
        handle = Mp3EncoderNative.open(rate, channels, bitrate)
        require(handle != 0L) { "El codificador MP3 no acepta esa configuracion" }
        blockSize = Mp3EncoderNative.samplesPerPass(handle) * channels
        require(blockSize > 0) { "El codificador MP3 no arranco" }
        pending = ShortArray(blockSize)
    }

    override fun write(samples: ShortArray, count: Int) {
        var offset = 0
        while (offset < count) {
            val copy = minOf(blockSize - pendingCount, count - offset)
            System.arraycopy(samples, offset, pending, pendingCount, copy)
            pendingCount += copy
            offset += copy

            if (pendingCount == blockSize) {
                val encoded = Mp3EncoderNative.encode(handle, pending, blockSize)
                if (encoded != null && encoded.isNotEmpty()) output.write(encoded)
                pendingCount = 0
            }
        }
    }

    override fun close() {
        if (handle != 0L) {
            if (pendingCount > 0) {
                for (index in pendingCount until blockSize) pending[index] = 0
                val encoded = Mp3EncoderNative.encode(handle, pending, blockSize)
                if (encoded != null && encoded.isNotEmpty()) output.write(encoded)
            }
            val tail = Mp3EncoderNative.flush(handle)
            if (tail != null && tail.isNotEmpty()) output.write(tail)
            Mp3EncoderNative.close(handle)
            handle = 0L
        }
        output.close()
    }
}

/** M4A (AAC) y OGG (Opus) en vivo con MediaCodec + MediaMuxer. */
class MediaCodecStreamingSink(
    private val outputPath: File,
    private val mime: String,
    private val muxerFormat: Int,
    private val sampleRate: Int,
    private val channels: Int,
    private val bitrateKbps: Int,
) : EncodedAudioSink {

    private var encoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private val bufferInfo = MediaCodec.BufferInfo()
    private var totalSamples = 0L

    override fun open() {
        val format = MediaFormat.createAudioFormat(mime, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateKbps * 1000)
            if (mime == AudioFormatEncoder.MIME_AAC) {
                setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                )
            }
        }
        val codec = MediaCodec.createEncoderByType(mime)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        encoder = codec
        muxer = MediaMuxer(outputPath.path, muxerFormat)
    }

    override fun write(samples: ShortArray, count: Int) {
        val codec = encoder ?: return
        var offset = 0
        while (offset < count) {
            val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            if (inputIndex < 0) {
                // el codificador esta lleno: sacamos lo que tenga y reintentamos
                drain(codec)
                continue
            }

            val buffer = codec.getInputBuffer(inputIndex) ?: continue
            buffer.clear()
            val capacityShorts = buffer.capacity() / 2
            val toWrite = minOf(capacityShorts, count - offset)
            buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples, offset, toWrite)

            val presentationUs = totalSamples * 1_000_000L / sampleRate
            codec.queueInputBuffer(inputIndex, 0, toWrite * 2, presentationUs, 0)

            totalSamples += (toWrite / channels).toLong()
            offset += toWrite

            drain(codec)
        }
    }

    override fun close() {
        val codec = encoder
        if (codec != null) {
            runCatching {
                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inputIndex >= 0) {
                    val presentationUs = totalSamples * 1_000_000L / sampleRate
                    codec.queueInputBuffer(
                        inputIndex, 0, 0, presentationUs,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                    )
                }
                // drenamos hasta el final del flujo
                var guard = 0
                while (guard < 500) {
                    guard++
                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> startMuxer(codec)
                        outIndex >= 0 -> {
                            val encoded = codec.getOutputBuffer(outIndex)
                            if (bufferInfo.size > 0 && muxerStarted && encoded != null) {
                                encoded.position(bufferInfo.offset)
                                encoded.limit(bufferInfo.offset + bufferInfo.size)
                                muxer?.writeSampleData(trackIndex, encoded, bufferInfo)
                            }
                            val eos = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outIndex, false)
                            if (eos) break
                        }
                    }
                }
            }
        }
        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        encoder = null
        runCatching { if (muxerStarted) muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
    }

    private fun drain(codec: MediaCodec) {
        while (true) {
            when (val outIndex = codec.dequeueOutputBuffer(bufferInfo, 0)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> startMuxer(codec)
                else -> {
                    if (outIndex < 0) return
                    val encoded = codec.getOutputBuffer(outIndex)
                    if (bufferInfo.size > 0 && muxerStarted && encoded != null) {
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        muxer?.writeSampleData(trackIndex, encoded, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                }
            }
        }
    }

    private fun startMuxer(codec: MediaCodec) {
        if (muxerStarted) return
        val muxer = muxer ?: return
        trackIndex = muxer.addTrack(codec.outputFormat)
        muxer.start()
        muxerStarted = true
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}

/** Elige el codificador en vivo segun el contenedor. */
object StreamingSinkFactory {

    fun create(
        container: com.angelonmx.soncorder.entities.audio_settings.ContainerId,
        output: FileOutputStream,
        outputPath: File,
        sampleRate: Int,
        channels: Int,
        bitrateKbps: Int,
    ): EncodedAudioSink = when (container) {
        com.angelonmx.soncorder.entities.audio_settings.ContainerId.MP3 ->
            Mp3StreamingSink(output, sampleRate, channels, bitrateKbps)

        com.angelonmx.soncorder.entities.audio_settings.ContainerId.MPEG4 ->
            MediaCodecStreamingSink(
                outputPath, AudioFormatEncoder.MIME_AAC,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                sampleRate, channels, bitrateKbps,
            )

        com.angelonmx.soncorder.entities.audio_settings.ContainerId.OGG ->
            MediaCodecStreamingSink(
                outputPath, AudioFormatEncoder.MIME_OPUS,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
                sampleRate, channels, bitrateKbps,
            )

        else -> throw IllegalArgumentException("Formato sin codificador en vivo: $container")
    }
}
