package com.angelonmx.soncorder.recording

import com.angelonmx.soncorder.audio.effects.EffectSettings
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lo que se eligio en el dialogo de inicio (nombre, carpeta y perfil) y que
 * necesita saber la capa de datos al crear el archivo y al grabar.
 */
@Singleton
class RecordingSetup @Inject constructor() {

    @Volatile
    var name: String? = null

    /** Carpeta destino. Cadena vacia = raiz de las grabaciones. */
    @Volatile
    var folder: String = ""

    @Volatile
    var profileId: String? = null

    @Volatile
    var effects: List<EffectSettings> = emptyList()

    val hasEffects: Boolean get() = EffectSettings.hasAnyEnabled(effects)

    fun update(name: String?, folder: String, profileId: String?, effects: List<EffectSettings>) {
        this.name = name
        this.folder = folder
        this.profileId = profileId
        this.effects = effects
    }

    fun clear() {
        name = null
        folder = ""
        profileId = null
        effects = emptyList()
    }
}
