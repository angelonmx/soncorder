package com.angelonmx.soncorder.profiles.domain

import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.audio_config.domain.impl.repository.AudioConfigWriteRepository
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Resolution
import javax.inject.Inject

/**
 * Pasa los ajustes de un perfil a la configuracion de audio que usara la
 * proxima grabacion. Devuelve null si el telefono no soporta el formato.
 */
class ApplyProfileUseCase @Inject constructor(
    private val capabilities: DeviceAudioCapabilities,
    private val writeRepository: AudioConfigWriteRepository,
) {

    fun apply(profile: RecordingProfile): String? {
        val container = capabilities.containers.firstOrNull { it.id == profile.container }
            ?: return "El telefono no soporta el formato ${profile.containerId}"

        val codec = capabilities.codecById[profile.codec]
            ?: return "El telefono no soporta el codec ${profile.codecId}"

        if (codec.id !in container.supportedCodecIds) {
            return "El formato ${container.displayName} no acepta ${codec.displayName}"
        }

        val resolution = when (val options = codec.resolutionOptions) {
            is BitRateSettingType.BitDepthDiscreteValues -> {
                val depth = options.availableOptions.firstOrNull { it.displayName == profile.bitDepth }
                    ?: PcmBitDepthOption.PCM_16BIT_INT
                Resolution.BitDepth(depth)
            }

            is BitRateSettingType.BitRateValues -> {
                Resolution.Bitrate(profile.bitRateKbps ?: options.default)
            }

            BitRateSettingType.None -> Resolution.None
        }

        val sampleRate = profile.sampleRate.takeIf { it in codec.supportedSampleRates }
            ?: codec.supportedSampleRates.lastOrNull()
            ?: profile.sampleRate

        val audioSource = profile.audioSource.takeIf { source ->
            capabilities.audioSourceOptions.any { it.value == source }
        } ?: capabilities.audioSourceOptions.first().value

        writeRepository.applyConfiguration(
            audioSource = audioSource,
            outputFormat = container,
            codec = codec,
            channels = profile.channels,
            sampleRate = sampleRate,
            resolution = resolution,
        )

        return null
    }
}
