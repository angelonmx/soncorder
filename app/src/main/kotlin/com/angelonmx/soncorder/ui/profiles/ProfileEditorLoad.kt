package com.angelonmx.soncorder.ui.profiles

import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.availableCodecs
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import kotlin.math.abs

/**
 * Lo que el editor muestra al abrir un perfil, calculado a partir de lo que
 * esta guardado. Vive aparte del fragmento para poder probarlo: la regla es
 * que ningun ajuste guardado se cambie solo por abrir el editor.
 */
object ProfileEditorLoad {

    private const val BIT_RATE_STEP_KBPS = 16f

    /** Opciones de calidad que ofrece el codificador, en orden. */
    fun resolutionOptions(codec: Codec<*>): List<Any> = when (val options = codec.resolutionOptions) {
        is BitRateSettingType.BitDepthDiscreteValues -> options.availableOptions
        is BitRateSettingType.BitRateDiscreteValues -> options.bitRateOptions
        is BitRateSettingType.BitRateContinuousRange -> continuousRates(options)
        is BitRateSettingType.BitRateValues -> listOf(options.default)
        BitRateSettingType.None -> listOf(Unit)
    }

    private fun continuousRates(
        options: BitRateSettingType.BitRateContinuousRange,
    ): List<Float> = buildList {
        var value = options.min
        while (value <= options.max) {
            add(value)
            value += BIT_RATE_STEP_KBPS
        }
    }

    /** Posicion de la calidad guardada en la lista del codificador. */
    fun resolutionPosition(codec: Codec<*>, profile: RecordingProfile): Int {
        val options = resolutionOptions(codec)
        if (options.isEmpty()) return 0

        val index = when (val config = codec.resolutionOptions) {
            is BitRateSettingType.BitDepthDiscreteValues -> options.indexOfFirst { option ->
                (option as? PcmBitDepthOption)?.name == profile.bitDepth
            }

            is BitRateSettingType.BitRateDiscreteValues -> {
                val saved = profile.bitRateKbps
                if (saved == null) -1 else closestIndex(options, saved)
            }

            is BitRateSettingType.BitRateContinuousRange -> {
                val saved = profile.bitRateKbps
                if (saved == null) -1 else closestIndex(options, saved)
            }

            // el codificador solo declara un valor: no hay nada que elegir
            is BitRateSettingType.BitRateValues -> 0
            BitRateSettingType.None -> 0
        }

        return if (index >= 0) index else 0
    }

    private fun closestIndex(options: List<Any>, saved: Float): Int {
        var bestIndex = -1
        var bestDistance = Float.MAX_VALUE
        options.forEachIndexed { index, option ->
            val value = option as? Float ?: return@forEachIndexed
            val distance = abs(value - saved)
            if (distance < bestDistance) {
                bestDistance = distance
                bestIndex = index
            }
        }
        return bestIndex
    }

    /**
     * Calidad que corresponde a esa posicion: (bitrate en kbps, nombre de la
     * profundidad). Si el codificador solo declara un valor por omision se
     * conserva el que tenia el perfil.
     */
    fun resolutionFor(
        codec: Codec<*>,
        profile: RecordingProfile,
        position: Int,
    ): Pair<Float?, String?> = when (val options = codec.resolutionOptions) {
        is BitRateSettingType.BitDepthDiscreteValues -> {
            val depth = options.availableOptions.getOrNull(position)
                ?: options.availableOptions.firstOrNull()
            null to ((depth as? PcmBitDepthOption)?.name ?: profile.bitDepth)
        }

        is BitRateSettingType.BitRateDiscreteValues ->
            (options.bitRateOptions.getOrNull(position) ?: options.default) to null

        is BitRateSettingType.BitRateContinuousRange -> {
            val rates = continuousRates(options)
            (rates.getOrNull(position) ?: options.min) to null
        }

        is BitRateSettingType.BitRateValues -> (profile.bitRateKbps ?: options.default) to null

        BitRateSettingType.None -> null to null
    }

    /** Frecuencias de muestreo que ofrecen el codificador y el telefono. */
    fun sampleRateOptions(codec: Codec<*>, capabilities: DeviceAudioCapabilities): List<Int> =
        codec.supportedSampleRates
            .intersect(capabilities.sampleRatesSupportedByDevice)
            .sorted()
            .ifEmpty { codec.supportedSampleRates.sorted() }

    /** La guardada si se puede; si no, la mas cercana que si se pueda. */
    fun sampleRate(
        codec: Codec<*>,
        capabilities: DeviceAudioCapabilities,
        profile: RecordingProfile,
    ): Int {
        val options = sampleRateOptions(codec, capabilities)
        if (options.isEmpty()) return profile.sampleRate
        if (profile.sampleRate in options) return profile.sampleRate
        return options.minByOrNull { abs(it - profile.sampleRate) } ?: options.first()
    }

    /**
     * El perfil tal como queda el editor al abrirlo: mismo formato, mismo
     * codificador, misma calidad y misma frecuencia que lo guardado.
     */
    fun load(
        profile: RecordingProfile,
        container: Container,
        capabilities: DeviceAudioCapabilities,
    ): RecordingProfile {
        val codecs = container.availableCodecs(capabilities)
        val codec = codecs.firstOrNull { it.id == profile.codec }
            ?: codecs.firstOrNull()
            ?: return profile

        val position = resolutionPosition(codec, profile)
        val (bitRate, bitDepth) = resolutionFor(codec, profile, position)

        return profile.copy(
            codecId = codec.id.name,
            sampleRate = sampleRate(codec, capabilities, profile),
            bitRateKbps = bitRate,
            bitDepth = bitDepth,
        )
    }
}
