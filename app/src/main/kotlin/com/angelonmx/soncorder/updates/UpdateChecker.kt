package com.angelonmx.soncorder.updates

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.angelonmx.soncorder.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Busca, descarga y comprueba una actualizacion.
 *
 * La app no habla con la API de GitHub: descarga un JSON pequeno y estatico
 * de `updates/full.json`, compara `versionCode` y se queda con el APK de su
 * arquitectura.
 *
 * Nada de lo que llega se instala a ciegas:
 *  1. el manifiesto tiene que ser de esta app y de esta edicion;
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
    private const val USER_AGENT = "soncorder-updater"

    /** El resultado de una comprobacion, ya sin red de por medio. */
    sealed interface Result {
        data class Available(val info: UpdateInfo) : Result
        data object UpToDate : Result
        data class Failed(val failure: UpdateFailure) : Result
    }

    /**
     * Comprueba si hay una version nueva para esta instalacion. No lanza:
     * todo lo que puede salir mal vuelve como [Result.Failed] para que la
     * pantalla lo traduzca.
     */
    suspend fun check(
        context: Context,
        currentVersionCode: Int = installedVersionCode(context),
        applicationId: String = BuildConfig.APPLICATION_ID,
        edition: String = BuildConfig.UPDATE_EDITION,
        sdkInt: Int = Build.VERSION.SDK_INT,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    ): Result = withContext(Dispatchers.IO) {
        try {
            val manifest = fetchManifest()
            when (val failure = UpdateManifestParser.validate(
                manifest,
                currentVersionCode,
                applicationId,
                edition,
                sdkInt,
            )) {
                null -> {
                    val apk = UpdateManifestParser.chooseApk(manifest.apks, supportedAbis)
                    if (apk == null) {
                        Result.Failed(UpdateFailure.NoApk)
                    } else {
                        Result.Available(
                            UpdateInfo(
                                versionName = manifest.versionName,
                                versionCode = manifest.versionCode,
                                publishedAt = manifest.publishedAt,
                                notes = manifest.notes,
                                apk = apk,
                            )
                        )
                    }
                }

                UpdateFailure.NotNewer -> Result.UpToDate
                else -> Result.Failed(failure)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UpdateException) {
            Result.Failed(e.failure)
        } catch (e: UnknownHostException) {
            Result.Failed(UpdateFailure.Network)
        } catch (e: SocketTimeoutException) {
            Result.Failed(UpdateFailure.Network)
        } catch (e: MalformedURLException) {
            Result.Failed(UpdateFailure.Server)
        } catch (e: IOException) {
            Result.Failed(UpdateFailure.Network)
        } catch (e: Exception) {
            Timber.e(e, "No se pudo buscar actualizaciones")
            Result.Failed(UpdateFailure.Unknown)
        }
    }

    /** Descarga y valida el manifiesto. Lanza [UpdateException]. */
    fun fetchManifest(): UpdateManifest {
        val url = BuildConfig.UPDATE_MANIFEST_URL
        if (!UpdateManifestParser.isHttps(url)) {
            throw UpdateException(UpdateFailure.InvalidManifest, "la URL no es HTTPS")
        }
        val raw = readText(url, MAX_MANIFEST_BYTES)
        return try {
            UpdateManifestParser.parse(raw)
        } catch (e: Exception) {
            throw UpdateException(UpdateFailure.InvalidManifest, "JSON invalido", e)
        }
    }

    /**
     * Descarga el APK a la cache y devuelve el archivo. Comprueba el SHA-256
     * mientras escribe, asi que un archivo corrupto no llega a [verifyApk].
     *
     * [onProgress] se llama desde el hilo de entrada y salida; la pantalla es
     * la que decide cada cuanto redibujar.
     */
    fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (read: Long, total: Long) -> Unit = { _, _ -> },
    ): File {
        if (!UpdateManifestParser.isHttps(info.apk.url)) {
            throw UpdateException(UpdateFailure.InvalidManifest, "el APK no es HTTPS")
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val name = "soncorder-${BuildConfig.UPDATE_EDITION}-${info.versionCode}.apk"
        val target = File(dir, name)
        val temp = File(dir, "$name.part")
        runCatching { temp.delete() }
        runCatching { target.delete() }

        val connection = open(info.apk.url)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw UpdateException(UpdateFailure.Download, "HTTP $code")
            }
            val declared = connection.contentLength.toLong().takeIf { it > 0 } ?: info.apk.size
            if (declared > MAX_APK_BYTES) {
                throw UpdateException(UpdateFailure.Download, "APK demasiado grande")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var readTotal = 0L
            temp.outputStream().use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        readTotal += count
                        if (readTotal > MAX_APK_BYTES) {
                            throw UpdateException(UpdateFailure.Download, "APK demasiado grande")
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        onProgress(readTotal, declared)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(info.apk.sha256, ignoreCase = true)) {
                throw UpdateException(UpdateFailure.Checksum, "SHA-256 no coincide")
            }
            if (info.apk.size > 0 && readTotal != info.apk.size) {
                throw UpdateException(UpdateFailure.Checksum, "tamano no coincide")
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            return target
        } catch (e: UpdateException) {
            temp.delete()
            throw e
        } catch (e: IOException) {
            temp.delete()
            throw UpdateException(UpdateFailure.Download, e.message, e)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Las arquitecturas que contiene un APK, mirando `lib/<abi>/` en su ZIP.
     * Devuelve vacio si el archivo no se puede leer.
     */
    fun apkAbis(file: File): Set<String> {
        if (!file.isFile) return emptySet()
        return try {
            ZipFile(file).use { zip ->
                ApkAbi.fromEntries(zip.entries().asSequence().map { it.name }.asIterable())
            }
        } catch (e: Exception) {
            emptySet()
        }
    }

    /**
     * Las arquitecturas de la instalacion actual. Se miran el APK base y sus
     * splits: una instalacion universal trae varias carpetas `lib/`, una de
     * arquitectura trae una sola.
     */
    fun installedAbis(context: Context): Set<String> {
        val info = try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return emptySet()
        }
        val application = info.applicationInfo ?: return emptySet()
        val files = ArrayList<File>(1 + (application.splitSourceDirs?.size ?: 0))
        files.add(File(application.sourceDir))
        application.splitSourceDirs?.forEach { files.add(File(it)) }
        val out = linkedSetOf<String>()
        for (file in files) out += apkAbis(file)
        return out
    }

    /**
     * Comprueba que el archivo descargado es de verdad esta app, de esta
     * version y firmado con la misma clave. Se llama antes de abrir
     * PackageInstaller; si algo no cuadra, no se instala.
     */
    fun verifyApk(context: Context, file: File, info: UpdateInfo) {
        val manager = context.packageManager
        val flags = packageFlags()
        val archive = manager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw UpdateException(UpdateFailure.InvalidApk, "no se pudo leer el APK")
        if (archive.packageName != BuildConfig.APPLICATION_ID) {
            throw UpdateException(UpdateFailure.WrongApplication)
        }
        val archiveCode = PackageInfoCompat.getLongVersionCode(archive)
        if (archiveCode != info.versionCode.toLong()) {
            throw UpdateException(UpdateFailure.InvalidApk, "versionCode distinto")
        }
        if (archiveCode <= BuildConfig.VERSION_CODE.toLong()) {
            throw UpdateException(UpdateFailure.NotNewer)
        }

        val installed = try {
            manager.getPackageInfo(context.packageName, flags)
        } catch (e: PackageManager.NameNotFoundException) {
            throw UpdateException(UpdateFailure.InvalidApk, e.message, e)
        }
        val archiveCerts = certificates(archive)
        val installedCerts = certificates(installed)
        if (archiveCerts.isEmpty() || installedCerts.isEmpty()) {
            throw UpdateException(UpdateFailure.Signature, "sin certificado")
        }
        val same = archiveCerts.any { candidate ->
            installedCerts.any { it.contentEquals(candidate) }
        }
        if (!same) {
            throw UpdateException(UpdateFailure.Signature, "certificado distinto")
        }
    }

    /** Texto en espanol para cada fallo, para ensenarlo tal cual. */
    fun describe(failure: UpdateFailure): String = when (failure) {
        UpdateFailure.Network -> "No se pudo conectar. Revisa la conexión e inténtalo de nuevo."
        UpdateFailure.Server -> "El servidor de actualizaciones no respondió bien."
        UpdateFailure.InvalidManifest -> "La actualización publicada no es válida."
        UpdateFailure.WrongApplication -> "La actualización publicada no es para esta app."
        UpdateFailure.WrongEdition -> "La actualización publicada es de otra edición."
        UpdateFailure.NotNewer -> "Ya tienes la versión más reciente."
        UpdateFailure.Unsupported -> "Esta versión no es compatible con este teléfono."
        UpdateFailure.NoApk -> "No hay un archivo para este teléfono."
        UpdateFailure.InvalidApk -> "El archivo descargado no es la app o no es la versión publicada."
        UpdateFailure.Download -> "No se pudo descargar la actualización."
        UpdateFailure.Checksum -> "El archivo descargado no coincide con el publicado. Se descartó."
        UpdateFailure.Signature -> "El archivo no está firmado por el mismo autor. Se descartó."
        UpdateFailure.Permission -> "Permite instalar apps desde esta fuente y vuelve a intentarlo."
        UpdateFailure.Install -> "No se pudo abrir el instalador."
        UpdateFailure.Unknown -> "No se pudo comprobar la actualización."
    }

    private fun installedVersionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        PackageInfoCompat.getLongVersionCode(info).toInt()
    }.getOrDefault(BuildConfig.VERSION_CODE)

    private fun packageFlags(): Int =
        if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    private fun certificates(info: PackageInfo): List<ByteArray> {
        if (Build.VERSION.SDK_INT >= 28) {
            val signing = info.signingInfo ?: return emptyList()
            val signers = if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners
            } else {
                signing.signingCertificateHistory
            }
            return signers?.map { it.toByteArray() } ?: emptyList()
        }
        @Suppress("DEPRECATION")
        return info.signatures?.map { it.toByteArray() } ?: emptyList()
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as? HttpURLConnection
            ?: throw UpdateException(UpdateFailure.Server, "no es HTTP")
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept-Encoding", "identity")
        return connection
    }

    private fun readText(url: String, maxBytes: Int): String {
        val connection = open(url)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw UpdateException(UpdateFailure.Server, "HTTP $code")
            }
            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (out.size() + count > maxBytes) {
                        throw UpdateException(UpdateFailure.InvalidManifest, "manifiesto demasiado grande")
                    }
                    out.write(buffer, 0, count)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        } catch (e: UpdateException) {
            throw e
        } catch (e: IOException) {
            throw UpdateException(UpdateFailure.Network, e.message, e)
        } finally {
            connection.disconnect()
        }
    }
}
