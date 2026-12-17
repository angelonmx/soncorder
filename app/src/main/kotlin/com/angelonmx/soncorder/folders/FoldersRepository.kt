package com.angelonmx.soncorder.folders

import android.content.Context
import com.angelonmx.soncorder.recording.StoragePaths
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Carpetas de grabaciones. El nombre se guarda aqui para que una carpeta
 * vacia siga existiendo; los archivos viven en MediaStore dentro de
 * Recordings/SonCorder/<carpeta>/.
 */
@Singleton
class FoldersRepository @Inject constructor(
    @param:ApplicationContext context: Context,
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _folders = MutableStateFlow(load())
    val folders: StateFlow<List<String>> = _folders.asStateFlow()

    /** Devuelve null si se creo, o el mensaje de error si no. */
    fun create(rawName: String): String? {
        val name = rawName.trim()
        if (!StoragePaths.isValidFolderName(name)) {
            return "Nombre de carpeta no valido"
        }
        if (_folders.value.any { it.equals(name, ignoreCase = true) }) {
            return "Ya existe una carpeta con ese nombre"
        }
        update(_folders.value + name)
        return null
    }

    fun rename(oldName: String, rawNewName: String): String? {
        val newName = rawNewName.trim()
        if (!StoragePaths.isValidFolderName(newName)) return "Nombre de carpeta no valido"
        if (_folders.value.none { it == oldName }) return "La carpeta no existe"
        if (_folders.value.any { it.equals(newName, ignoreCase = true) && it != oldName }) {
            return "Ya existe una carpeta con ese nombre"
        }
        update(_folders.value.map { if (it == oldName) newName else it })
        return null
    }

    fun delete(name: String) {
        update(_folders.value - name)
    }

    fun exists(name: String): Boolean =
        _folders.value.any { it.equals(name, ignoreCase = true) }

    /** Registra carpetas que aparecieron en las grabaciones (por si se borro el registro). */
    fun remember(names: Collection<String>) {
        val missing = names.filter { it.isNotBlank() && !exists(it) }
        if (missing.isEmpty()) return
        update(_folders.value + missing)
    }

    private fun update(newFolders: List<String>) {
        val clean = newFolders.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        _folders.value = clean
        prefs.edit().putString(KEY_FOLDERS, JSONArray(clean).toString()).apply()
    }

    private fun load(): List<String> {
        val raw = prefs.getString(KEY_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREFS_NAME = "soncorder_folders"
        const val KEY_FOLDERS = "folders"
    }
}
