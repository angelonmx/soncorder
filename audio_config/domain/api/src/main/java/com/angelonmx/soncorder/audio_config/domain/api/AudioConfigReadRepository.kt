package com.angelonmx.soncorder.audio_config.domain.api

import com.angelonmx.soncorder.entities.audio_settings.SettingsState
import kotlinx.coroutines.flow.StateFlow

interface AudioConfigReadRepository {

    val state: StateFlow<SettingsState<*>>

    /**
     * Lee la configuracion guardada en este momento, sin pasar por el flujo.
     * El motor de grabacion usa esto para que un perfil recien aplicado se
     * grabe en su formato desde la primera grabacion, sin depender de que el
     * flujo ya se haya actualizado.
     */
    fun currentSettings(): SettingsState<*>

}
