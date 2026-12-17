package com.angelonmx.soncorder.audio_config.domain.impl.use_cases

import com.angelonmx.soncorder.audio_config.domain.api.AudioConfigReadRepository
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.availableCodecs
import com.angelonmx.soncorder.audio_config.domain.impl.options.AudioConfigSettings
import com.angelonmx.soncorder.audio_config.domain.impl.options.AudioSourceSetting
import com.angelonmx.soncorder.audio_config.domain.impl.options.BitDepthSetting
import com.angelonmx.soncorder.audio_config.domain.impl.options.BitRateSettings
import com.angelonmx.soncorder.audio_config.domain.impl.options.ChannelsSetting
import com.angelonmx.soncorder.audio_config.domain.impl.options.CodecSetting
import com.angelonmx.soncorder.audio_config.domain.impl.options.ContainerSetting
import com.angelonmx.soncorder.audio_config.domain.impl.options.SampleRateSetting
import com.angelonmx.soncorder.audio_config.domain.impl.supportedContainers
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.Resolution
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Generate the settings that are available to the user to toggle
 * given currently selected container and codec, as well as device
 * capabilities
 */
class GetAvailableSettingsUseCase @Inject constructor(
    audioConfigReadRepository: AudioConfigReadRepository,
    capabilities: DeviceAudioCapabilities,
) {

    val settings = audioConfigReadRepository.state.map { newSettings ->
        val container = newSettings.outputFormat
        val codec = newSettings.encoder

        // todo: redo without type comparisons
        val availableBitDepths = run {
            val bitRateSetting = codec.resolutionOptions
            if (bitRateSetting is BitRateSettingType.BitDepthDiscreteValues) {
                bitRateSetting.availableOptions
            } else null
        }


        val supportedSampleRates = run {
            codec.supportedSampleRates
                // todo: move this logic out of UI; remove dependency on
                //  capabilities; also - redesign whole audio  settings api
                .intersect(capabilities.sampleRatesSupportedByDevice)
                .sorted()
        }

        val bitRateSettingType = codec.resolutionOptions

        val audioSources = capabilities.audioSourceOptions.map {
            AudioSourceSetting(
                option = it,
                // todo: have settings expose enum value and not int?
                isSelected = it.value == newSettings.audioSource
            )
        }

        AudioConfigSettings(
            audioSources = audioSources,
            audioSource = capabilities.audioSourceOptions.find {
                it.value == newSettings.audioSource
            }!!, //?: defaultAudioSource, // todo: move this logic to Settings

            containers = Container.supportedContainers(capabilities).map {
                ContainerSetting(
                    option = it,
                    isSelected = newSettings.outputFormat == it,
                )
            },

            codecs = container.availableCodecs(capabilities).map {
                CodecSetting(
                    option = it,
                    isSelected = it == codec,
                )
            },

            channelOptions = AudioChannels.entries.map {
                ChannelsSetting(
                    option = it,
                    isSelected = newSettings.numOfChannels == it
                )
            }, // todo: do all phones support stereo?

            sampleRates = supportedSampleRates.map {
                SampleRateSetting(
                    rate = it,
                    isSelected = it == newSettings.sampleRate,
                )
            },

            bitRateSettings = when (bitRateSettingType) {
                is BitRateSettingType.BitDepthDiscreteValues,
                BitRateSettingType.None -> null

                is BitRateSettingType.BitRateValues -> {
                    (newSettings.resolution as? Resolution.Bitrate)?.let {
                        BitRateSettings(
                            type = bitRateSettingType,
                            current = it.value
                        )
                    }
                }
            },

            bitDepths = availableBitDepths?.map {
                BitDepthSetting(
                    depth = it,
                    isSelected = it == (newSettings.resolution as? Resolution.BitDepth)?.value
                )
            },
        )
    }

}
