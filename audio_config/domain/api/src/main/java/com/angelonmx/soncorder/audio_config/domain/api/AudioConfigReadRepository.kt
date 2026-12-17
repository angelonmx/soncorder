package com.angelonmx.soncorder.audio_config.domain.api

import com.angelonmx.soncorder.entities.audio_settings.SettingsState
import kotlinx.coroutines.flow.StateFlow

interface AudioConfigReadRepository {

    val state: StateFlow<SettingsState<*>>

}
