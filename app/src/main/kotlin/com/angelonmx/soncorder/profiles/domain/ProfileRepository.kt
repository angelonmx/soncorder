package com.angelonmx.soncorder.profiles.domain

import kotlinx.coroutines.flow.StateFlow

interface ProfileRepository {

    val profiles: StateFlow<List<RecordingProfile>>

    /** Id del perfil que se usara en la proxima grabacion. */
    val selectedProfileId: StateFlow<String?>

    fun selectProfile(id: String)

    fun save(profile: RecordingProfile)

    fun delete(id: String)

    fun duplicate(id: String): RecordingProfile?

    /** Reemplaza todos los perfiles (importacion). Devuelve cuantos entraron. */
    fun replaceAll(profiles: List<RecordingProfile>): Int

    /** Agrega perfiles sin borrar los que ya existen (importacion). */
    fun addAll(profiles: List<RecordingProfile>): Int

    fun getById(id: String): RecordingProfile?

    fun selectedProfile(): RecordingProfile?
}
