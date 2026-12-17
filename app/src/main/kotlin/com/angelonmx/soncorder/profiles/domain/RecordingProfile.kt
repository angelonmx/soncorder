package com.angelonmx.soncorder.profiles.domain

import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.CodecId
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import java.util.UUID

/**
 * Un perfil de grabacion: todo lo que se elige antes de grabar y los efectos
 * que se aplican a esa grabacion. Los ajustes de los efectos viven aqui, no
 * en una configuracion global.
 */
data class RecordingProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** ContainerId.name */
    val containerId: String,
    /** CodecId.name */
    val codecId: String,
    val sampleRate: Int,
    /** Solo para codecs comprimidos, en kbps */
    val bitRateKbps: Float? = null,
    /** Solo para PCM: PcmBitDepthOption.name */
    val bitDepth: String? = null,
    val channels: AudioChannels = AudioChannels.MONO,
    /** Valor de MediaRecorder.AudioSource */
    val audioSource: Int,
    val effects: List<EffectSettings> = EffectSettings.defaults(),
    /** Los cuatro de fabrica no se pueden borrar, solo editar y duplicar */
    val builtIn: Boolean = false,
) {

    val container: ContainerId? get() = ContainerId.entries.firstOrNull { it.name == containerId }
    val codec: CodecId? get() = CodecId.entries.firstOrNull { it.name == codecId }

    /** Los efectos en vivo solo se pueden procesar en la ruta PCM/WAV. */
    val isPcm: Boolean get() = codec == CodecId.PCM

    val hasEffects: Boolean get() = EffectSettings.hasAnyEnabled(effects)

    fun copyWithName(newName: String): RecordingProfile =
        copy(id = UUID.randomUUID().toString(), name = newName, builtIn = false)

    companion object {

        const val MAX_NAME_LENGTH = 60

        fun sanitizeName(raw: String): String =
            raw.trim().take(MAX_NAME_LENGTH).ifBlank { "Perfil" }

        /** Los cuatro perfiles que trae la app. */
        fun defaults(): List<RecordingProfile> = listOf(
            RecordingProfile(
                name = "Voz sin procesar",
                containerId = ContainerId.WAV.name,
                codecId = CodecId.PCM.name,
                sampleRate = 48_000,
                bitDepth = "PCM_16BIT_INT",
                channels = AudioChannels.MONO,
                audioSource = 9, // MediaRecorder.AudioSource.UNPROCESSED
                effects = EffectSettings.defaults(),
                builtIn = true,
            ),
            RecordingProfile(
                name = "Canto sin procesar",
                containerId = ContainerId.WAV.name,
                codecId = CodecId.PCM.name,
                sampleRate = 48_000,
                bitDepth = "PCM_BIT_FLOAT",
                channels = AudioChannels.STEREO,
                audioSource = 9,
                effects = listOf(
                    EffectSettings.Equalizer(
                        enabled = true,
                        gainsDb = listOf(-1f, -1f, 0f, 0f, 0f, 0f, 1f, 1f),
                    ),
                    EffectSettings.Limiter(enabled = true, thresholdDb = -1f, releaseMs = 80),
                ),
                builtIn = true,
            ),
            RecordingProfile(
                name = "Voz para actuacion",
                containerId = ContainerId.MPEG4.name,
                codecId = CodecId.AAC.name,
                sampleRate = 48_000,
                bitRateKbps = 192f,
                channels = AudioChannels.MONO,
                audioSource = 10, // MediaRecorder.AudioSource.VOICE_PERFORMANCE
                effects = listOf(
                    EffectSettings.Equalizer(),
                    EffectSettings.Limiter(enabled = true, thresholdDb = -1f, releaseMs = 60),
                ),
                builtIn = true,
            ),
            RecordingProfile(
                name = "Nota de voz",
                containerId = ContainerId.MPEG4.name,
                codecId = CodecId.AAC.name,
                sampleRate = 44_100,
                bitRateKbps = 128f,
                channels = AudioChannels.MONO,
                audioSource = 6, // MediaRecorder.AudioSource.VOICE_RECOGNITION
                effects = EffectSettings.defaults(),
                builtIn = true,
            ),
        )
    }
}
