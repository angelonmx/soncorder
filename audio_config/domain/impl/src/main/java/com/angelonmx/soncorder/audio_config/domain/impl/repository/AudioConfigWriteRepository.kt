package com.angelonmx.soncorder.audio_config.domain.impl.repository

import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.Container

interface AudioConfigWriteRepository {

    fun setAudioSource(value: Int)

    fun setOutputFormat(format: Container)

    fun setCodec(codec: Codec<*>)

    fun setNumberOfChannels(channels: AudioChannels)

    fun setSampleRate(rate: Int)

    fun setBitDepth(bitDepth: BitDepthOption)

    fun setBitRate(rate: Float)

}
