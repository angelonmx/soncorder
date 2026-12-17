package com.angelonmx.soncorder.recording

import com.angelonmx.soncorder.BuildConfig

/**
 * Rutas donde viven las grabaciones dentro de MediaStore.
 * Recordings/SonCorder/<carpeta>/archivo.ext
 */
object StoragePaths {

    /** Nombre de la carpeta dentro de Recordings/, tomado de branding.properties. */
    val appFolder: String = BuildConfig.BRAND_APP_FOLDER.ifBlank { "SonCorder" }

    val baseRelativePath: String = "Recordings/$appFolder/"

    /** Ruta relativa completa para una carpeta (vacia = raiz). */
    fun relativePathFor(folder: String): String {
        val clean = folder.trim().trim('/')
        return if (clean.isEmpty()) baseRelativePath else baseRelativePath + clean + "/"
    }

    /** Nombre de carpeta a partir de una RELATIVE_PATH de MediaStore. */
    fun folderFromRelativePath(relativePath: String?): String {
        if (relativePath.isNullOrBlank()) return ""
        val normalized = relativePath.trim('/') + "/"
        if (!normalized.startsWith(baseRelativePath)) return ""
        return normalized.removePrefix(baseRelativePath).trim('/')
    }

    fun isValidFolderName(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || clean.length > 40) return false
        if (clean == "." || clean == "..") return false
        return clean.none { it in "\\/:*?\"<>|" }
    }
}
