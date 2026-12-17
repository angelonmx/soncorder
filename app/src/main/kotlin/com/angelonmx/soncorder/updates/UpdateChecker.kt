package com.angelonmx.soncorder.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.angelonmx.soncorder.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Busca, descarga y comprueba una actualizacion.
 *
 * Nada de lo que llega se instala a ciegas:
 *  1. el manifiesto tiene que ser de esta app;
 *  2. el APK tiene que ser mas nuevo que el instalado;
 *  3. su SHA-256 tiene que coincidir con el del manifiesto;
 *  4. su applicationId y su versionCode tienen que ser los del manifiesto;
 *  5. su certificado tiene que ser el mismo que el de la app instalada.
 * Si algo falla, no se abre el instalador.
 */
object UpdateChecker {

    private const val MAX_MANIFEST_BYTES = 512 * 1024
    private const val MAX_APK_BYTES = 300L * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    sealed interface Result {
        data class Available(val info: UpdateInfo) : Result
        data object UpToDate : Result
        data class Failed(val failure: UpdateFailure) : Result
    }

    /** Comprueba si hay version nueva. No lanza: todo error vuelve como resultado. */
    suspend fun check(context: Context): Result = withContext(Dispatchers.IO) {
        try {
            val manifest = fetchManifest()
                ?: return@withContext Result.Failed(UpdateFailure.Server)

            if (manifest.applicationId != BuildConfig.APPLICATION_ID) {
                return@withContext Result.Failed(UpdateFailure.NotForThisApp)
            }
            if (manifest.edition.isNotEmpty() && manifest.edition != BuildConfig.UPDATE_EDITION) {
                return@withContext Result.Failed(UpdateFailure.NotForThisApp)
            }

            val currentCode = currentVersionCode(context)
            if (manifest.versionCode <= currentCode) {
                return@withContext Result.UpToDate
            }

            val apk = ApkAbi.choose(manifest.apks, Build.SUPPORTED_ABIS.toList())
                ?: return@withContext Result.Failed(UpdateFailure.NoApk)

            Result.Available(
                UpdateInfo(
                    versionName = manifest.versionName,
                    versionCode = manifest.versionCode,
                    publishedAt = manifest.publishedAt,
                    notes = manifest.notes,
                    apk = apk,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.e(e, "No se pudo buscar actualizaciones")
            Result.Failed(UpdateFailure.Network)
        }
    }

    /**
     * Descarga el APK de la actualizacion y lo verifica. Devuelve el archivo
     * listo para instalar, o el motivo del fallo.
     */
    suspend fun download(context: Context, info: UpdateInfo): Result = withContext(Dispatchers.IO) {
        try {
            if (info.apk.size > MAX_APK_BYTES) {
                return@withContext Result.Failed(UpdateFailure.BadDownload)
            }

            val target = File(context.cacheDir, "soncorder-${info.versionCode}.apk")
            if (target.exists()) target.delete()

            val connection = (URL(info.apk.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            try {
                if (connection.responseCode !in 200..299) {
                    return@withContext Result.Failed(UpdateFailure.Server)
                }
                connection.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                connection.disconnect()
            }

            if (!target.exists() || target.length() == 0L) {
                return@withContext Result.Failed(UpdateFailure.BadDownload)
            }

            val digest = sha256(target)
            if (!digest.equals(info.apk.sha256, ignoreCase = true)) {
                target.delete()
                return@withContext Result.Failed(UpdateFailure.BadHash)
            }

            val archive = context.packageManager.getPackageArchiveInfo(
                target.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
            if (archive == null || archive.packageName != BuildConfig.APPLICATION_ID) {
                target.delete()
                return@withContext Result.Failed(UpdateFailure.BadDownload)
            }
            val archiveCode = PackageInfoCompat.getLongVersionCode(archive).toInt()
            if (archiveCode != info.versionCode) {
                target.delete()
                return@withContext Result.Failed(UpdateFailure.BadDownload)
            }
            if (!sameSignature(context, archive)) {
                target.delete()
                return@withContext Result.Failed(UpdateFailure.BadSignature)
            }

            Result.Available(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.e(e, "No se pudo descargar la actualizacion")
            Result.Failed(UpdateFailure.BadDownload)
        }
    }

    /** Texto en espanol para cada fallo, para ensenarlo tal cual. */
    fun describe(failure: UpdateFailure): String = when (failure) {
        UpdateFailure.Network -> "No hay conexión. Revisa tu internet e inténtalo de nuevo."
        UpdateFailure.Server -> "El servidor de actualizaciones no respondió. Inténtalo más tarde."
        UpdateFailure.NotForThisApp -> "La actualización publicada no es para esta app."
        UpdateFailure.NotNewer -> "Ya tienes la versión más reciente."
        UpdateFailure.NoApk -> "La actualización no trae un archivo para este teléfono."
        UpdateFailure.BadDownload -> "La descarga no se completó bien."
        UpdateFailure.BadHash -> "El archivo descargado no coincide con el publicado. Se descartó."
        UpdateFailure.BadSignature -> "El archivo no está firmado por el mismo autor. Se descartó."
    }

    private fun currentVersionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        PackageInfoCompat.getLongVersionCode(info).toInt()
    }.getOrDefault(BuildConfig.VERSION_CODE)

    private fun fetchManifest(): UpdateManifest? {
        val connection = (URL(BuildConfig.UPDATE_MANIFEST_URL).openConnection() as HttpURLConnection)
            .apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
        try {
            if (connection.responseCode !in 200..299) return null
            val bytes = connection.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_MANIFEST_BYTES) throw IOException("Manifiesto demasiado grande")
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            return UpdateManifest.parse(String(bytes, Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sameSignature(context: Context, archive: android.content.pm.PackageInfo): Boolean {
        return runCatching {
            val installed = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
            val installedSignatures = installed.signingInfo?.apkContentsSigners?.map { it.toByteArray() }
                ?: return@runCatching false
            val archiveSignatures = archive.signingInfo?.apkContentsSigners?.map { it.toByteArray() }
                ?: return@runCatching false
            installedSignatures.any { candidate -> archiveSignatures.any { it.contentEquals(candidate) } }
        }.getOrDefault(false)
    }
}
