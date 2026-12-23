package com.angelonmx.soncorder.profiles.data

import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.audio.input.InputDevicePreference
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Formato de los perfiles: JSON. Se usa igual para guardarlos en la app,
 * para exportar uno solo (.scp) y para la copia de seguridad completa (.scbk).
 */
object ProfileJson {

    private const val KEY_ID = "id"
    private const val KEY_NAME = "name"
    private const val KEY_CONTAINER = "containerId"
    private const val KEY_CODEC = "codecId"
    private const val KEY_SAMPLE_RATE = "sampleRate"
    private const val KEY_BIT_RATE = "bitRateKbps"
    private const val KEY_BIT_DEPTH = "bitDepth"
    private const val KEY_CHANNELS = "channels"
    private const val KEY_AUDIO_SOURCE = "audioSource"
    private const val KEY_INPUT_DEVICE = "inputDevice"
    private const val KEY_BUILT_IN = "builtIn"
    private const val KEY_EFFECTS = "effects"

    private const val EFFECT_TYPE = "type"
    private const val EFFECT_ENABLED = "enabled"
    private const val TYPE_EQUALIZER = "equalizer"
    private const val TYPE_LIMITER = "limiter"
    private const val TYPE_HIGH_PASS = "highPass"
    private const val TYPE_COMPRESSOR = "compressor"
    private const val TYPE_AUTO_GAIN = "autoGain"
    private const val TYPE_DE_ESSER = "deEsser"
    private const val TYPE_NOISE_GATE = "noiseGate"
    private const val TYPE_SILENCE_REMOVER = "silenceRemover"
    private const val TYPE_SATURATION = "saturation"
    private const val TYPE_VOICE_COMPRESSOR = "voiceCompressor"

    fun toJson(profile: RecordingProfile): JSONObject = JSONObject().apply {
        put(KEY_ID, profile.id)
        put(KEY_NAME, profile.name)
        put(KEY_CONTAINER, profile.containerId)
        put(KEY_CODEC, profile.codecId)
        put(KEY_SAMPLE_RATE, profile.sampleRate)
        put(KEY_BIT_RATE, profile.bitRateKbps?.toDouble() ?: JSONObject.NULL)
        put(KEY_BIT_DEPTH, profile.bitDepth ?: JSONObject.NULL)
        put(KEY_CHANNELS, profile.channels.name)
        put(KEY_AUDIO_SOURCE, profile.audioSource)
        put(KEY_INPUT_DEVICE, profile.inputDevicePreference.name)
        put(KEY_BUILT_IN, profile.builtIn)
        put(KEY_EFFECTS, effectsToJson(profile.effects))
    }

    fun fromJson(json: JSONObject): RecordingProfile? {
        val name = json.optString(KEY_NAME).takeIf { it.isNotBlank() } ?: return null
        val container = json.optString(KEY_CONTAINER).takeIf { it.isNotBlank() } ?: return null
        val codec = json.optString(KEY_CODEC).takeIf { it.isNotBlank() } ?: return null

        return RecordingProfile(
            id = json.optString(KEY_ID).takeIf { it.isNotBlank() }
                ?: java.util.UUID.randomUUID().toString(),
            name = RecordingProfile.sanitizeName(name),
            containerId = container,
            codecId = codec,
            sampleRate = json.optInt(KEY_SAMPLE_RATE, 48_000),
            bitRateKbps = if (json.isNull(KEY_BIT_RATE)) null else json.optDouble(KEY_BIT_RATE).toFloat(),
            bitDepth = if (json.isNull(KEY_BIT_DEPTH)) null else json.optString(KEY_BIT_DEPTH),
            channels = runCatching {
                AudioChannels.valueOf(json.optString(KEY_CHANNELS, AudioChannels.MONO.name))
            }.getOrDefault(AudioChannels.MONO),
            audioSource = json.optInt(KEY_AUDIO_SOURCE, 1),
            inputDevice = InputDevicePreference.fromName(json.optString(KEY_INPUT_DEVICE)).name,
            effects = effectsFromJson(json.optJSONArray(KEY_EFFECTS)),
            // el perfil de fabrica tiene que seguir siendo de fabrica al
            // recargarlo: si no, se puede borrar y la migracion no lo encuentra
            builtIn = json.optBoolean(KEY_BUILT_IN, false),
        )
    }

    private fun effectsToJson(effects: List<EffectSettings>): JSONArray {
        val array = JSONArray()
        for (effect in effects) {
            when (effect) {
                is EffectSettings.Equalizer -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_EQUALIZER)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("preampDb", effect.preampDb.toDouble())
                    put("gains", JSONArray(effect.gainsDb.map { it.toDouble() }))
                })

                is EffectSettings.Limiter -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_LIMITER)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("thresholdDb", effect.thresholdDb.toDouble())
                    put("releaseMs", effect.releaseMs)
                })

                is EffectSettings.HighPass -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_HIGH_PASS)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("cutoffHz", effect.cutoffHz.toDouble())
                })

                is EffectSettings.Compressor -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_COMPRESSOR)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("thresholdDb", effect.thresholdDb.toDouble())
                    put("ratio", effect.ratio.toDouble())
                    put("attackMs", effect.attackMs)
                    put("releaseMs", effect.releaseMs)
                    put("makeupDb", effect.makeupDb.toDouble())
                })

                is EffectSettings.AutoGain -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_AUTO_GAIN)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("targetDb", effect.targetDb.toDouble())
                    put("maxGainDb", effect.maxGainDb.toDouble())
                    put("speedMs", effect.speedMs)
                })

                is EffectSettings.DeEsser -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_DE_ESSER)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("centerHz", effect.centerHz.toDouble())
                    put("thresholdDb", effect.thresholdDb.toDouble())
                    put("ratio", effect.ratio.toDouble())
                })

                is EffectSettings.NoiseGate -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_NOISE_GATE)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("thresholdDb", effect.thresholdDb.toDouble())
                    put("depthDb", effect.depthDb.toDouble())
                    put("attackMs", effect.attackMs)
                    put("releaseMs", effect.releaseMs)
                })

                is EffectSettings.SilenceRemover -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_SILENCE_REMOVER)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("thresholdDb", effect.thresholdDb.toDouble())
                    put("holdMs", effect.holdMs)
                })

                is EffectSettings.Saturation -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_SATURATION)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("driveDb", effect.driveDb.toDouble())
                    put("mixPercent", effect.mixPercent)
                })

                is EffectSettings.VoiceCompressor -> array.put(JSONObject().apply {
                    put(EFFECT_TYPE, TYPE_VOICE_COMPRESSOR)
                    put(EFFECT_ENABLED, effect.enabled)
                    put("thresholdDb", effect.thresholdDb.toDouble())
                    put("ratio", effect.ratio.toDouble())
                    put("attackMs", effect.attackMs)
                    put("releaseMs", effect.releaseMs)
                    put("makeupDb", effect.makeupDb.toDouble())
                })
            }
        }
        return array
    }

    private fun effectsFromJson(array: JSONArray?): List<EffectSettings> {
        if (array == null) return EffectSettings.defaults()

        var equalizer: EffectSettings.Equalizer? = null
        var limiter: EffectSettings.Limiter? = null
        var highPass: EffectSettings.HighPass? = null
        var compressor: EffectSettings.Compressor? = null
        var autoGain: EffectSettings.AutoGain? = null
        var deEsser: EffectSettings.DeEsser? = null
        var noiseGate: EffectSettings.NoiseGate? = null
        var silenceRemover: EffectSettings.SilenceRemover? = null
        var saturation: EffectSettings.Saturation? = null
        var voiceCompressor: EffectSettings.VoiceCompressor? = null

        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            when (item.optString(EFFECT_TYPE)) {
                TYPE_EQUALIZER -> {
                    val gainsArray = item.optJSONArray("gains")
                    val gains = buildList {
                        if (gainsArray != null) {
                            for (bandIndex in 0 until gainsArray.length()) {
                                add(gainsArray.optDouble(bandIndex, 0.0).toFloat())
                            }
                        }
                    }
                    equalizer = EffectSettings.Equalizer(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        gainsDb = gains.ifEmpty { EffectSettings.Equalizer.DEFAULT_GAINS },
                        preampDb = item.optDouble("preampDb", 0.0).toFloat(),
                    ).sanitized()
                }

                TYPE_LIMITER -> {
                    limiter = EffectSettings.Limiter(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        thresholdDb = item.optDouble("thresholdDb", -1.0).toFloat(),
                        releaseMs = item.optInt("releaseMs", 60),
                    ).sanitized()
                }

                TYPE_HIGH_PASS -> {
                    highPass = EffectSettings.HighPass(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        cutoffHz = item.optDouble("cutoffHz", 90.0).toFloat(),
                    ).sanitized()
                }

                TYPE_COMPRESSOR -> {
                    compressor = EffectSettings.Compressor(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        thresholdDb = item.optDouble("thresholdDb", -18.0).toFloat(),
                        ratio = item.optDouble("ratio", 3.0).toFloat(),
                        attackMs = item.optInt("attackMs", 10),
                        releaseMs = item.optInt("releaseMs", 150),
                        makeupDb = item.optDouble("makeupDb", 4.0).toFloat(),
                    ).sanitized()
                }

                TYPE_AUTO_GAIN -> {
                    autoGain = EffectSettings.AutoGain(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        targetDb = item.optDouble("targetDb", -18.0).toFloat(),
                        maxGainDb = item.optDouble("maxGainDb", 12.0).toFloat(),
                        speedMs = item.optInt("speedMs", 300),
                    ).sanitized()
                }

                TYPE_DE_ESSER -> {
                    deEsser = EffectSettings.DeEsser(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        centerHz = item.optDouble("centerHz", 7500.0).toFloat(),
                        thresholdDb = item.optDouble("thresholdDb", -24.0).toFloat(),
                        ratio = item.optDouble("ratio", 4.0).toFloat(),
                    ).sanitized()
                }

                TYPE_NOISE_GATE -> {
                    noiseGate = EffectSettings.NoiseGate(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        thresholdDb = item.optDouble("thresholdDb", -50.0).toFloat(),
                        depthDb = item.optDouble("depthDb", 12.0).toFloat(),
                        attackMs = item.optInt("attackMs", 5),
                        releaseMs = item.optInt("releaseMs", 150),
                    ).sanitized()
                }

                TYPE_SILENCE_REMOVER -> {
                    silenceRemover = EffectSettings.SilenceRemover(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        thresholdDb = item.optDouble("thresholdDb", -45.0).toFloat(),
                        holdMs = item.optInt("holdMs", 300),
                    ).sanitized()
                }

                TYPE_SATURATION -> {
                    saturation = EffectSettings.Saturation(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        driveDb = item.optDouble("driveDb", 3.0).toFloat(),
                        mixPercent = item.optInt("mixPercent", 30),
                    ).sanitized()
                }

                TYPE_VOICE_COMPRESSOR -> {
                    voiceCompressor = EffectSettings.VoiceCompressor(
                        enabled = item.optBoolean(EFFECT_ENABLED, false),
                        thresholdDb = item.optDouble("thresholdDb", -14.0).toFloat(),
                        ratio = item.optDouble("ratio", 2.0).toFloat(),
                        attackMs = item.optInt("attackMs", 3),
                        releaseMs = item.optInt("releaseMs", 90),
                        makeupDb = item.optDouble("makeupDb", 2.0).toFloat(),
                    ).sanitized()
                }
            }
        }

        return listOf(
            highPass ?: EffectSettings.HighPass(),
            noiseGate ?: EffectSettings.NoiseGate(),
            equalizer ?: EffectSettings.Equalizer(),
            deEsser ?: EffectSettings.DeEsser(),
            compressor ?: EffectSettings.Compressor(),
            autoGain ?: EffectSettings.AutoGain(),
            limiter ?: EffectSettings.Limiter(),
            silenceRemover ?: EffectSettings.SilenceRemover(),
            saturation ?: EffectSettings.Saturation(),
            voiceCompressor ?: EffectSettings.VoiceCompressor(),
        )
    }
}
