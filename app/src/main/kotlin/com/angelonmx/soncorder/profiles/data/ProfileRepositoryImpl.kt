package com.angelonmx.soncorder.profiles.data

import android.content.Context
import android.content.SharedPreferences
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import com.angelonmx.soncorder.profiles.domain.RecordingProfile.Companion.withValidFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    @param:ApplicationContext context: Context,
) : ProfileRepository {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _profiles = MutableStateFlow(withMissingBuiltIns(loadProfiles()))
    override val profiles: StateFlow<List<RecordingProfile>> = _profiles.asStateFlow()

    private val _selectedProfileId = MutableStateFlow(
        prefs.getString(KEY_SELECTED, null)
            ?.takeIf { id -> _profiles.value.any { it.id == id } }
            ?: _profiles.value.firstOrNull()?.id
    )
    override val selectedProfileId: StateFlow<String?> = _selectedProfileId.asStateFlow()

    init {
        // La cadena del perfil "Tipo Apple" cambio: se refresca ese perfil de
        // fabrica una sola vez, sin tocar los demas ni las copias del usuario.
        //
        // Se busca por nombre y no por la marca de fabrica: las versiones
        // anteriores guardaban todos los perfiles con builtIn en false, asi
        // que en un telefono que ya tenia la app la marca no servia de nada.
        if (prefs.getInt(KEY_BUILTINS_VERSION, 1) < BUILTINS_VERSION) {
            val nuevo = RecordingProfile.defaults()
                .firstOrNull { it.name == BUILTIN_TIPO_APPLE }
            if (nuevo != null) {
                val refrescados = _profiles.value.map { actual ->
                    if (actual.name == BUILTIN_TIPO_APPLE) {
                        actual.copy(
                            effects = nuevo.effects,
                            audioSource = nuevo.audioSource,
                            builtIn = true,
                        )
                    } else {
                        actual
                    }
                }
                update(refrescados)
            }
            prefs.edit().putInt(KEY_BUILTINS_VERSION, BUILTINS_VERSION).apply()
        }

        if (!prefs.getBoolean(KEY_SEEDED, false)) {
            persist(_profiles.value)
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
        }
        _selectedProfileId.value?.let { prefs.edit().putString(KEY_SELECTED, it).apply() }
    }

    override fun selectProfile(id: String) {
        if (_profiles.value.none { it.id == id }) return
        _selectedProfileId.value = id
        prefs.edit().putString(KEY_SELECTED, id).apply()
    }

    override fun save(profile: RecordingProfile) {
        val sanitized = profile.copy(name = RecordingProfile.sanitizeName(profile.name)).withValidFormat()
        val current = _profiles.value
        val index = current.indexOfFirst { it.id == sanitized.id }
        val updated = if (index >= 0) {
            current.toMutableList().apply { this[index] = sanitized }
        } else {
            current + sanitized
        }
        update(updated)
    }

    override fun delete(id: String) {
        val profile = _profiles.value.firstOrNull { it.id == id } ?: return
        if (profile.builtIn) return // los de fabrica no se borran
        val updated = _profiles.value.filterNot { it.id == id }
        if (updated.isEmpty()) return
        update(updated)
        if (_selectedProfileId.value == id) {
            selectProfile(updated.first().id)
        }
    }

    override fun duplicate(id: String): RecordingProfile? {
        val original = _profiles.value.firstOrNull { it.id == id } ?: return null
        val copy = original.copyWithName(nextCopyName(original.name))
        update(_profiles.value + copy)
        return copy
    }

    override fun replaceAll(profiles: List<RecordingProfile>): Int {
        val clean = profiles.map { it.copy(builtIn = false).withValidFormat() }.distinctBy { it.name }
        if (clean.isEmpty()) return 0
        update(clean)
        selectProfile(clean.first().id)
        return clean.size
    }

    override fun addAll(profiles: List<RecordingProfile>): Int {
        if (profiles.isEmpty()) return 0
        val current = _profiles.value.toMutableList()
        var added = 0
        for (profile in profiles) {
            val name = uniqueName(profile.name, current.map { it.name })
            current += profile.copyWithName(name)
            added++
        }
        update(current)
        return added
    }

    override fun getById(id: String): RecordingProfile? = _profiles.value.firstOrNull { it.id == id }

    override fun selectedProfile(): RecordingProfile? =
        _profiles.value.firstOrNull { it.id == _selectedProfileId.value } ?: _profiles.value.firstOrNull()

    private fun nextCopyName(original: String): String {
        val existing = _profiles.value.map { it.name }.toSet()
        var candidate = "$original (copia)"
        var counter = 2
        while (candidate in existing) {
            candidate = "$original (copia $counter)"
            counter++
        }
        return candidate
    }

    private fun uniqueName(name: String, existing: Collection<String>): String {
        if (name !in existing) return name
        var counter = 2
        while ("$name ($counter)" in existing) counter++
        return "$name ($counter)"
    }

    private fun update(newProfiles: List<RecordingProfile>) {
        _profiles.value = newProfiles
        persist(newProfiles)
    }

    private fun persist(profiles: List<RecordingProfile>) {
        val array = JSONArray()
        profiles.forEach { array.put(ProfileJson.toJson(it)) }
        prefs.edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    private fun loadProfiles(): List<RecordingProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return RecordingProfile.defaults()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.let { json ->
                        ProfileJson.fromJson(json)?.let { add(it.withValidFormat()) }
                    }
                }
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: RecordingProfile.defaults()
    }

    /**
     * Agrega los perfiles de fabrica que falten (por ejemplo uno nuevo de una
     * version posterior) sin tocar los que ya tiene el usuario.
     */
    private fun withMissingBuiltIns(profiles: List<RecordingProfile>): List<RecordingProfile> {
        val names = profiles.map { it.name }.toSet()
        val missing = RecordingProfile.defaults().filter { it.name !in names }
        return if (missing.isEmpty()) profiles else profiles + missing
    }

    private companion object {
        const val PREFS_NAME = "soncorder_profiles"
        const val KEY_PROFILES = "profiles"
        const val KEY_SELECTED = "selected_profile_id"
        const val KEY_SEEDED = "seeded_defaults"
        const val KEY_BUILTINS_VERSION = "builtins_version"
        const val BUILTINS_VERSION = 4
        const val BUILTIN_TIPO_APPLE = "Tipo Apple"
    }
}
