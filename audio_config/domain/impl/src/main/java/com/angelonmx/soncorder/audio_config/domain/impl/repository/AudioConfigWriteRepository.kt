package com.angelonmx.soncorder.audio_config.domain.impl.repository

import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.Resolution

interface AudioConfigWriteRepository {

    fun setAudioSource(value: Int)

    fun setOutputFormat(format: Container)

    fun setCodec(codec: Codec<*>)

    fun setNumberOfChannels(channels: AudioChannels)

    fun setSampleRate(rate: Int)

    fun setBitDepth(bitDepth: BitDepthOption)

    fun setBitRate(rate: Float)

    /**
     * Escribe toda la configuracion de una sola vez. Se usa al aplicar un
     * perfil, para que los cambios no se pisen entre si.
     */
    fun applyConfiguration(
        audioSource: Int,
        outputFormat: Container,
        codec: Codec<*>,
        channels: AudioChannels,
        sampleRate: Int,
        resolution: Resolution<*>,
    )

}
