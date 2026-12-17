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

    companion object {
        /** Todos los efectos que la app sabe procesar, apagados. */
        fun defaults(): List<EffectSettings> = listOf(Equalizer(), Limiter())

        fun hasAnyEnabled(effects: List<EffectSettings>): Boolean = effects.any { it.enabled }
    }
}
