package com.angelonmx.soncorder.folders

import android.os.Build
import android.os.Environment
import com.angelonmx.soncorder.recording.StoragePaths
import java.io.File

/**
 * Lee las carpetas que existen de verdad en el disco, dentro de la carpeta
 * principal de grabaciones. Las rutas son relativas a esa carpeta, igual que
 * en las grabaciones: "" es la raiz, "Cantos", "Cantos/Pruebas".
 */
object RecordingFolderScanner {

    /** Cuantos niveles de subcarpetas se leen. */
    private const val MAX_DEPTH = 6

    /** /storage/emulated/0/Recordings/<carpeta de la app> */
    fun root(): File = File(
        Environment.getExternalStorageDirectory(),
        StoragePaths.baseRelativePath.trim('/'),
    )

    /**
     * Todas las carpetas bajo la raiz, ordenadas. Devuelve null cuando la raiz
     * existe pero no se dejo leer: sin permiso, [File.listFiles] devuelve null
     * y una lista vacia se confundiria con "no hay carpetas".
     */
    fun scan(): List<String>? {
        val root = root()
        if (!root.exists()) return emptyList()
        if (!root.canRead()) return null
        val folders = mutableListOf<String>()
        walk(root, "", 0, folders)
        return folders.sorted()
    }

    private fun walk(dir: File, prefix: String, depth: Int, folders: MutableList<String>) {
        if (depth >= MAX_DEPTH) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (!child.isDirectory) continue
            if (child.name.startsWith(".")) continue
            val path = if (prefix.isEmpty()) child.name else prefix + "/" + child.name
            folders.add(path)
            walk(child, path, depth + 1, folders)
        }
    }

    /** Crea la carpeta en el disco. */
    fun create(folder: String): Boolean {
        val dir = File(root(), folder.trim('/'))
        return dir.isDirectory || dir.mkdirs()
    }

    /** Si la carpeta existe en el disco. */
    fun exists(folder: String): Boolean = File(root(), folder.trim('/')).isDirectory

    /** Renombra o mueve una carpeta, con lo que tenga dentro. */
    fun rename(from: String, to: String): Boolean {
        val source = File(root(), from.trim('/'))
        if (!source.isDirectory) return false
        val target = File(root(), to.trim('/'))
        target.parentFile?.mkdirs()
        return source.renameTo(target)
    }

    /** Borra una carpeta vacia. */
    fun delete(folder: String): Boolean {
        val dir = File(root(), folder.trim('/'))
        if (!dir.exists()) return true
        if (!dir.isDirectory) return false
        val content = dir.listFiles() ?: return false
        if (content.isNotEmpty()) return false
        return dir.delete()
    }

    /**
     * Si el telefono deja ver todas las carpetas, tambien las vacias creadas
     * fuera de la app. En Android 11 o mas nuevo eso necesita "acceso a todos
     * los archivos"; antes bastaba el permiso de almacenamiento.
     */
    fun hasFullAccess(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        return Environment.isExternalStorageManager()
    }
}
