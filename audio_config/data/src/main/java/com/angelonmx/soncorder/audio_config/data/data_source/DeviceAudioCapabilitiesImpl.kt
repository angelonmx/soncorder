package com.angelonmx.soncorder.audio_config.data.data_source

import android.content.Context
import android.content.Context.AUDIO_SERVICE
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import com.angelonmx.soncorder.audio_config.domain.impl.AudioSourceOption
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.CodecId
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import java.util.SortedSet
import javax.inject.Inject

class DeviceAudioCapabilitiesImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DeviceAudioCapabilities {

    /**
     * sample rates supported by device. There is also a separate thing which is
     * sample rates supported by various codecs.
     */
    override val sampleRatesSupportedByDevice: SortedSet<Int> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            (context.getSystemService(AUDIO_SERVICE) as AudioManager)
                .getDevices(AudioManager.GET_DEVICES_INPUTS)
                .firstOrNull()
                ?.sampleRates
                ?.toSortedSet()
                ?.let {
                    // if empty, means the device supports arbitrary values with resampling.
                    // we will just stick to some standard ones
                    if (it.isEmpty()) null else it
                }
        } else {
            null
        }) ?: sortedSetOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000)

    /**
     * Pregunta al sistema si hay un codificador para ese tipo de audio. Antes
     * solo se miraban las frecuencias de muestreo, y por eso se ofrecian
     * formatos que el telefono no sabia grabar.
     */
    private fun hasEncoder(mime: String): Boolean = runCatching {
        android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
            .codecInfos
            .any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
    }.getOrDefault(false)

    override val codecs = buildList {
        fun addIfHasSupportedSampleRates(codec: Codec<*>) {
            val modified = codec.copy(
                supportedSampleRates = codec.supportedSampleRates
                    .intersect(sampleRatesSupportedByDevice).toList()
            )

            if (modified.supportedSampleRates.isNotEmpty()) {
                add(modified)
            }
        }

        // todo: check support some other way too

        addIfHasSupportedSampleRates(codecAmrNb)

        addIfHasSupportedSampleRates(
            Codec(
                id = CodecId.AMR_WB,
                MediaRecorder.AudioEncoder.AMR_WB,
                "AMR Wideband",
                //true,
                supportedSampleRates = listOf(16_000),

                resolutionOptions = BitRateSettingType.BitRateDiscreteValues(
                    bitRateOptions = listOf(
                        6.6f,
                        8.85f,
                        12.65f,
                        14.25f,
                        15.85f,
                        18.25f,
                        19.85f,
                        23.05f,
                        23.85f
                    ),
                    default = 23.85f,
                ),
                //supportsStereo = false,
            )
        )

        // todo: vbr, cbr, etc?
        if (hasEncoder("audio/mp4a-latm")) addIfHasSupportedSampleRates(
            Codec(
                id = CodecId.AAC,
                MediaRecorder.AudioEncoder.AAC,
                "AAC-LC",
                //true,
                supportedSampleRates = listOf(
                    8000,
                    11025,
                    12000,
                    16000,
                    22050,
                    24000,
                    32000,
                    44100,
                    48000
                ),
                resolutionOptions = BitRateSettingType.None,
            )
        )

        if (hasEncoder("audio/mp4a-latm")) addIfHasSupportedSampleRates(
            Codec(
                id = CodecId.HE_AAC,
                MediaRecorder.AudioEncoder.HE_AAC,
                "HE-AAC",
                //true,
                supportedSampleRates = listOf(
                    8000,
                    11025,
                    12000,
                    16000,
                    22050,
                    24000,
                    32000,
                    44100,
                    48000
                ),
                resolutionOptions = BitRateSettingType.None,
            )
        )

        if (hasEncoder("audio/mp4a-latm")) addIfHasSupportedSampleRates(
            Codec(
                id = CodecId.AAC_ELD,
                MediaRecorder.AudioEncoder.AAC_ELD,
                "AAC-ELD",
                //true,
                supportedSampleRates = listOf(16000, 22050, 24000, 32000, 44100, 48000),
                resolutionOptions = BitRateSettingType.None,
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasEncoder("audio/opus")) {

            addIfHasSupportedSampleRates(
                Codec(
                    id = CodecId.OPUS,
                    MediaRecorder.AudioEncoder.OPUS,
                    "Opus",
                    //Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                    // https://hydrogenaud.io/index.php/topic,115663.0.html
                    supportedSampleRates = listOf(8000, 12000, 16000, 24000, 48000),
                    resolutionOptions = BitRateSettingType.BitRateContinuousRange(
                        min = 6f,
                        max = 510f,
                        default = 128f,
                    ),
                )
            )
        }


        // MP3: lo codifica la propia app (Shine), no depende del telefono
        add(
            Codec(
                id = CodecId.MP3,
                value = -2,
                displayName = "MP3",
                supportedSampleRates = listOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000),
                resolutionOptions = BitRateSettingType.BitRateContinuousRange(
                    min = 32f,
                    max = 320f,
                    default = 192f,
                ),
            )
        )

        addIfHasSupportedSampleRates(
            Codec(
                id = CodecId.PCM,
                value = -1,
                displayName = "PCM",
                //isSupportedByDevice = true,
                supportedSampleRates = listOf(
                    8000,
                    11025,
                    12000,
                    16000,
                    22050,
                    24000,
                    32000,
                    44100,
                    48000
                ),
                resolutionOptions = BitRateSettingType.BitDepthDiscreteValues(
                    availableOptions = PcmBitDepthOption.entries.map { it as BitDepthOption },
                    default = PcmBitDepthOption.PCM_16BIT_INT,
                ),
            )
        )

    }

    override val codecById = codecs.associateBy { it.id }

    // todo remove
    override val codecByValue = codecs.associateBy { it.value }

    override val containers = buildList {
        val supportedCodecs = codecs.map { it.id }.toSet()

        fun addIfHasSupportedCodecs(container: Container) {
            val modified = container.copy(
                supportedCodecIds = container.supportedCodecIds
                    .intersect(supportedCodecs).toList()
            )
            if (modified.supportedCodecIds.isNotEmpty()) {
                add(modified)
            }
        }

        addIfHasSupportedCodecs(container3gpp)

        addIfHasSupportedCodecs(
            Container(
                id = ContainerId.MP3,
                value = -2,
                displayName = "MP3", mimeType = "audio/mpeg",
                supportedCodecIds = listOf(CodecId.MP3)
            )
        )

        addIfHasSupportedCodecs(
            Container(
                id = ContainerId.MPEG4,
                MediaRecorder.OutputFormat.MPEG_4,
                "MPEG4", "audio/mp4",
                listOf(CodecId.AAC, CodecId.HE_AAC, CodecId.AAC_ELD)
            )
        )

        addIfHasSupportedCodecs(
            Container(
                id = ContainerId.AAC_ADTS,
                MediaRecorder.OutputFormat.AAC_ADTS,
                "AAC ADTS", "audio/aac-adts",
                listOf(
                    CodecId.AAC,
                    // todo fix and bring back
                    // CodecId.HE_AAC,
                    // CodecId.AAC_ELD,
                )
            )
        )

        addIfHasSupportedCodecs(
            Container(
                id = ContainerId.AMR_NB,
                MediaRecorder.OutputFormat.AMR_NB,
                "AMR Narrowband", "audio/amr",
                listOf(CodecId.AMR_NB)
            )
        )

        addIfHasSupportedCodecs(
            Container(
                id = ContainerId.AMR_WB,
                MediaRecorder.OutputFormat.AMR_WB,
                "AMR Wideband", "audio/amr-wb",
                listOf(CodecId.AMR_WB)
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            addIfHasSupportedCodecs(
                Container(
                    id = ContainerId.OGG,
                    MediaRecorder.OutputFormat.OGG,
                    "OGG", "audio/ogg",
                    listOf(CodecId.OPUS)
                )
            )
        }

        addIfHasSupportedCodecs(
            Container(
                id = ContainerId.WAV,
                value = -1,
                displayName = "WAV", mimeType = "audio/x-wav",
                supportedCodecIds = listOf(CodecId.PCM)
            )
        )
    }

    override val containersMap = containers.associateBy {
        it.value
    }

    override val audioSourceOptions = buildList {
        // todo: localize
        addAll(
            listOf(
                defaultAudioSource,
                AudioSourceOption(
                    MediaRecorder.AudioSource.MIC,
                    "Micrófono",
                    "Entrada de micrófono normal. El teléfono puede aplicar algo de procesamiento"
                ),
                AudioSourceOption(
                    MediaRecorder.AudioSource.CAMCORDER,
                    "Cámara de video",
                    "Entrada pensada para grabar video. Si el teléfono tiene varios micrófonos, usa el de la misma orientación que la cámara"
                ),
                AudioSourceOption(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    "Reconocimiento de voz",
                    "Ajustada para reconocimiento de voz"
                ),
                AudioSourceOption(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    "Comunicación de voz",
                    "Ajustada para VoIP y similares. Aplica procesamiento como cancelación de eco o control de ganancia, según el fabricante"
                ),
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(AudioSourceOption(
                MediaRecorder.AudioSource.VOICE_PERFORMANCE,
                "Voz para actuación",
                "Latencia reducida"
            ))
        }

        // todo: check if phone supports.
        // todo: make sure default is used if updating from prev version were this
        //  was available
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Si el telefono no tiene la via sin procesar, Android graba con la
            // entrada predeterminada sin avisar. Se pregunta al sistema para
            // poder decirlo en la descripcion de la fuente.
            val soportaSinProcesar = runCatching {
                (context.getSystemService(AUDIO_SERVICE) as AudioManager)
                    .getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
            }.getOrNull() == "true"
            add(
                AudioSourceOption(
                    MediaRecorder.AudioSource.UNPROCESSED,
                    "Sin procesar",
                    if (soportaSinProcesar) {
                        "Este teléfono sí da la vía sin procesar: la grabación no pasa por la ganancia automática, la supresión de ruido ni la cancelación de eco del sistema"
                    } else {
                        "Este teléfono no reporta la vía sin procesar. Si no la tiene, Android graba con el micrófono predeterminado, que sí puede procesar el audio"
                    }
                )
            )
        }
    }


    companion object {
        val container3gpp = Container(
            id = ContainerId.THREE_GPP,
            MediaRecorder.OutputFormat.THREE_GPP,
            "3GPP", "audio/3gpp",
            listOf(CodecId.AAC, CodecId.HE_AAC, CodecId.AAC_ELD, CodecId.AMR_NB, CodecId.AMR_WB)
        )

        val codecAmrNb = Codec(
            id = CodecId.AMR_NB,
            MediaRecorder.AudioEncoder.AMR_NB,
            "AMR Narrowband",
            // todo: intersect with device supported sample rates
            supportedSampleRates = listOf(8_000),
            resolutionOptions = BitRateSettingType.BitRateDiscreteValues(
                default = 12.20f,
                bitRateOptions = listOf(4.75f, 5.15f, 5.90f, 6.70f, 7.40f, 7.95f, 10.20f, 12.20f),
            ),

            //supportsStereo = false,
        )

        val defaultAudioSource = AudioSourceOption(
            MediaRecorder.AudioSource.DEFAULT,
            "Predeterminada",
            "Entrada de audio predeterminada. El teléfono puede aplicar algo de procesamiento"
        )
    }

}
