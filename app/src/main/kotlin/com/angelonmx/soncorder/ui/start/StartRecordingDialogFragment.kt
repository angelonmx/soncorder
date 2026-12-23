package com.angelonmx.soncorder.ui.start

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.audio.input.InputDevicePreference
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.databinding.DialogStartRecordingBinding
import com.angelonmx.soncorder.folders.FoldersRepository
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Dialogo que aparece al empezar a grabar: nombre de la grabacion, carpeta
 * y perfil. Nada de esto se puede dejar sin elegir, y todo esta etiquetado
 * para TalkBack.
 */
@AndroidEntryPoint
class StartRecordingDialogFragment : DialogFragment() {

    data class Choice(
        val name: String?,
        val folder: String,
        val profile: RecordingProfile,
    )

    @Inject
    lateinit var profiles: ProfileRepository

    @Inject
    lateinit var folders: FoldersRepository

    @Inject
    lateinit var capabilities: DeviceAudioCapabilities

    var onConfirm: ((Choice) -> Unit)? = null

    private lateinit var binding: DialogStartRecordingBinding
    private var profileList: List<RecordingProfile> = emptyList()

    /** Carpeta elegida con el selector; "" es la raiz. */
    private var selectedFolder: String = ""

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        binding = DialogStartRecordingBinding.inflate(LayoutInflater.from(requireContext()))

        profileList = profiles.profiles.value.ifEmpty { RecordingProfile.defaults() }

        updateFolderButton()
        binding.folderButton.setOnClickListener { openFolderPicker() }

        setupProfileDropdown()

        val selected = profiles.selectedProfile() ?: profileList.first()
        binding.profileInput.setText(selected.name, false)
        binding.profileSummary.text = describe(selected)
        binding.nameInput.requestFocus()

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.start_dialog_title)
            .setView(binding.root)
            .setPositiveButton(R.string.start_dialog_start) { _, _ -> confirm() }
            .setNegativeButton(R.string.start_dialog_cancel, null)
            .create()
    }

    private fun folderLabel(path: String): String =
        if (path.isBlank()) getString(R.string.start_dialog_folder_root) else path

    private fun updateFolderButton() {
        binding.folderButton.text = getString(
            R.string.start_dialog_folder_selected, folderLabel(selectedFolder)
        )
        binding.folderButton.contentDescription = getString(
            R.string.start_dialog_folder_selected, folderLabel(selectedFolder)
        )
    }

    /** Abre el navegador de carpetas; al elegir, se queda con esa carpeta. */
    private fun openFolderPicker() {
        val picker = FolderPickerDialogFragment()
        picker.initialFolder = selectedFolder
        picker.onFolderSelected = { path ->
            selectedFolder = path
            updateFolderButton()
        }
        picker.show(parentFragmentManager, "folder_picker")
    }

    private fun setupProfileDropdown() {
        binding.profileInput.setAdapter(
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_list_item_1,
                profileList.map { it.name },
            )
        )
        binding.profileInput.setOnItemClickListener { _, _, position, _ ->
            val profile = profileList[position]
            profiles.selectProfile(profile.id)
            binding.profileSummary.text = describe(profile)
            binding.profileInput.contentDescription =
                getString(R.string.start_dialog_profile_selected, profile.name)
        }
    }

    private fun describe(profile: RecordingProfile): String {
        val container = capabilities.containers
            .firstOrNull { it.id == profile.container }
            ?.displayName
            ?: profile.containerId
        val source = capabilities.audioSourceOptions
            .firstOrNull { it.value == profile.audioSource }?.name
            ?: getString(R.string.start_dialog_source_default)

        val effects = buildList {
            profile.effects.forEach { effect ->
                if (!effect.enabled) return@forEach
                add(
                    when (effect) {
                        is EffectSettings.Equalizer -> getString(R.string.effect_equalizer)
                        is EffectSettings.Limiter -> getString(R.string.effect_limiter)
                        is EffectSettings.HighPass -> getString(R.string.effect_high_pass)
                        is EffectSettings.Compressor -> getString(R.string.effect_compressor)
                        is EffectSettings.AutoGain -> getString(R.string.effect_auto_gain)
                        is EffectSettings.DeEsser -> getString(R.string.effect_de_esser)
                        is EffectSettings.NoiseGate -> getString(R.string.effect_noise_gate)
                        is EffectSettings.SilenceRemover -> getString(R.string.effect_silence_remover)
                        is EffectSettings.Saturation -> getString(R.string.effect_saturation)
                        is EffectSettings.VoiceCompressor ->
                            getString(R.string.effect_voice_compressor)
                    }
                )
            }
        }

        val parts = mutableListOf(
            container,
            getString(R.string.start_dialog_sample_rate, profile.sampleRate / 1000),
            source,
        )
        if (effects.isEmpty()) {
            parts += getString(R.string.start_dialog_no_effects)
        } else {
            parts += getString(R.string.start_dialog_effects, effects.joinToString(", "))
        }
        parts += getString(
            R.string.start_dialog_input_device,
            when (profile.inputDevicePreference) {
                InputDevicePreference.SYSTEM -> getString(R.string.input_device_system)
                InputDevicePreference.BUILTIN_MIC -> getString(R.string.input_device_builtin)
                InputDevicePreference.BLUETOOTH_SCO -> getString(R.string.input_device_bluetooth)
                InputDevicePreference.WIRED_HEADSET -> getString(R.string.input_device_wired)
                InputDevicePreference.USB_DEVICE,
                InputDevicePreference.USB_HEADSET,
                -> getString(R.string.input_device_usb)
            },
        )
        return parts.joinToString(" · ")
    }

    private fun confirm() {
        val name = binding.nameInput.text?.toString()?.trim().orEmpty()

        val selectedProfile = profiles.selectedProfile()
            ?: profileList.firstOrNull()
            ?: return

        // la carpeta queda registrada aunque despues se borre la grabacion,
        // asi una carpeta vacia sigue apareciendo en la lista
        folders.remember(listOf(selectedFolder))

        val choice = Choice(
            name = name.ifBlank { null },
            folder = selectedFolder,
            profile = selectedProfile,
        )

        onConfirm?.invoke(choice)
    }

    override fun onDestroyView() {
        onConfirm = null
        super.onDestroyView()
    }
}
