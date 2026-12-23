package com.angelonmx.soncorder.updates

import org.json.JSONObject

/**
 * Lo que publica `updates/full.json` en el repositorio.
 *
 * Es un archivo pequeno y estatico: la app lo descarga, compara `versionCode`
 * y, si hay algo nuevo, se queda con el APK de su arquitectura. No se consulta
 * la API de GitHub, asi que no hace falta token ni hay limite de peticiones.
 *
 * Las notas van por idioma ("es", "en") y son lineas para ensenar en el
 * dialogo de actualizacion.
 */
data class UpdateManifest(
    val schema: Int = 1,
    val applicationId: String = "",
    val edition: String = "",
    val versionName: String = "",
    val versionCode: Int = 0,
    val publishedAt: String = "",
    val minSdk: Int = 21,
    val notes: Map<String, List<String>> = emptyMap(),
    val apks: List<UpdateApk> = emptyList(),
)

/** Un APK concreto del manifiesto, ya con su huella. */
data class UpdateApk(
    val abi: String,
    val url: String,
    val sha256: String,
    val size: Long = 0L,
)

/** La actualizacion elegida para este telefono. */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val publishedAt: String,
    val notes: Map<String, List<String>>,
    val apk: UpdateApk,
)

/** Lo que puede salir mal al buscar, descargar o instalar. */
enum class UpdateFailure {
    Network,
    Server,
    InvalidManifest,
    WrongApplication,
    WrongEdition,
    NotNewer,
    Unsupported,
    NoApk,
    InvalidApk,
    Download,
    Checksum,
    Signature,
    Permission,
    Install,
    Unknown,
}

class UpdateException(
    val failure: UpdateFailure,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Las reglas del manifiesto, separadas de la red y de Android. Todo lo que
 * decide si una actualizacion es aceptable pasa por aqui.
 */
object UpdateManifestParser {

    fun parse(raw: String): UpdateManifest {
        val json = JSONObject(raw)
        val notes = mutableMapOf<String, List<String>>()
        json.optJSONObject("notes")?.let { notesJson ->
            for (key in notesJson.keys()) {
                val array = notesJson.optJSONArray(key) ?: continue
                notes[key] = (0 until array.length()).map { array.optString(it) }
            }
        }
        val apks = mutableListOf<UpdateApk>()
        val apksJson = json.optJSONArray("apks")
        if (apksJson != null) {
            for (index in 0 until apksJson.length()) {
                val item = apksJson.optJSONObject(index) ?: continue
                apks += UpdateApk(
                    abi = item.optString("abi"),
                    url = item.optString("url"),
                    sha256 = item.optString("sha256"),
                    size = item.optLong("size", 0L),
                )
            }
        }
        return UpdateManifest(
            schema = json.optInt("schema", 1),
            applicationId = json.optString("applicationId"),
            edition = json.optString("edition"),
            versionName = json.optString("versionName"),
            versionCode = json.optInt("versionCode", 0),
            publishedAt = json.optString("publishedAt"),
            minSdk = json.optInt("minSdk", 21),
            notes = notes,
            apks = apks,
        )
    }

    /**
     * Devuelve el primer problema, o null si el manifiesto sirve para esta
     * instalacion. [UpdateFailure.NotNewer] no es un error de formato: es la
     * respuesta normal de "ya estas al dia".
     */
    fun validate(
        manifest: UpdateManifest,
        currentVersionCode: Int,
        applicationId: String,
        edition: String,
        sdkInt: Int,
    ): UpdateFailure? {
        if (manifest.schema != 1) return UpdateFailure.InvalidManifest
        if (manifest.applicationId != applicationId) return UpdateFailure.WrongApplication
        if (manifest.edition != edition) return UpdateFailure.WrongEdition
        if (manifest.versionName.isBlank()) return UpdateFailure.InvalidManifest
        if (manifest.versionCode <= 0 || manifest.versionCode > 2_100_000_000) {
            return UpdateFailure.InvalidManifest
        }
        if (manifest.versionCode <= currentVersionCode) return UpdateFailure.NotNewer
        if (manifest.minSdk > sdkInt) return UpdateFailure.Unsupported
        if (manifest.apks.isEmpty()) return UpdateFailure.NoApk
        for (apk in manifest.apks) {
            if (apk.abi.isBlank()) return UpdateFailure.InvalidManifest
            if (!isHttps(apk.url)) return UpdateFailure.InvalidManifest
            if (!isSha256(apk.sha256)) return UpdateFailure.InvalidManifest
            if (apk.size < 0) return UpdateFailure.InvalidManifest
        }
        return null
    }

    /**
     * El APK que le toca a este telefono, en el orden en que Android declara
     * sus arquitecturas. Si no hay uno exacto, se usa el universal.
     */
    fun chooseApk(apks: List<UpdateApk>, supportedAbis: List<String>): UpdateApk? {
        val canonical = apks.map { it to ApkAbi.canonical(it.abi) }
        for (supported in supportedAbis) {
            val want = ApkAbi.canonical(supported)
            canonical.firstOrNull { it.second == want }?.let { return it.first }
        }
        return canonical.firstOrNull { it.second == "universal" }?.first
    }

    /** Una huella SHA-256 se escribe con 64 digitos hexadecimales. */
    fun isSha256(value: String): Boolean =
        value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** HTTPS y con host: no se acepta una URL relativa ni `file:`. */
    fun isHttps(value: String): Boolean {
        val url = value.trim()
        if (!url.startsWith("https://", ignoreCase = true)) return false
        return try {
            val uri = java.net.URI(url)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (e: Exception) {
            false
        }
    }

    /** El idioma que se ensena, con ingles y espanol como respaldo. */
    fun localizedNotes(notes: Map<String, List<String>>, language: String): List<String> {
        val key = language.lowercase().substringBefore('-').substringBefore('_')
        return notes[key]
            ?: notes["es"]
            ?: notes["en"]
            ?: notes.values.firstOrNull()
            ?: emptyList()
    }
}

/**
 * La arquitectura real de un APK.
 *
 * Un APK con una sola carpeta `lib/<abi>/` es la version de esa arquitectura;
 * uno con varias es el universal. Se mira el ZIP y no
 * `ApplicationInfo.nativeLibraryDir`, porque esa ruta solo dice donde Android
 * extrajo las librerias y no distingue una instalacion universal de una
 * especifica.
 */
object ApkAbi {

    /** El nombre canonico que usa el manifiesto para una arquitectura. */
    fun canonical(abi: String): String = when (abi.trim().lowercase()) {
        "arm64", "arm64-v8a", "aarch64" -> "arm64-v8a"
        "arm", "armv7", "armv7a", "armeabi", "armeabi-v7a" -> "armeabi-v7a"
        "x86_64", "x86-64" -> "x86_64"
        "x86", "i686" -> "x86"
        "universal", "all" -> "universal"
        else -> abi.trim().lowercase()
    }

    /** Las arquitecturas que declara un APK en sus entradas `lib/<abi>/...`. */
    fun fromEntries(names: Iterable<String>): Set<String> {
        val out = linkedSetOf<String>()
        for (raw in names) {
            val name = raw.replace('\\', '/')
            if (!name.startsWith("lib/")) continue
            val rest = name.removePrefix("lib/")
            val slash = rest.indexOf('/')
            // Solo `lib/<abi>/<archivo>`; una entrada suelta no es ABI.
            if (slash <= 0 || slash == rest.lastIndex) continue
            val abi = canonical(rest.substring(0, slash))
            if (abi.isNotEmpty()) out += abi
        }
        return out
    }

    /** Normaliza lo que venga del manifiesto, del ZIP o de la pantalla. */
    fun normalize(abis: Iterable<String>): Set<String> {
        val out = linkedSetOf<String>()
        for (raw in abis) {
            val abi = canonical(raw)
            if (abi.isNotEmpty()) out += abi
        }
        return out
    }

    /**
     * Lo que se ensena: la unica arquitectura del APK, o "universal" cuando
     * trae varias. Vacio si no se pudo leer.
     */
    fun label(abis: Set<String>): String = when {
        abis.isEmpty() -> ""
        abis.size == 1 && abis.first() != "universal" -> abis.first()
        else -> "universal"
    }

    /** Universal tambien cuando el manifiesto ya lo llama asi. */
    fun isUniversal(abis: Set<String>): Boolean =
        abis.size > 1 || "universal" in abis
}
