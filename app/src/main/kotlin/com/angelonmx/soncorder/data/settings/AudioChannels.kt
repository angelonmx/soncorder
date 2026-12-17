package com.angelonmx.soncorder.data.settings

import androidx.annotation.StringRes
import com.angelonmx.soncorder.audio_config.ui.R
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels

@StringRes
fun AudioChannels.displayName(): Int = when(this) {
    AudioChannels.MONO -> R.string.audio_settings_channels_value_mono
    AudioChannels.STEREO -> R.string.audio_settings_channels_value_stereo
}
