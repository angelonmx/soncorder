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
 * Carpetas de grabaciones, con subcarpetas. Cada carpeta es una ruta relativa
 * dentro de Recordings/SonCorder/, por ejemplo "Cantos" o "Cantos/Pruebas".
 * Los nombres se guardan aqui para que una carpeta vacia siga existiendo.
 */
@Singleton
class FoldersRepository @Inject constructor(
    @param:ApplicationContext context: Context,
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _folders = MutableStateFlow(load())
    val folders: StateFlow<List<String>> = _folders.asStateFlow()

    /** Carpetas dentro de [parent]. La raiz es la cadena vacia. */
    fun childrenOf(parent: String): List<String> {
        val prefix = parent.trim('/')
        return _folders.value.filter { path ->
            if (prefix.isEmpty()) !path.contains('/')
            else path.startsWith("$prefix/") && !path.removePrefix("$prefix/").contains('/')
        }
    }

    fun hasChildren(path: String): Boolean = childrenOf(path).isNotEmpty()

    /** Crea una carpeta dentro de [parent]. Devuelve null si se creo, o el error. */
    fun create(parent: String, rawName: String): String? {
        val name = rawName.trim()
        if (!StoragePaths.isValidFolderName(name)) return "Nombre de carpeta no válido"

        val path = join(parent, name)
        if (_folders.value.any { it.equals(path, ignoreCase = true) }) {
            return "Ya existe una carpeta con ese nombre"
        }
        update(_folders.value + path)
        return null
    }

    /** Crea una carpeta en la raiz. */
    fun create(rawName: String): String? = create("", rawName)

    fun rename(path: String, rawNewName: String): String? {
        val newName = rawNewName.trim()
        if (!StoragePaths.isValidFolderName(newName)) return "Nombre de carpeta no válido"
        if (_folders.value.none { it == path }) return "La carpeta no existe"

        val parent = path.substringBeforeLast('/', "")
        val newPath = join(parent, newName)
        if (newPath != path && _folders.value.any { it.equals(newPath, ignoreCase = true) }) {
            return "Ya existe una carpeta con ese nombre"
        }

        // renombra tambien las subcarpetas
        update(
            _folders.value.map { existing ->
                when {
                    existing == path -> newPath
                    existing.startsWith("$path/") -> newPath + existing.removePrefix(path)
                    else -> existing
                }
            }
        )
        return null
    }

    fun delete(path: String) {
        update(_folders.value.filterNot { it == path || it.startsWith("$path/") })
    }

    fun exists(path: String): Boolean =
        path.isBlank() || _folders.value.any { it.equals(path, ignoreCase = true) }

    /**
     * Registra carpetas que aparecieron en las grabaciones (por si se borro el
     * registro). Se anotan tambien las carpetas de arriba, para que una
     * subcarpeta encontrada asi no quede fuera de la lista por no tener padre.
     */
    fun remember(paths: Collection<String>) {
        val wanted = buildList {
            for (path in paths) {
                var current = path.trim('/')
                while (current.isNotEmpty()) {
                    add(current)
                    current = current.substringBeforeLast('/', "")
                }
            }
        }
        val missing = wanted.filter { !exists(it) }.distinct()
        if (missing.isEmpty()) return
        update(_folders.value + missing)
    }

    private fun join(parent: String, name: String): String {
        val cleanParent = parent.trim('/')
        return if (cleanParent.isEmpty()) name else "$cleanParent/$name"
    }

    private fun update(newFolders: List<String>) {
        val clean = newFolders.map { it.trim('/') }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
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
