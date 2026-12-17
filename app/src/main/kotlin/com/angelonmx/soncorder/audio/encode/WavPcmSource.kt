package com.angelonmx.soncorder.audio.encode

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lee el PCM de un WAV ya grabado y lo entrega como muestras de 16 bits
 * entrelazadas, que es lo que necesitan todos los codificadores.
 * Acepta WAV de 16 bits enteros y de 32 bits flotantes.
 */
class WavPcmSource(file: File) {

    private val raf = RandomAccessFile(file, "r")

    val sampleRate: Int
    val channels: Int
    private val bitsPerSample: Int
    private val isFloat: Boolean
    private val dataStart: Long
    private val dataSize: Long

    init {
        val header = ByteArray(12)
        raf.readFully(header)
        require(String(header, 0, 4) == "RIFF" && String(header, 8, 4) == "WAVE") {
            "El archivo no es un WAV"
        }

        var rate = 0
        var chans = 0
        var bits = 16
        var float = false
        var start = 0L
        var size = 0L

        val chunkHeader = ByteArray(8)
        while (raf.filePointer < raf.length()) {
            raf.readFully(chunkHeader)
            val id = String(chunkHeader, 0, 4)
            val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

            when (id) {
                "fmt " -> {
                    val fmt = ByteArray(chunkSize.toInt())
                    raf.readFully(fmt)
                    val buffer = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    var format = buffer.getShort(0).toInt()
                    chans = buffer.getShort(2).toInt()
                    rate = buffer.getInt(4)
                    bits = buffer.getShort(14).toInt()
                    if (format == 0xFFFE && fmt.size >= 26) {
                        // WAVE_FORMAT_EXTENSIBLE: el formato real va en el subformato
                        format = buffer.getShort(24).toInt()
                    }
                    float = format == 3
                }

                "data" -> {
                    start = raf.filePointer
                    size = minOf(chunkSize, raf.length() - start)
                    break
                }

                else -> raf.seek(raf.filePointer + chunkSize + (chunkSize % 2))
            }
        }

        require(rate > 0 && chans > 0 && size > 0) { "WAV incompleto" }
        sampleRate = rate
        channels = chans
        bitsPerSample = bits
        isFloat = float
        dataStart = start
        dataSize = size

        raf.seek(dataStart)
    }

    val bytesPerSample: Int get() = if (isFloat) 4 else bitsPerSample / 8

    /** Lee hasta [maxSamples] muestras (valores, no cuadros). Devuelve cuantas leyó. */
    fun read(samples: ShortArray, maxSamples: Int): Int {
        val bytesPer = bytesPerSample
        val remainingBytes = (dataSize - (raf.filePointer - dataStart)).coerceAtLeast(0)
        val toRead = minOf(maxSamples.toLong() * bytesPer, remainingBytes).toInt()
        if (toRead < bytesPer) return 0

        val bytes = ByteArray(toRead)
        raf.readFully(bytes)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = toRead / bytesPer

        if (isFloat) {
            val floats = buffer.asFloatBuffer()
            for (i in 0 until count) {
                samples[i] = (floats.get(i) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            }
        } else if (bytesPer == 2) {
            val shorts = buffer.asShortBuffer()
            shorts.get(samples, 0, count)
        } else if (bytesPer == 1) {
            for (i in 0 until count) {
                samples[i] = ((bytes[i].toInt() and 0xFF) - 128).shl(8).toShort()
            }
        } else {
            // 24 o 32 bits enteros: nos quedamos con los bytes altos
            for (i in 0 until count) {
                val base = i * bytesPer
                val high = bytes[base + bytesPer - 2].toInt() and 0xFF
                val low = bytes[base + bytesPer - 1].toInt() and 0xFF
                samples[i] = ((high shl 8) or low).toShort()
            }
        }
        return count
    }

    fun close() {
        runCatching { raf.close() }
    }
}
