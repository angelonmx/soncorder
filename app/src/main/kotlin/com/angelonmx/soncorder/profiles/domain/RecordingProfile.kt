package com.angelonmx.soncorder.profiles.domain

import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.audio.input.InputDevicePreference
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
    /**
     * Que dispositivo de entrada pide el perfil: InputDevicePreference.name.
     * Es una preferencia estable, no un id de dispositivo.
     */
    val inputDevice: String = "SYSTEM",
    val effects: List<EffectSettings> = EffectSettings.defaults(),
    /** Los cuatro de fabrica no se pueden borrar, solo editar y duplicar */
    val builtIn: Boolean = false,
) {

    val inputDevicePreference: InputDevicePreference
        get() = InputDevicePreference.fromName(inputDevice)

    val container: ContainerId? get() = ContainerId.entries.firstOrNull { it.name == containerId }
    val codec: CodecId? get() = CodecId.entries.firstOrNull { it.name == codecId }

    /** Los efectos en vivo solo se pueden procesar en la ruta PCM/WAV. */
    val isPcm: Boolean get() = codec == CodecId.PCM

    val hasEffects: Boolean get() = EffectSettings.hasAnyEnabled(effects)

    fun copyWithName(newName: String): RecordingProfile =
        copy(id = UUID.randomUUID().toString(), name = newName, builtIn = false)

    companion object {

        /** Codificadores que acepta cada contenedor. */
        val allowedCodecsByContainer: Map<ContainerId, List<CodecId>> = mapOf(
            ContainerId.WAV to listOf(CodecId.PCM),
            ContainerId.MP3 to listOf(CodecId.MP3),
            ContainerId.OGG to listOf(CodecId.OPUS),
            ContainerId.MPEG4 to listOf(CodecId.AAC, CodecId.HE_AAC, CodecId.AAC_ELD),
            ContainerId.AAC_ADTS to listOf(CodecId.AAC),
            ContainerId.THREE_GPP to listOf(
                CodecId.AMR_NB, CodecId.AMR_WB, CodecId.AAC, CodecId.HE_AAC, CodecId.AAC_ELD,
            ),
            ContainerId.AMR_NB to listOf(CodecId.AMR_NB),
            ContainerId.AMR_WB to listOf(CodecId.AMR_WB),
        )

        /**
         * Deja el perfil con un contenedor y un codificador que si van juntos.
         * Si la combinacion es imposible se conserva el codificador elegido y
         * se busca el contenedor que lo acepta (por ejemplo WAV + Opus pasa a
         * OGG + Opus); si ninguno lo acepta, se toma el primer codificador del
         * contenedor. Los demas ajustes no se tocan.
         */
        fun RecordingProfile.withValidFormat(): RecordingProfile {
            val currentContainer = container
            val currentCodec = codec

            if (currentContainer != null && currentCodec != null &&
                currentCodec in allowedCodecsByContainer.getValue(currentContainer)
            ) {
                return this
            }

            val targetCodec = currentCodec ?: currentContainer
                ?.let { allowedCodecsByContainer.getValue(it).firstOrNull() }
                ?: CodecId.PCM

            val targetContainer = currentContainer?.takeIf {
                targetCodec in allowedCodecsByContainer.getValue(it)
            } ?: ContainerId.entries.firstOrNull {
                targetCodec in allowedCodecsByContainer.getValue(it)
            } ?: ContainerId.WAV

            val fixedCodec = if (targetCodec in allowedCodecsByContainer.getValue(targetContainer)) {
                targetCodec
            } else {
                allowedCodecsByContainer.getValue(targetContainer).first()
            }

            val isPcm = fixedCodec == CodecId.PCM
            return copy(
                containerId = targetContainer.name,
                codecId = fixedCodec.name,
                bitDepth = if (isPcm) bitDepth ?: "PCM_16BIT_INT" else null,
                bitRateKbps = if (isPcm) null else bitRateKbps ?: 192f,
            )
        }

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
            /**
             * Aproximacion al sonido de una nota de voz grabada en iPhone.
             *
             * La version anterior sonaba delgada: el paso alto en 110 Hz se
             * comia el fondo de la voz y el ecualizador bajaba 150 y 400 Hz,
             * justo donde esta el cuerpo. Esta cadena conserva esos graves
             * bajos, empuja los medios-bajos, mantiene la presencia en 2.4 kHz
             * y usa un poco mas de saturacion para dar armonicos. No reproduce
             * el procesamiento de Apple; es una cadena propia inspirada en ese
             * sonido.
             */
            RecordingProfile(
                name = "Tipo Apple",
                containerId = ContainerId.MPEG4.name,
                codecId = CodecId.AAC.name,
                sampleRate = 48_000,
                bitRateKbps = 192f,
                channels = AudioChannels.MONO,
                audioSource = 9, // MediaRecorder.AudioSource.UNPROCESSED
                effects = listOf(
                    // Cadena pensada para acercarse a una nota de voz de iPhone:
                    // cuerpo en los medios-bajos, presencia marcada, saturacion
                    // que da armonicos y dos compresiones seguidas para que la
                    // voz quede pareja.
                    //
                    // El paso alto baja a 75 Hz para no llevarse el fondo de la
                    // voz, y el ecualizador sube 150 Hz y 400 Hz en vez de
                    // bajarlos: ahi esta el cuerpo. El preamplificador de -2 dB
                    // deja aire para esos medios-bajos antes de la saturacion.
                    EffectSettings.HighPass(enabled = true, cutoffHz = 75f),
                    EffectSettings.NoiseGate(
                        enabled = true,
                        thresholdDb = -52f,
                        depthDb = 8f,
                        attackMs = 5,
                        releaseMs = 250,
                    ),
                    EffectSettings.Equalizer(
                        enabled = true,
                        gainsDb = listOf(0.5f, 2.5f, 1f, 0f, 2f, -1f, 1.5f, 0f),
                        preampDb = -2f,
                    ),
                    EffectSettings.DeEsser(
                        enabled = true,
                        centerHz = 6800f,
                        thresholdDb = -28f,
                        ratio = 3f,
                    ),
                    EffectSettings.Saturation(enabled = true, driveDb = 5f, mixPercent = 32),
                    EffectSettings.Compressor(
                        enabled = true,
                        thresholdDb = -22f,
                        ratio = 3.5f,
                        attackMs = 12,
                        releaseMs = 200,
                        makeupDb = 6f,
                    ),
                    EffectSettings.VoiceCompressor(
                        enabled = true,
                        thresholdDb = -14f,
                        ratio = 2f,
                        attackMs = 4,
                        releaseMs = 100,
                        makeupDb = 2.5f,
                    ),
                    EffectSettings.AutoGain(
                        enabled = true,
                        targetDb = -16f,
                        maxGainDb = 12f,
                        speedMs = 500,
                    ),
                    EffectSettings.Limiter(enabled = true, thresholdDb = -1f, releaseMs = 70),
                    // el eliminador de silencios va apagado en este perfil
                    EffectSettings.SilenceRemover(enabled = false),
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
