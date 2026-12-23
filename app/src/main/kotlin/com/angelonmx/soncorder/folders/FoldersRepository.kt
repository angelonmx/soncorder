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
 *
 * La lista sale del disco, no de una lista guardada: [refresh] lee la carpeta
 * principal cada vez que se abre una pantalla que las usa, asi aparecen las
 * carpetas creadas fuera de la app, aunque esten vacias, y desaparecen las que
 * se movieron o se borraron fuera. Lo guardado en preferencias queda solo como
 * respaldo para cuando Android no deja leer el disco.
 */
@Singleton
class FoldersRepository @Inject constructor(
    @param:ApplicationContext context: Context,
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _folders = MutableStateFlow(load())
    val folders: StateFlow<List<String>> = _folders.asStateFlow()

    /**
     * Vuelve a leer las carpetas del disco. Se llama al abrir Carpetas, al
     * abrir el selector de carpeta y despues de crear, renombrar o borrar.
     */
    fun refresh() {
        val disk = RecordingFolderScanner.scan()
        val list: List<String> = if (disk == null) {
            // sin permiso para leer la raiz: se queda lo que ya se sabia
            _folders.value
        } else if (RecordingFolderScanner.hasFullAccess()) {
            // con acceso completo manda el disco, tambien para notar borrados
            disk
        } else {
            // lectura parcial: se suma lo que se ve, sin perder lo anterior
            (disk + _folders.value).distinct().sorted()
        }
        update(list)
    }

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

        refresh()
        val path = join(parent, name)
        if (exists(path) || RecordingFolderScanner.exists(path)) {
            return "Ya existe una carpeta con ese nombre"
        }
        if (!RecordingFolderScanner.create(path)) {
            return "No se pudo crear la carpeta en el teléfono"
        }
        update(_folders.value + path)
        return null
    }

    /** Crea una carpeta en la raiz. */
    fun create(rawName: String): String? = create("", rawName)

    fun rename(path: String, rawNewName: String): String? {
        val newName = rawNewName.trim()
        if (!StoragePaths.isValidFolderName(newName)) return "Nombre de carpeta no válido"

        refresh()
        if (!exists(path)) return "La carpeta no existe"

        val parent = path.substringBeforeLast('/', "")
        val newPath = join(parent, newName)
        if (newPath != path && (exists(newPath) || RecordingFolderScanner.exists(newPath))) {
            return "Ya existe una carpeta con ese nombre"
        }
        if (newPath != path && !RecordingFolderScanner.rename(path, newPath)) {
            return "No se pudo cambiar el nombre de la carpeta"
        }

        // el disco ya movio tambien las subcarpetas; se anota igual para que la
        // lista se vea bien en el acto
        update(
            _folders.value.map { existing ->
                when {
                    existing == path -> newPath
                    existing.startsWith("$path/") -> newPath + existing.removePrefix(path)
                    else -> existing
                }
            }
        )
        refresh()
        return null
    }

    fun delete(path: String) {
        refresh()
        if (hasChildren(path)) return
        if (!RecordingFolderScanner.delete(path)) return
        update(_folders.value.filterNot { it == path || it.startsWith("$path/") })
        refresh()
    }

    fun exists(path: String): Boolean =
        path.isBlank() || _folders.value.any { it.equals(path, ignoreCase = true) }

    /** Anota carpetas que aparecieron en las grabaciones, con sus carpetas de arriba. */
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
        if (clean == _folders.value) return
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
