package com.angelonmx.soncorder

import android.media.MediaRecorder
import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.audio.input.InputDevicePreference
import com.angelonmx.soncorder.audio_config.domain.impl.AudioSourceOption
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.CodecId
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import com.angelonmx.soncorder.profiles.data.ProfileJson
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import com.angelonmx.soncorder.profiles.domain.RecordingProfile.Companion.withValidFormat
import com.angelonmx.soncorder.ui.profiles.ProfileEditorLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ida y vuelta por TODOS los campos del perfil: guardar valores distintos de
 * los de fabrica en cada uno, abrir el editor (que es ProfileEditorLoad, lo
 * mismo que usa la pantalla), guardar y comprobar que siguen ahi.
 */
@Config(sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ProfileRoundTripTest {

    private val codecAac: Codec<BitRateSettingType.BitRateDiscreteValues> = Codec(
        id = CodecId.AAC,
        value = MediaRecorder.AudioEncoder.AAC,
        displayName = "AAC",
        supportedSampleRates = listOf(44_100, 48_000),
        resolutionOptions = BitRateSettingType.BitRateDiscreteValues(
            bitRateOptions = listOf(96f, 128f, 192f, 256f),
            default = 192f,
        ),
    )

    private val codecPcm: Codec<BitRateSettingType.BitDepthDiscreteValues> = Codec(
        id = CodecId.PCM,
        value = MediaRecorder.AudioEncoder.DEFAULT,
        displayName = "PCM",
        supportedSampleRates = listOf(44_100, 48_000),
        resolutionOptions = BitRateSettingType.BitDepthDiscreteValues(
            availableOptions = listOf(
                PcmBitDepthOption.PCM_16BIT_INT as BitDepthOption,
                PcmBitDepthOption.PCM_BIT_FLOAT as BitDepthOption,
            ),
            default = PcmBitDepthOption.PCM_16BIT_INT,
        ),
    )

    private val containerMpeg4 = Container(
        id = ContainerId.MPEG4,
        value = MediaRecorder.OutputFormat.MPEG_4,
        displayName = "MPEG4",
        mimeType = "audio/mp4",
        supportedCodecIds = listOf(CodecId.AAC),
    )

    private val containerWav = Container(
        id = ContainerId.WAV,
        value = MediaRecorder.OutputFormat.DEFAULT,
        displayName = "WAV",
        mimeType = "audio/x-wav",
        supportedCodecIds = listOf(CodecId.PCM),
    )

    private val capabilities = object : DeviceAudioCapabilities {
        override val sampleRatesSupportedByDevice = sortedSetOf(44_100, 48_000)
        override val containers = listOf(containerMpeg4, containerWav)
        override val containersMap = mapOf(
            containerMpeg4.value to containerMpeg4,
            containerWav.value to containerWav,
        )
        override val codecs = listOf(
            codecAac as Codec<out BitRateSettingType>,
            codecPcm as Codec<out BitRateSettingType>,
        )
        override val codecById = mapOf(
            CodecId.AAC to codecAac as Codec<out BitRateSettingType>,
            CodecId.PCM to codecPcm as Codec<out BitRateSettingType>,
        )
        override val codecByValue = mapOf(
            codecAac.value to codecAac as Codec<out BitRateSettingType>,
            codecPcm.value to codecPcm as Codec<out BitRateSettingType>,
        )
        override val audioSourceOptions = listOf(
            AudioSourceOption(MediaRecorder.AudioSource.MIC, "Micrófono", ""),
            AudioSourceOption(10, "Voz para actuación", ""),
            AudioSourceOption(9, "Sin procesar", ""),
        )
    }

    /** Todos los efectos encendidos y con valores distintos de los de fabrica. */
    private val efectos = listOf(
        EffectSettings.HighPass(enabled = true, cutoffHz = 110f),
        EffectSettings.NoiseGate(
            enabled = true, thresholdDb = -55f, depthDb = 8f, attackMs = 3, releaseMs = 120,
        ),
        EffectSettings.Equalizer(
            enabled = true,
            gainsDb = listOf(-3f, -2f, -1f, 0f, 1f, 2f, 3f, 4f),
            preampDb = -2f,
        ),
        EffectSettings.DeEsser(enabled = true, centerHz = 6800f, thresholdDb = -20f, ratio = 2f),
        EffectSettings.Compressor(
            enabled = true, thresholdDb = -22f, ratio = 4f,
            attackMs = 8, releaseMs = 120, makeupDb = 3f,
        ),
        EffectSettings.AutoGain(enabled = true, targetDb = -16f, maxGainDb = 8f, speedMs = 350),
        EffectSettings.Limiter(enabled = true, thresholdDb = -2f, releaseMs = 90),
        EffectSettings.SilenceRemover(enabled = true, thresholdDb = -42f, holdMs = 250),
    )

    private val guardado = RecordingProfile(
        name = "Prueba completa",
        containerId = ContainerId.MPEG4.name,
        codecId = CodecId.AAC.name,
        sampleRate = 44_100,
        bitRateKbps = 128f,
        bitDepth = null,
        channels = AudioChannels.STEREO,
        audioSource = 10,
        inputDevice = InputDevicePreference.BLUETOOTH_SCO.name,
        effects = efectos,
        builtIn = false,
    )

    private fun efectoDe(lista: List<EffectSettings>, tipo: String): EffectSettings? =
        when (tipo) {
            "equalizer" -> lista.filterIsInstance<EffectSettings.Equalizer>().firstOrNull()
            "limiter" -> lista.filterIsInstance<EffectSettings.Limiter>().firstOrNull()
            "highPass" -> lista.filterIsInstance<EffectSettings.HighPass>().firstOrNull()
            "compressor" -> lista.filterIsInstance<EffectSettings.Compressor>().firstOrNull()
            "autoGain" -> lista.filterIsInstance<EffectSettings.AutoGain>().firstOrNull()
            "deEsser" -> lista.filterIsInstance<EffectSettings.DeEsser>().firstOrNull()
            "noiseGate" -> lista.filterIsInstance<EffectSettings.NoiseGate>().firstOrNull()
            else -> lista.filterIsInstance<EffectSettings.SilenceRemover>().firstOrNull()
        }

    private fun assertCampos(esperado: RecordingProfile, obtenido: RecordingProfile, donde: String) {
        assertEquals("$donde: nombre", esperado.name, obtenido.name)
        assertEquals("$donde: formato", esperado.containerId, obtenido.containerId)
        assertEquals("$donde: codificador", esperado.codecId, obtenido.codecId)
        assertEquals("$donde: frecuencia", esperado.sampleRate, obtenido.sampleRate)
        assertEquals("$donde: calidad", esperado.bitRateKbps, obtenido.bitRateKbps)
        assertEquals("$donde: profundidad", esperado.bitDepth, obtenido.bitDepth)
        assertEquals("$donde: canales", esperado.channels, obtenido.channels)
        assertEquals("$donde: fuente", esperado.audioSource, obtenido.audioSource)
        assertEquals("$donde: dispositivo", esperado.inputDevice, obtenido.inputDevice)

        for (tipo in listOf(
            "equalizer", "limiter", "highPass", "compressor",
            "autoGain", "deEsser", "noiseGate", "silenceRemover",
        )) {
            assertEquals(
                "$donde: efecto $tipo",
                efectoDe(esperado.effects, tipo),
                efectoDe(obtenido.effects, tipo),
            )
        }
    }

    @Test
    fun `todos los campos se leen y se guardan como estaban`() {
        // 1. abrir el editor: tiene que leer lo guardado, no los de fabrica
        val abierto = ProfileEditorLoad.load(guardado, containerMpeg4, capabilities)
        assertCampos(guardado, abierto, "al abrir")

        // 2. guardar y volver a leer (el guardado es JSON)
        val json = ProfileJson.toJson(abierto)
        val releido = ProfileJson.fromJson(json)!!
        assertCampos(abierto, releido, "al guardar")

        // y que no se pierda al pasar por la validacion de formato
        val validado = releido.withValidFormat()
        assertCampos(releido, validado, "al validar")
    }

    @Test
    fun `la calidad y la frecuencia no se cambian al abrir`() {
        val abierto = ProfileEditorLoad.load(guardado, containerMpeg4, capabilities)

        assertEquals(128f, abierto.bitRateKbps)
        assertEquals(44_100, abierto.sampleRate)
        assertEquals(
            listOf(96f, 128f, 192f, 256f).indexOf(128f),
            ProfileEditorLoad.resolutionPosition(codecAac, guardado),
        )
    }

    @Test
    fun `un perfil PCM conserva su profundidad de bits`() {
        val floatProfile = RecordingProfile(
            name = "Canto sin procesar",
            containerId = ContainerId.WAV.name,
            codecId = CodecId.PCM.name,
            sampleRate = 48_000,
            bitDepth = PcmBitDepthOption.PCM_BIT_FLOAT.name,
            channels = AudioChannels.STEREO,
            audioSource = 9,
        )

        val abierto = ProfileEditorLoad.load(floatProfile, containerWav, capabilities)

        assertEquals(PcmBitDepthOption.PCM_BIT_FLOAT.name, abierto.bitDepth)
        assertEquals(null, abierto.bitRateKbps)
        assertEquals(48_000, abierto.sampleRate)
    }

    @Test
    fun `un perfil viejo sin los campos nuevos sigue abriendo`() {
        val json = ProfileJson.toJson(guardado).apply {
            remove("inputDevice")
            put("containerId", ContainerId.MPEG4.name)
        }

        val viejo = ProfileJson.fromJson(json)!!
        assertEquals(InputDevicePreference.SYSTEM, viejo.inputDevicePreference)

        val abierto = ProfileEditorLoad.load(viejo, containerMpeg4, capabilities)
        assertTrue(abierto.effects.isNotEmpty())
        assertEquals(ContainerId.MPEG4.name, abierto.containerId)
    }
}
