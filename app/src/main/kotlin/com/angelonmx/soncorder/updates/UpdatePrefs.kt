package com.angelonmx.soncorder.updates

import android.content.Context
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lo que el buscador de actualizaciones recuerda entre aperturas.
 *
 * [checkOnStart] vive en las preferencias de siempre porque la casilla de
 * Ajustes escribe la misma clave, asi que se puede cambiar desde los dos
 * lados. Lo demas es de esta pantalla: la ultima comprobacion, la version que
 * el usuario dejo para despues y el APK que quedo descargado esperando el
 * permiso de instalar.
 */
@Singleton
class UpdatePrefs @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    private val prefs get() = PreferenceManager.getDefaultSharedPreferences(context)

    /** Si se busca una actualizacion al iniciar la aplicacion. */
    var checkOnStart: Boolean
        get() = prefs.getBoolean(KEY_CHECK_ON_START, true)
        set(value) = prefs.edit().putBoolean(KEY_CHECK_ON_START, value).apply()

    /** Milisegundos desde la ultima comprobacion que termino. Cero es nunca. */
    var lastCheckAt: Long
        get() = prefs.getLong(KEY_LAST_CHECK_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CHECK_AT, value).apply()

    /**
     * La version que el usuario dejo para despues con "Ahora no". La
     * comprobacion al iniciar la respeta; la busqueda manual, no: si alguien
     * pide buscar, quiere ver lo que hay.
     */
    var skippedVersionCode: Int
        get() = prefs.getInt(KEY_SKIPPED, 0)
        set(value) = prefs.edit().putInt(KEY_SKIPPED, value).apply()

    /** La version cuyo registro de cambios ya se leyo. Cero es nunca. */
    var lastSeenVersionCode: Int
        get() = prefs.getInt(KEY_LAST_SEEN, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_SEEN, value).apply()

    var pendingApkPath: String?
        get() = prefs.getString(KEY_PENDING_PATH, null)
        set(value) = prefs.edit().putString(KEY_PENDING_PATH, value).apply()

    var pendingVersionName: String
        get() = prefs.getString(KEY_PENDING_NAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PENDING_NAME, value).apply()

    var pendingVersionCode: Int
        get() = prefs.getInt(KEY_PENDING_CODE, 0)
        set(value) = prefs.edit().putInt(KEY_PENDING_CODE, value).apply()

    fun clearPending() {
        prefs.edit()
            .remove(KEY_PENDING_PATH)
            .remove(KEY_PENDING_NAME)
            .putInt(KEY_PENDING_CODE, 0)
            .apply()
    }

    fun clearSkip() {
        prefs.edit().remove(KEY_SKIPPED).apply()
    }

    companion object {
        const val KEY_CHECK_ON_START = "check_updates_on_start"
        private const val KEY_LAST_CHECK_AT = "updates_last_check_at"
        private const val KEY_SKIPPED = "updates_skipped_version_code"
        private const val KEY_LAST_SEEN = "updates_last_seen_version_code"
        private const val KEY_PENDING_PATH = "updates_pending_apk_path"
        private const val KEY_PENDING_NAME = "updates_pending_version_name"
        private const val KEY_PENDING_CODE = "updates_pending_version_code"
    }
}
