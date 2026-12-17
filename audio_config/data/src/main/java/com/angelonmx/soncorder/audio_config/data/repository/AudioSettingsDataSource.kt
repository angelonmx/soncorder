package com.angelonmx.soncorder.audio_config.data.repository

import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.SettingsState
import kotlinx.coroutines.flow.Flow

interface AudioSettingsDataSource {
    val settings: Flow<SettingsState<out BitRateSettingType>>

    /**
     * no validation, just reading
     */
    fun getCurrentSettingsState(): SettingsState<*>

    /**
     * no validation, just writing
     */
    // todo: make it async and datastore
    fun saveSettingsToDisk(settings: SettingsState<*>)
}
