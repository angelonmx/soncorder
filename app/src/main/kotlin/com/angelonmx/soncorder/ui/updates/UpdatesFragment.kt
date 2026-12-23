package com.angelonmx.soncorder.ui.updates

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.databinding.FragmentUpdatesBinding
import com.angelonmx.soncorder.updates.ApkAbi
import com.angelonmx.soncorder.updates.UpdateChecker
import com.angelonmx.soncorder.updates.UpdateInfo
import com.angelonmx.soncorder.updates.UpdateStatus
import com.angelonmx.soncorder.updates.UpdatesModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Pantalla "Actualizaciones", igual que la de Reloquence: una lista de
 * acciones y datos, el interruptor de comprobacion al iniciar, lo que paso en
 * la ultima busqueda y, cuando hay version nueva, el dialogo con lo que trae.
 *
 * Todo tiene etiqueta y valor para TalkBack, y el estado se anuncia solo
 * cuando cambia (region viva).
 */
@AndroidEntryPoint
class UpdatesFragment : Fragment() {

    private val model: UpdatesModel by viewModels()

    private var _binding: FragmentUpdatesBinding? = null
    private val binding get() = _binding!!

    private lateinit var statusView: TextView
    private lateinit var installedAbiValue: TextView
    private lateinit var downloadAbiValue: TextView
    private lateinit var installButton: MaterialButton

    private var dialogShowing = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentUpdatesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        buildScreen()
        observe()
    }

    override fun onResume() {
        super.onResume()
        model.onScreenResumed()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ---------------- pantalla ----------------

    private fun buildScreen() {
        val container = binding.updatesContainer
        container.removeAllViews()

        container.addView(sectionHeader(getString(R.string.upd_title)))

        container.addView(
            actionRow(getString(R.string.upd_check_now)) { model.search() }
        )

        container.addView(
            infoRow(
                getString(R.string.upd_current_version),
                BuildConfig.VERSION_NAME,
            ).first
        )
        container.addView(
            infoRow(
                getString(R.string.upd_current_code),
                BuildConfig.VERSION_CODE.toString(),
            ).first
        )
        container.addView(
            infoRow(getString(R.string.upd_edition), getString(R.string.upd_edition_full)).first
        )

        val installed = infoRow(
            getString(R.string.upd_installed_architecture),
            architectureValue(model.installedAbis.value),
        )
        installedAbiValue = installed.second
        container.addView(installed.first)

        container.addView(
            infoRow(
                getString(R.string.upd_device_architecture),
                deviceAbi(),
            ).first
        )

        val download = infoRow(
            getString(R.string.upd_download_architecture),
            architectureValue(model.downloadAbis),
        )
        downloadAbiValue = download.second
        container.addView(download.first)

        container.addView(
            switchRow(
                label = getString(R.string.upd_check_on_launch),
                checked = model.checkOnLaunch.value,
            ) { on -> model.changeCheckOnLaunch(on) }
        )

        statusView = TextView(requireContext()).apply {
            textSize = 16f
            setPadding(0, dp(12), 0, dp(4))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        container.addView(statusView)

        installButton = MaterialButton(requireContext()).apply {
            text = getString(R.string.upd_install_action)
            isVisible = false
            setOnClickListener { model.install() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(16) }
        }
        container.addView(installButton)
    }

    private fun observe() {
        viewLifecycleOwner.lifecycleScope.launch {
            model.status.collect { renderStatus(it) }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            model.available.collect { renderAvailable(it) }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            model.installedAbis.collect {
                installedAbiValue.text = architectureValue(it)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            model.showDialog.collect { show ->
                if (show) showUpdateDialog()
            }
        }
    }

    private fun renderStatus(status: UpdateStatus) {
        val text = when (status) {
            UpdateStatus.Idle -> ""
            UpdateStatus.Checking -> getString(R.string.upd_checking)
            UpdateStatus.UpToDate -> getString(R.string.upd_up_to_date)
            is UpdateStatus.Available -> getString(R.string.upd_available, status.versionName)
            is UpdateStatus.Failed -> UpdateChecker.describe(status.failure)
            is UpdateStatus.Downloading -> status.percent?.let {
                getString(R.string.upd_downloading, it)
            } ?: getString(R.string.upd_downloading_unknown)

            UpdateStatus.Verifying -> getString(R.string.upd_verifying)
            UpdateStatus.Installing -> getString(R.string.upd_installing)
            UpdateStatus.Permission -> getString(R.string.upd_permission)
        }
        statusView.text = text
        statusView.isVisible = text.isNotEmpty()
    }

    private fun renderAvailable(info: UpdateInfo?) {
        installButton.isVisible = info != null && !model.busy
        downloadAbiValue.text = architectureValue(model.downloadAbis)
    }

    private fun showUpdateDialog() {
        val info = model.available.value ?: return
        if (dialogShowing) return
        dialogShowing = true
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.upd_available_title)
            .setMessage(dialogMessage(info))
            .setPositiveButton(R.string.upd_install_now) { _, _ ->
                dialogShowing = false
                model.install()
            }
            .setNegativeButton(R.string.upd_not_now) { _, _ ->
                dialogShowing = false
                model.dismiss()
            }
            .setOnDismissListener {
                dialogShowing = false
                model.closeDialog()
            }
            .show()
    }

    /** Cada dato en su linea, para que TalkBack los lea por separado. */
    private fun dialogMessage(info: UpdateInfo): String {
        val lines = mutableListOf<String>()
        lines += getString(R.string.upd_new_version, info.versionName)
        lines += getString(R.string.upd_version_code_line, info.versionCode)
        val date = info.publishedAt.take(10)
        if (date.isNotBlank()) lines += getString(R.string.upd_release_date, date)
        if (info.apk.size > 0) lines += getString(R.string.upd_apk_size, formatSize(info.apk.size))
        lines += getString(R.string.upd_device_architecture_line, deviceAbi())
        val apkAbi = ApkAbi.label(ApkAbi.normalize(listOf(info.apk.abi))).ifBlank { deviceAbi() }
        lines += getString(R.string.upd_download_line, getString(R.string.upd_download_full, apkAbi))
        val notes = com.angelonmx.soncorder.updates.UpdateManifestParser.localizedNotes(
            info.notes,
            Locale.getDefault().language,
        )
        if (notes.isNotEmpty()) {
            lines += ""
            lines += getString(R.string.upd_changes_title)
            notes.forEach { lines += "• $it" }
        }
        return lines.joinToString("\n")
    }

    // ---------------- filas ----------------

    private fun sectionHeader(title: String): TextView =
        TextView(requireContext()).apply {
            text = title
            textSize = 20f
            setPadding(0, dp(8), 0, dp(8))
            isFocusable = true
        }

    private fun actionRow(label: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(requireContext()).apply {
            text = label
            gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

    /** Fila de dato: etiqueta arriba y valor debajo, con la etiqueta en el nombre. */
    private fun infoRow(label: String, value: String): Pair<LinearLayout, TextView> {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val labelView = TextView(requireContext()).apply {
            text = label
            textSize = 14f
        }
        val valueView = TextView(requireContext()).apply {
            text = value
            textSize = 17f
        }
        row.addView(labelView)
        row.addView(valueView)
        row.contentDescription = "$label: $value"
        return row to valueView
    }

    private fun switchRow(
        label: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ): com.google.android.material.materialswitch.MaterialSwitch =
        com.google.android.material.materialswitch.MaterialSwitch(requireContext()).apply {
            text = label
            isChecked = checked
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }

    private fun architectureValue(abis: Set<String>): String {
        if (abis.isEmpty()) return getString(R.string.upd_architecture_unknown)
        val kind = if (ApkAbi.isUniversal(abis)) {
            getString(R.string.upd_architecture_universal)
        } else {
            getString(R.string.upd_architecture_specific)
        }
        return getString(R.string.upd_architecture_value, ApkAbi.label(abis), kind)
    }

    private fun deviceAbi(): String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()

    private fun formatSize(bytes: Long): String =
        String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
