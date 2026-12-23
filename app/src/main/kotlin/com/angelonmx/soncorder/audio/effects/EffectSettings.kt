package com.angelonmx.soncorder.audio.effects

/**
 * Ajustes de un efecto de audio. Cada perfil guarda los suyos, con su
 * interruptor y sus propios parametros. No hay ajustes globales.
 */
sealed class EffectSettings {

    abstract val enabled: Boolean

    /** Ecualizador de 8 bandas con ganancia por banda y preamplificacion. */
    data class Equalizer(
        override val enabled: Boolean = false,
        val gainsDb: List<Float> = DEFAULT_GAINS,
        val preampDb: Float = 0f,
    ) : EffectSettings() {

        fun sanitized(): Equalizer = copy(
            gainsDb = List(BANDS_HZ.size) { index ->
                (gainsDb.getOrElse(index) { 0f }).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
            },
            preampDb = preampDb.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB),
        )

        companion object {
            val BANDS_HZ = listOf(60f, 150f, 400f, 1000f, 2400f, 6000f, 12000f, 16000f)
            val BAND_LABELS = listOf(
                "60 Hz", "150 Hz", "400 Hz", "1 kHz",
                "2.4 kHz", "6 kHz", "12 kHz", "16 kHz",
            )
            const val MIN_GAIN_DB = -12f
            const val MAX_GAIN_DB = 12f
            const val MIN_PREAMP_DB = -12f
            const val MAX_PREAMP_DB = 12f
            val DEFAULT_GAINS = List(BANDS_HZ.size) { 0f }
        }
    }

    /** Limitador de picos: baja lo que pasa del umbral y libera poco a poco. */
    data class Limiter(
        override val enabled: Boolean = false,
        val thresholdDb: Float = -1f,
        val releaseMs: Int = 60,
    ) : EffectSettings() {

        fun sanitized(): Limiter = copy(
            thresholdDb = thresholdDb.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB),
            releaseMs = releaseMs.coerceIn(MIN_RELEASE_MS, MAX_RELEASE_MS),
        )

        companion object {
            const val MIN_THRESHOLD_DB = -12f
            const val MAX_THRESHOLD_DB = 0f
            const val MIN_RELEASE_MS = 10
            const val MAX_RELEASE_MS = 500
        }
    }

    /** Filtro paso alto: quita el retumbe de debajo de la voz. */
    data class HighPass(
        override val enabled: Boolean = false,
        val cutoffHz: Float = 90f,
    ) : EffectSettings() {

        fun sanitized(): HighPass = copy(cutoffHz = cutoffHz.coerceIn(MIN_HZ, MAX_HZ))

        companion object {
            const val MIN_HZ = 40f
            const val MAX_HZ = 300f
        }
    }

    /** Compresor: baja lo que pasa del umbral y empareja el volumen. */
    data class Compressor(
        override val enabled: Boolean = false,
        val thresholdDb: Float = -18f,
        val ratio: Float = 3f,
        val attackMs: Int = 10,
        val releaseMs: Int = 150,
        val makeupDb: Float = 4f,
    ) : EffectSettings() {

        fun sanitized(): Compressor = copy(
            thresholdDb = thresholdDb.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB),
            ratio = ratio.coerceIn(MIN_RATIO, MAX_RATIO),
            attackMs = attackMs.coerceIn(MIN_ATTACK_MS, MAX_ATTACK_MS),
            releaseMs = releaseMs.coerceIn(MIN_RELEASE_MS, MAX_RELEASE_MS),
            makeupDb = makeupDb.coerceIn(MIN_MAKEUP_DB, MAX_MAKEUP_DB),
        )

        companion object {
            const val MIN_THRESHOLD_DB = -48f
            const val MAX_THRESHOLD_DB = 0f
            const val MIN_RATIO = 1f
            const val MAX_RATIO = 20f
            const val MIN_ATTACK_MS = 1
            const val MAX_ATTACK_MS = 200
            const val MIN_RELEASE_MS = 20
            const val MAX_RELEASE_MS = 1000
            const val MIN_MAKEUP_DB = 0f
            const val MAX_MAKEUP_DB = 24f
        }
    }

    /** Control automatico de ganancia: lleva la voz a un nivel parejo. */
    data class AutoGain(
        override val enabled: Boolean = false,
        val targetDb: Float = -18f,
        val maxGainDb: Float = 12f,
        val speedMs: Int = 300,
    ) : EffectSettings() {

        fun sanitized(): AutoGain = copy(
            targetDb = targetDb.coerceIn(MIN_TARGET_DB, MAX_TARGET_DB),
            maxGainDb = maxGainDb.coerceIn(0f, MAX_MAX_GAIN_DB),
            speedMs = speedMs.coerceIn(MIN_SPEED_MS, MAX_SPEED_MS),
        )

        companion object {
            const val MIN_TARGET_DB = -36f
            const val MAX_TARGET_DB = -6f
            const val MAX_MAX_GAIN_DB = 24f
            const val MIN_SPEED_MS = 50
            const val MAX_SPEED_MS = 2000
        }
    }

    /** Desesibilizador: baja solo la banda de las eses. */
    data class DeEsser(
        override val enabled: Boolean = false,
        val centerHz: Float = 7500f,
        val thresholdDb: Float = -24f,
        val ratio: Float = 4f,
    ) : EffectSettings() {

        fun sanitized(): DeEsser = copy(
            centerHz = centerHz.coerceIn(MIN_HZ, MAX_HZ),
            thresholdDb = thresholdDb.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB),
            ratio = ratio.coerceIn(1f, 10f),
        )

        companion object {
            const val MIN_HZ = 4000f
            const val MAX_HZ = 11000f
            const val MIN_THRESHOLD_DB = -48f
            const val MAX_THRESHOLD_DB = 0f
        }
    }

    /**
     * Supresion de ruido: compuerta de banda ancha. Cuando el nivel baja del
     * umbral, se atenua el fondo [depthDb]; con voz no toca nada.
     */
    data class NoiseGate(
        override val enabled: Boolean = false,
        val thresholdDb: Float = -50f,
        val depthDb: Float = 12f,
        val attackMs: Int = 5,
        val releaseMs: Int = 150,
    ) : EffectSettings() {

        fun sanitized(): NoiseGate = copy(
            thresholdDb = thresholdDb.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB),
            depthDb = depthDb.coerceIn(0f, MAX_DEPTH_DB),
            attackMs = attackMs.coerceIn(1, 100),
            releaseMs = releaseMs.coerceIn(20, 2000),
        )

        companion object {
            const val MIN_THRESHOLD_DB = -80f
            const val MAX_THRESHOLD_DB = -20f
            const val MAX_DEPTH_DB = 60f
        }
    }

    /**
     * Eliminador de silencios: mientras no haya voz, la grabacion no escribe
     * nada, asi el archivo no tiene pausas largas. [holdMs] es cuanto silencio
     * se deja antes de cortar.
     */
    data class SilenceRemover(
        override val enabled: Boolean = false,
        val thresholdDb: Float = -45f,
        val holdMs: Int = 300,
    ) : EffectSettings() {

        fun sanitized(): SilenceRemover = copy(
            thresholdDb = thresholdDb.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB),
            holdMs = holdMs.coerceIn(MIN_HOLD_MS, MAX_HOLD_MS),
        )

        companion object {
            const val MIN_THRESHOLD_DB = -80f
            const val MAX_THRESHOLD_DB = -20f
            const val MIN_HOLD_MS = 100
            const val MAX_HOLD_MS = 2000
        }
    }

    /**
     * Saturacion suave: empuja la senal contra una curva suave y agrega
     * armonicos. Le da cuerpo y presencia a la voz sin subir el volumen, como
     * la etapa de entrada de un micro de estudio.
     */
    data class Saturation(
        override val enabled: Boolean = false,
        val driveDb: Float = 3f,
        val mixPercent: Int = 30,
    ) : EffectSettings() {

        fun sanitized(): Saturation = copy(
            driveDb = driveDb.coerceIn(MIN_DRIVE_DB, MAX_DRIVE_DB),
            mixPercent = mixPercent.coerceIn(MIN_MIX_PERCENT, MAX_MIX_PERCENT),
        )

        companion object {
            const val MIN_DRIVE_DB = 0f
            const val MAX_DRIVE_DB = 18f
            const val MIN_MIX_PERCENT = 0
            const val MAX_MIX_PERCENT = 100
        }
    }

    /**
     * Segunda etapa de compresion. Va despues del compresor normal y trabaja
     * mas suave y mas rapida, para emparejar la voz sin que se oiga bombeo.
     * Es la idea de las dos compresiones seguidas del audio de iPhone.
     */
    data class VoiceCompressor(
        override val enabled: Boolean = false,
        val thresholdDb: Float = -14f,
        val ratio: Float = 2f,
        val attackMs: Int = 3,
        val releaseMs: Int = 90,
        val makeupDb: Float = 2f,
    ) : EffectSettings() {

        fun sanitized(): VoiceCompressor = copy(
            thresholdDb = thresholdDb.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB),
            ratio = ratio.coerceIn(MIN_RATIO, MAX_RATIO),
            attackMs = attackMs.coerceIn(MIN_ATTACK_MS, MAX_ATTACK_MS),
            releaseMs = releaseMs.coerceIn(MIN_RELEASE_MS, MAX_RELEASE_MS),
            makeupDb = makeupDb.coerceIn(MIN_MAKEUP_DB, MAX_MAKEUP_DB),
        )

        companion object {
            const val MIN_THRESHOLD_DB = -48f
            const val MAX_THRESHOLD_DB = 0f
            const val MIN_RATIO = 1f
            const val MAX_RATIO = 20f
            const val MIN_ATTACK_MS = 1
            const val MAX_ATTACK_MS = 200
            const val MIN_RELEASE_MS = 20
            const val MAX_RELEASE_MS = 1000
            const val MIN_MAKEUP_DB = 0f
            const val MAX_MAKEUP_DB = 24f
        }
    }

    companion object {
        /** Todos los efectos que la app sabe procesar, apagados. */
        fun defaults(): List<EffectSettings> = listOf(
            HighPass(),
            NoiseGate(),
            Equalizer(),
            DeEsser(),
            Compressor(),
            AutoGain(),
            Limiter(),
            SilenceRemover(),
            Saturation(),
            VoiceCompressor(),
        )

        fun hasAnyEnabled(effects: List<EffectSettings>): Boolean = effects.any { it.enabled }
    }
}
