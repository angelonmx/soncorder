package com.angelonmx.soncorder.updates

import android.content.Context
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Preferencias del buscador de actualizaciones: si se busca al abrir la app y
 * cual fue la ultima comprobacion. La casilla de Ajustes escribe la misma
 * clave, asi que se puede cambiar desde los dos lados.
 */
@Singleton
class UpdatePrefs @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    private val prefs get() = PreferenceManager.getDefaultSharedPreferences(context)

    var checkOnStart: Boolean
        get() = prefs.getBoolean(KEY_CHECK_ON_START, true)
        set(value) = prefs.edit().putBoolean(KEY_CHECK_ON_START, value).apply()

    var lastCheckAt: Long
        get() = prefs.getLong(KEY_LAST_CHECK_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CHECK_AT, value).apply()

    companion object {
        const val KEY_CHECK_ON_START = "check_updates_on_start"
        private const val KEY_LAST_CHECK_AT = "updates_last_check_at"
    }
}
