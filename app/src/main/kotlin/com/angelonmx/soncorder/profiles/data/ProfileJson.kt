package com.angelonmx.soncorder.profiles.data

import com.angelonmx.soncorder.audio.effects.EffectSettings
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
    private const val KEY_BUILT_IN = "builtIn"
    private const val KEY_EFFECTS = "effects"

    private const val EFFECT_TYPE = "type"
    private const val EFFECT_ENABLED = "enabled"
    private const val TYPE_EQUALIZER = "equalizer"
    private const val TYPE_LIMITER = "limiter"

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
            effects = effectsFromJson(json.optJSONArray(KEY_EFFECTS)),
            builtIn = false,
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
            }
        }
        return array
    }

    private fun effectsFromJson(array: JSONArray?): List<EffectSettings> {
        if (array == null) return EffectSettings.defaults()

        var equalizer: EffectSettings.Equalizer? = null
        var limiter: EffectSettings.Limiter? = null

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
            }
        }

        return listOf(
            equalizer ?: EffectSettings.Equalizer(),
            limiter ?: EffectSettings.Limiter(),
        )
    }
}
