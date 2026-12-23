package com.angelonmx.soncorder.updates

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.angelonmx.soncorder.BuildConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Lo que la pantalla cuenta debajo del interruptor. */
sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Available(val versionName: String) : UpdateStatus
    data class Failed(val failure: UpdateFailure) : UpdateStatus
    data class Downloading(val percent: Int?) : UpdateStatus
    data object Verifying : UpdateStatus
    data object Installing : UpdateStatus
    data object Permission : UpdateStatus
}

/**
 * El estado del apartado de actualizaciones.
 *
 * Vive en un ViewModel para que girar el telefono no cancele una descarga ni
 * vuelva a preguntar al servidor. La red y el instalador corren en
 * [Dispatchers.IO]; lo que la pantalla lee cambia en flujos.
 */
@HiltViewModel
class UpdatesModel @Inject constructor(
    @param:ApplicationContext private val app: Context,
    private val prefs: UpdatePrefs,
) : ViewModel() {

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available: StateFlow<UpdateInfo?> = _available.asStateFlow()

    private val _showDialog = MutableStateFlow(false)
    val showDialog: StateFlow<Boolean> = _showDialog.asStateFlow()

    /** Arquitecturas de la instalacion actual, leidas de su APK. */
    private val _installedAbis = MutableStateFlow<Set<String>>(emptySet())
    val installedAbis: StateFlow<Set<String>> = _installedAbis.asStateFlow()

    /** Arquitecturas del APK pendiente de instalar, si lo hay. */
    private val _pendingAbis = MutableStateFlow<Set<String>>(emptySet())

    private val _checkOnLaunch = MutableStateFlow(prefs.checkOnStart)
    val checkOnLaunch: StateFlow<Boolean> = _checkOnLaunch.asStateFlow()

    private val _lastCheckAt = MutableStateFlow(prefs.lastCheckAt)
    val lastCheckAt: StateFlow<Long> = _lastCheckAt.asStateFlow()

    /** Las arquitecturas del APK que se va a descargar o instalar. */
    val downloadAbis: Set<String>
        get() {
            if (pendingApk != null && _pendingAbis.value.isNotEmpty()) return _pendingAbis.value
            val abi = _available.value?.apk?.abi
            return if (abi.isNullOrBlank()) emptySet() else ApkAbi.normalize(listOf(abi))
        }

    /** Si hay una comprobacion, descarga o instalacion en curso. */
    val busy: Boolean
        get() = when (_status.value) {
            UpdateStatus.Checking,
            UpdateStatus.Verifying,
            UpdateStatus.Installing,
            is UpdateStatus.Downloading -> true

            else -> false
        }

    private var pendingApk: File? = loadPending()

    init {
        val waiting = pendingApk
        if (waiting != null) {
            val code = prefs.pendingVersionCode
            _available.value = UpdateInfo(
                versionName = prefs.pendingVersionName.ifBlank { code.toString() },
                versionCode = code,
                publishedAt = "",
                notes = emptyMap(),
                apk = UpdateApk("", "", "", 0L),
            )
            _status.value = if (UpdateInstaller.canInstall(app)) {
                UpdateStatus.Available(prefs.pendingVersionName)
            } else {
                UpdateStatus.Permission
            }
        }
        loadArchitectures(waiting)
        checkAtLaunch()
    }

    /** Buscar a mano. Siempre ensena el dialogo si hay algo nuevo. */
    fun search() {
        check(manual = true)
    }

    /**
     * La comprobacion de una sola vez al abrir la app. No ensena el dialogo
     * si esa misma version ya se dejo para despues con "Ahora no"; la
     * busqueda manual si lo ensena siempre.
     */
    private fun checkAtLaunch() {
        if (!prefs.checkOnStart || pendingApk != null) return
        check(manual = false)
    }

    private fun check(manual: Boolean) {
        if (busy) return
        viewModelScope.launch {
            _status.value = UpdateStatus.Checking
            if (pendingApk == null) _available.value = null
            _showDialog.value = false
            val result = UpdateChecker.check(app)
            prefs.lastCheckAt = System.currentTimeMillis()
            _lastCheckAt.value = prefs.lastCheckAt
            when (result) {
                is UpdateChecker.Result.Available -> {
                    if (pendingApk != null && prefs.pendingVersionCode != result.info.versionCode) {
                        discardPending()
                    }
                    _available.value = result.info
                    _status.value = UpdateStatus.Available(result.info.versionName)
                    val skipped = prefs.skippedVersionCode
                    if (manual || result.info.versionCode != skipped) {
                        _showDialog.value = true
                    }
                }

                UpdateChecker.Result.UpToDate -> {
                    prefs.clearSkip()
                    _status.value = UpdateStatus.UpToDate
                }

                is UpdateChecker.Result.Failed -> {
                    _status.value = UpdateStatus.Failed(result.failure)
                }
            }
        }
    }

    /** "Ahora no": cerrar el dialogo y no volver a avisar de esta version. */
    fun dismiss() {
        _available.value?.let { prefs.skippedVersionCode = it.versionCode }
        _showDialog.value = false
    }

    fun closeDialog() {
        _showDialog.value = false
    }

    /**
     * Leer los ZIP de la app instalada y del APK pendiente fuera del hilo
     * principal. Es la unica forma fiable de saber si lo instalado es una
     * version de la arquitectura o el original universal.
     */
    private fun loadArchitectures(waiting: File?) {
        viewModelScope.launch {
            _installedAbis.value = withContext(Dispatchers.IO) {
                UpdateChecker.installedAbis(app)
            }
            if (waiting == null) return@launch
            val pending = withContext(Dispatchers.IO) { UpdateChecker.apkAbis(waiting) }
            if (pending.isEmpty()) return@launch
            _pendingAbis.value = pending
            val current = _available.value ?: return@launch
            if (current.apk.abi.isBlank()) {
                _available.value = current.copy(apk = current.apk.copy(abi = ApkAbi.label(pending)))
            }
        }
    }

    /** El APK pendiente, si el archivo sigue donde se dejo. */
    private fun loadPending(): File? {
        val code = prefs.pendingVersionCode
        val path = prefs.pendingApkPath ?: return null
        val expected = File(
            File(app.cacheDir, "updates"),
            "soncorder-${BuildConfig.UPDATE_EDITION}-$code.apk",
        )
        val file = File(path)
        val valid = code > BuildConfig.VERSION_CODE &&
            file.isFile && file.length() > 0L &&
            runCatching { file.canonicalPath == expected.canonicalPath }
                .getOrDefault(false)
        if (valid) return file
        if (code > 0) runCatching { expected.delete() }
        prefs.clearPending()
        return null
    }

    /** Suelta el APK pendiente y, si se pide, borra el archivo. */
    private fun discardPending(deleteFile: Boolean = true) {
        val file = pendingApk
        pendingApk = null
        _pendingAbis.value = emptySet()
        prefs.clearPending()
        if (deleteFile && file != null) runCatching { file.delete() }
    }

    /**
     * Descargar, comprobar y abrir el instalador. Si falta el permiso de
     * instalar apps desconocidas, se pide al terminar la descarga; al volver
     * con el permiso concedido, [onScreenResumed] abre el instalador con el
     * mismo APK.
     */
    fun install() {
        if (busy) return
        val waiting = pendingApk
        if (waiting != null) {
            val wanted = _available.value
            if (wanted != null && wanted.versionCode != prefs.pendingVersionCode) {
                discardPending()
            } else {
                if (!UpdateInstaller.canInstall(app)) {
                    _status.value = UpdateStatus.Permission
                    UpdateInstaller.requestInstallPermission(app)
                    return
                }
                _showDialog.value = false
                openInstaller(waiting)
                return
            }
        }
        val info = _available.value ?: return
        _showDialog.value = false
        viewModelScope.launch {
            var file: File? = null
            try {
                _status.value = UpdateStatus.Downloading(null)
                var lastPercent = -1
                val downloaded = withContext(Dispatchers.IO) {
                    UpdateChecker.download(app, info) { read, total ->
                        if (total > 0) {
                            val percent = ((read * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                _status.value = UpdateStatus.Downloading(percent)
                            }
                        }
                    }
                }
                file = downloaded
                _status.value = UpdateStatus.Verifying
                withContext(Dispatchers.IO) {
                    UpdateChecker.verifyApk(app, downloaded, info)
                }
                pendingApk = downloaded
                _pendingAbis.value = ApkAbi.normalize(listOf(info.apk.abi))
                prefs.pendingApkPath = downloaded.absolutePath
                prefs.pendingVersionName = info.versionName
                prefs.pendingVersionCode = info.versionCode
                if (!UpdateInstaller.canInstall(app)) {
                    _status.value = UpdateStatus.Permission
                    UpdateInstaller.requestInstallPermission(app)
                    return@launch
                }
                _status.value = UpdateStatus.Installing
                withContext(Dispatchers.IO) {
                    UpdateInstaller.install(app, downloaded)
                }
                pendingApk = null
                _pendingAbis.value = emptySet()
                prefs.clearPending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                discardPending()
                _status.value = UpdateStatus.Failed(e.failure)
            } catch (e: Exception) {
                discardPending()
                _status.value = UpdateStatus.Failed(UpdateFailure.Unknown)
            } finally {
                if (_status.value !is UpdateStatus.Permission) {
                    if (pendingApk === file) {
                        pendingApk = null
                        _pendingAbis.value = emptySet()
                        prefs.clearPending()
                    }
                    file?.delete()
                }
            }
        }
    }

    /** Abre el instalador con un APK ya verificado. */
    private fun openInstaller(file: File) {
        _status.value = UpdateStatus.Installing
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    UpdateInstaller.install(app, file)
                }
                pendingApk = null
                _pendingAbis.value = emptySet()
                prefs.clearPending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                if (e.failure == UpdateFailure.Permission) {
                    _status.value = UpdateStatus.Permission
                    UpdateInstaller.requestInstallPermission(app)
                } else {
                    discardPending()
                    _status.value = UpdateStatus.Failed(e.failure)
                }
            } catch (e: Exception) {
                discardPending()
                _status.value = UpdateStatus.Failed(UpdateFailure.Unknown)
            } finally {
                if (_status.value !is UpdateStatus.Permission) {
                    file.delete()
                }
            }
        }
    }

    fun changeCheckOnLaunch(on: Boolean) {
        _checkOnLaunch.value = on
        prefs.checkOnStart = on
    }

    /**
     * Al volver a la pantalla, una instalacion que quedo pendiente ya no esta
     * en curso: o el sistema reemplazo la app, o el usuario cancelo la
     * confirmacion. Sin esto la pantalla se queda en "Instalando..." y no
     * deja reintentar.
     */
    fun onScreenResumed() {
        if (_status.value is UpdateStatus.Installing) _status.value = UpdateStatus.Idle
        if (_status.value == UpdateStatus.Permission && UpdateInstaller.canInstall(app)) {
            install()
        }
    }
}
