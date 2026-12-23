package com.angelonmx.soncorder.ui.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.databinding.FragmentPermissionsBinding
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Permisos que la app necesita de verdad, con su estado y un toque para ir a
 * la pantalla del sistema que los concede. Cinco: microfono, archivos de
 * audio, notificaciones, bateria sin optimizar e instalar aplicaciones
 * desconocidas
 * (para que el actualizador pueda instalar la version nueva).
 */
class PermissionsFragment : Fragment() {

    private var _binding: FragmentPermissionsBinding? = null
    private val binding get() = _binding!!

    private val pedirMicrofono = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh() }

    private val pedirNotificaciones = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh() }

    private val pedirArchivosAudio = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh() }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentPermissionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.permMicAction.setOnClickListener { microphoneAction() }
        binding.permNotificationsAction.setOnClickListener { notificationsAction() }
        binding.permAudioAction.setOnClickListener { audioFilesAction() }
        binding.permBatteryAction.setOnClickListener { openBatterySettings() }
        binding.permInstallAction.setOnClickListener { openInstallSettings() }
        binding.permAllfilesAction.setOnClickListener { allFilesAction() }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        // al volver de la pantalla del sistema el estado puede haber cambiado
        if (_binding != null) {
            lifecycleScope.launch {
                delay(300.milliseconds)
                refresh()
            }
        }
    }

    // ---------------- microfono ----------------

    private fun hasMicrophone(): Boolean = ContextCompat.checkSelfPermission(
        requireContext(), Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    private fun microphoneAction() {
        if (hasMicrophone()) openAppSettings() else pedirMicrofono.launch(Manifest.permission.RECORD_AUDIO)
    }

    // ---------------- notificaciones ----------------

    private fun hasNotifications(): Boolean {
        val manager = androidx.core.app.NotificationManagerCompat.from(requireContext())
        val enabled = manager.areNotificationsEnabled()
        if (!enabled) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun notificationsAction() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifications()) {
            pedirNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    // ---------------- archivos de audio ----------------

    private fun hasAudioFiles(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.READ_MEDIA_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun audioFilesAction() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasAudioFiles()) {
            pedirArchivosAudio.launch(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            openAppSettings()
        }
    }

    // ---------------- bateria ----------------

    private fun isBatteryUnrestricted(): Boolean {
        val power = requireContext().getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.isIgnoringBatteryOptimizations(requireContext().packageName)
    }

    private fun openBatterySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure { openAppSettings() }
    }

    // ---------------- instalar aplicaciones ----------------

    private fun canInstallApps(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return requireContext().packageManager.canRequestPackageInstalls()
    }

    private fun openInstallSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            openAppSettings()
            return
        }
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${requireContext().packageName}".toUri(),
                )
            )
        }.onFailure { openAppSettings() }
    }

    // ---------------- todas las carpetas ----------------

    private fun hasAllFilesAccess(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        return Environment.isExternalStorageManager()
    }

    private fun allFilesAction() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:${requireContext().packageName}".toUri(),
                )
            )
        }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    // ---------------- comun ----------------

    private fun openAppSettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", requireContext().packageName, null),
                )
            )
        }
    }

    private fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", requireContext().packageName, null))
        }
        runCatching { startActivity(intent) }.onFailure { openAppSettings() }
    }

    /** Pinta el estado real de cada permiso y deja el boton coherente. */
    private fun refresh() {
        val mic = hasMicrophone()
        pintar(binding.permMicState, binding.permMicAction, mic, aplica = true)

        pintar(binding.permNotificationsState, binding.permNotificationsAction, hasNotifications(), aplica = true)

        val audioAplica = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        pintar(binding.permAudioState, binding.permAudioAction, hasAudioFiles(), audioAplica)

        pintar(binding.permBatteryState, binding.permBatteryAction, isBatteryUnrestricted(), aplica = true)

        val instalarAplica = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        pintar(binding.permInstallState, binding.permInstallAction, canInstallApps(), instalarAplica)

        val carpetasAplica = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        pintar(binding.permAllfilesState, binding.permAllfilesAction, hasAllFilesAccess(), carpetasAplica)
    }

    private fun pintar(
        estado: android.widget.TextView,
        boton: MaterialButton,
        concedido: Boolean,
        aplica: Boolean,
    ) {
        estado.text = when {
            !aplica -> getString(R.string.permission_state_not_applicable)
            concedido -> getString(R.string.permission_state_granted)
            else -> getString(R.string.permission_state_denied)
        }
        boton.text = when {
            !aplica -> getString(R.string.permission_action_open_settings)
            concedido -> getString(R.string.permission_action_open_settings)
            else -> getString(R.string.permission_action_grant)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
