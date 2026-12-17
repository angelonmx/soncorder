package com.angelonmx.soncorder.updates

import org.json.JSONObject

/**
 * Lo que publica `updates/full.json` en el repositorio.
 *
 * Es un archivo pequeno y estatico: la app lo descarga, compara `versionCode`
 * y, si hay algo nuevo, se queda con el APK de su arquitectura. No se consulta
 * la API de GitHub, asi que no hace falta token ni hay limite de peticiones.
 *
 * Las notas van por idioma ("es", "en") y son lineas para ensenar en la
 * pantalla de actualizaciones.
 */
data class UpdateManifest(
    val schema: Int,
    val applicationId: String,
    val edition: String,
    val versionName: String,
    val versionCode: Int,
    val publishedAt: String,
    val minSdk: Int,
    val notes: Map<String, List<String>>,
    val apks: List<UpdateApk>,
) {

    companion object {

        fun parse(text: String): UpdateManifest? = runCatching {
            val json = JSONObject(text)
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
            UpdateManifest(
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
        }.getOrNull()
    }
}

/** Un APK del manifiesto, con su huella. */
data class UpdateApk(
    val abi: String,
    val url: String,
    val sha256: String,
    val size: Long,
)

/** La actualizacion elegida para este telefono. */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val publishedAt: String,
    val notes: Map<String, List<String>>,
    val apk: UpdateApk,
)

/** Lo que puede salir mal al buscar o descargar. */
enum class UpdateFailure {
    Network,
    Server,
    NotForThisApp,
    NotNewer,
    NoApk,
    BadDownload,
    BadHash,
    BadSignature,
}

/** Arquitecturas, con el nombre canonico que usa el manifiesto. */
object ApkAbi {

    fun canonical(abi: String): String = when (abi.trim().lowercase()) {
        "arm64", "arm64-v8a", "aarch64" -> "arm64-v8a"
        "arm", "armv7", "armv7a", "armeabi", "armeabi-v7a" -> "armeabi-v7a"
        "x86_64", "x86-64" -> "x86_64"
        "x86", "i686" -> "x86"
        "universal", "all" -> "universal"
        else -> abi.trim().lowercase()
    }

    fun normalize(abis: Iterable<String>): Set<String> {
        val out = linkedSetOf<String>()
        for (raw in abis) {
            val abi = canonical(raw)
            if (abi.isNotEmpty()) out += abi
        }
        return out
    }

    /** Lo que se ensena: la arquitectura del APK, o "universal" si trae varias. */
    fun label(abis: Set<String>): String = when {
        abis.isEmpty() -> ""
        abis.size == 1 && abis.first() != "universal" -> abis.first()
        else -> "universal"
    }

    /**
     * Elige el APK que le toca a este telefono: primero el de su arquitectura
     * exacta, y si no hay, el universal.
     */
    fun choose(apks: List<UpdateApk>, supportedAbis: List<String>): UpdateApk? {
        val device = supportedAbis.map { canonical(it) }
        for (abi in device) {
            apks.firstOrNull { canonical(it.abi) == abi }?.let { return it }
        }
        return apks.firstOrNull { canonical(it.abi) == "universal" }
    }
}
