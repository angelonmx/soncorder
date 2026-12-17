package com.angelonmx.soncorder.audio_config.data

import android.media.AudioFormat
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitDepthOption

val PcmBitDepthOption.valueForAudioRecordApi get() = when(this) {
    PcmBitDepthOption.PCM_16BIT_INT -> AudioFormat.ENCODING_PCM_16BIT
    PcmBitDepthOption.PCM_BIT_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
    //PCM_8BIT_INT -> AudioFormat.ENCODING_PCM_8BIT
}

internal val PcmBitDepthOption.valueForPref get() = valueForAudioRecordApi

internal val BitDepthOption.valueForPref get() = when(this) {
    is PcmBitDepthOption -> this.valueForPref
    else -> throw IllegalArgumentException()
}
