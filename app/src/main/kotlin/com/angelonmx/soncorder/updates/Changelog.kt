package com.angelonmx.soncorder.updates

import android.content.Context
import com.angelonmx.soncorder.BuildConfig
import org.json.JSONObject

/**
 * Los cambios de cada version, empaquetados en la app.
 *
 * "Ver cambios de esta version" no puede depender de la red: tiene que
 * funcionar recien instalada y sin conexion. Por eso el changelog viaja en
 * `assets/changelog.json` y no se descarga del mismo sitio que las
 * actualizaciones.
 */
data class ChangelogEntry(
    val versionName: String = "",
    val versionCode: Int = 0,
    val date: String = "",
    val notes: Map<String, List<String>> = emptyMap(),
)

object ChangelogStore {

    private const val ASSET = "changelog.json"

    fun all(context: Context): List<ChangelogEntry> = runCatching {
        val raw = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        val editions = JSONObject(raw).optJSONObject("editions") ?: return emptyList()
        val list = editions.optJSONArray(BuildConfig.UPDATE_EDITION) ?: return emptyList()
        buildList {
            for (index in 0 until list.length()) {
                val item = list.optJSONObject(index) ?: continue
                val notes = mutableMapOf<String, List<String>>()
                item.optJSONObject("notes")?.let { notesJson ->
                    for (key in notesJson.keys()) {
                        val array = notesJson.optJSONArray(key) ?: continue
                        notes[key] = (0 until array.length()).map { array.optString(it) }
                    }
                }
                add(
                    ChangelogEntry(
                        versionName = item.optString("versionName"),
                        versionCode = item.optInt("versionCode", 0),
                        date = item.optString("date"),
                        notes = notes,
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    /** La entrada de la version instalada, o la mas nueva si no esta. */
    fun current(context: Context): ChangelogEntry? {
        val all = all(context)
        return all.firstOrNull { it.versionCode == BuildConfig.VERSION_CODE }
            ?: all.firstOrNull { it.versionName == BuildConfig.VERSION_NAME }
            ?: all.firstOrNull()
    }

    /** Las notas de una entrada en el idioma pedido. */
    fun notes(entry: ChangelogEntry?, language: String): List<String> =
        entry?.let { UpdateManifestParser.localizedNotes(it.notes, language) }.orEmpty()
}

/**
 * El registro que se ensena una sola vez despues de instalar una version
 * nueva.
 *
 * La primera vez que la app abre en un aparato no hay nada que contar: se
 * apunta la version instalada y no se muestra nada. Si la version instalada
 * es mayor que la apuntada, es una actualizacion y se devuelve su entrada del
 * changelog. La marca se escribe cuando el usuario cierra el dialogo, no al
 * ensenarlo, para que un cierre forzado no se lleve el registro sin leer.
 */
object PostUpdateChangelog {

    fun pending(context: Context, prefs: UpdatePrefs): ChangelogEntry? {
        val seen = prefs.lastSeenVersionCode
        val current = BuildConfig.VERSION_CODE
        if (seen == 0) {
            // Una instalacion que viene de una version anterior no tiene marca
            // todavia. El sistema sabe si el paquete se actualizo alguna vez:
            // en una instalacion nueva las dos fechas coinciden; en una
            // actualizacion, la ultima es bastante posterior.
            if (wasUpdated(context)) return ChangelogStore.current(context)
            prefs.lastSeenVersionCode = current
            return null
        }
        if (current <= seen) {
            if (current < seen) prefs.lastSeenVersionCode = current
            return null
        }
        return ChangelogStore.current(context)
    }

    fun acknowledge(prefs: UpdatePrefs) {
        prefs.lastSeenVersionCode = BuildConfig.VERSION_CODE
    }

    private fun wasUpdated(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime - info.firstInstallTime > UPDATE_SLACK_MS
    }.getOrDefault(false)

    private const val UPDATE_SLACK_MS = 5 * 60 * 1000L
}
