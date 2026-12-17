package com.angelonmx.soncorder.backup

import android.content.Context
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.audio_config.domain.api.AudioConfigReadRepository
import com.angelonmx.soncorder.folders.FoldersRepository
import com.angelonmx.soncorder.profiles.data.ProfileJson
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.recorder.domain.settings.UserSettingsReadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exportacion e importacion de perfiles (.scp) y de la copia de seguridad
 * completa (.scbk). Todo va en JSON: ajustes, perfiles y nombres de carpetas.
 */
@Singleton
class BackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val profiles: ProfileRepository,
    private val folders: FoldersRepository,
    private val audioConfig: AudioConfigReadRepository,
    private val userSettings: UserSettingsReadRepository,
) {

    /** JSON de todos los perfiles, para exportarlos como conjunto. */
    fun exportProfilesJson(): String {
        val array = JSONArray()
        profiles.profiles.value.forEach { array.put(ProfileJson.toJson(it)) }
        return JSONObject().apply {
            put(KEY_KIND, KIND_PROFILES)
            put(KEY_VERSION, BACKUP_VERSION)
            put(KEY_EXPORTED_AT, timestamp())
            put(KEY_PROFILES, array)
        }.toString(2)
    }

    /** Importa perfiles y devuelve cuantos entraron, o el error. */
    fun importProfilesJson(raw: String): Result<Int> = runCatching {
        val root = JSONObject(raw)

        val array = when {
            root.has(KEY_PROFILES) -> root.getJSONArray(KEY_PROFILES)
            root.has("name") -> JSONArray().put(root)
            else -> error("El archivo no tiene perfiles")
        }

        val parsed = buildList {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { json ->
                    ProfileJson.fromJson(json)?.let { add(it) }
                }
            }
        }

        if (parsed.isEmpty()) error("No se encontró ningún perfil válido")
        profiles.addAll(parsed)
    }

    fun exportBackupJson(): String {
        val profileArray = JSONArray()
        profiles.profiles.value.forEach { profileArray.put(ProfileJson.toJson(it)) }

        val folderArray = JSONArray()
        folders.folders.value.forEach { folderArray.put(it) }

        val settingsState = audioConfig.state.value
        val settings = JSONObject().apply {
            put("audioSource", settingsState.audioSource)
            put("container", settingsState.outputFormat.id.name)
            put("codec", settingsState.encoder.id.name)
            put("sampleRate", settingsState.sampleRate)
            put("channels", settingsState.numOfChannels.name)

            val user = userSettings.userSettings.value
            put("stopOnLowBattery", user.stopOnLowBattery)
            put("stopOnLowStorage", user.stopOnLowStorage)
            put("pauseOnCall", user.pauseOnCall)
        }

        return JSONObject().apply {
            put(KEY_KIND, KIND_BACKUP)
            put(KEY_VERSION, BACKUP_VERSION)
            put(KEY_EXPORTED_AT, timestamp())
            put("appName", BuildConfig.BRAND_APP_FOLDER)
            put(KEY_PROFILES, profileArray)
            put(KEY_FOLDERS, folderArray)
            put(KEY_SETTINGS, settings)
        }.toString(2)
    }

    data class BackupResult(
        val profilesImported: Int,
        val foldersImported: Int,
    )

    fun importBackupJson(raw: String): Result<BackupResult> = runCatching {
        val root = JSONObject(raw)
        if (root.optString(KEY_KIND) != KIND_BACKUP) {
            error("El archivo no es una copia de seguridad")
        }

        val profilesImported = runCatching { importProfilesJson(raw).getOrThrow() }.getOrDefault(0)

        val folderArray = root.optJSONArray(KEY_FOLDERS) ?: JSONArray()
        var foldersImported = 0
        for (index in 0 until folderArray.length()) {
            val name = folderArray.optString(index)
            if (name.isNotBlank() && folders.create(name) == null) foldersImported++
        }

        BackupResult(profilesImported, foldersImported)
    }

    fun backupFileName(): String =
        "${BuildConfig.BRAND_APP_FOLDER}-copia-${stamp()}.${BuildConfig.BRAND_BACKUP_EXTENSION}"

    fun profilesFileName(): String =
        "${BuildConfig.BRAND_APP_FOLDER}-perfiles-${stamp()}.${BuildConfig.BRAND_PROFILE_EXTENSION}"

    private fun stamp(): String =
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date())

    private companion object {
        const val KEY_KIND = "kind"
        const val KEY_VERSION = "version"
        const val KEY_EXPORTED_AT = "exportedAt"
        const val KEY_PROFILES = "profiles"
        const val KEY_FOLDERS = "folders"
        const val KEY_SETTINGS = "settings"

        const val KIND_PROFILES = "soncorder-profiles"
        const val KIND_BACKUP = "soncorder-backup"
        const val BACKUP_VERSION = 1
    }
}
