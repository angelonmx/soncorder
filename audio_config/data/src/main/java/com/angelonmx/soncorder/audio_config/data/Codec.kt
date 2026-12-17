package com.angelonmx.soncorder.audio_config.data

import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Codec

internal fun Codec<BitRateSettingType.BitDepthDiscreteValues>.getBitDepthOptionFromPrefValue(prefValue: Int): BitDepthOption {
    return PcmBitDepthOption.entries.find { it.valueForPref == prefValue }!!
}
