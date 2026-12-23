package com.angelonmx.soncorder.ui.profiles

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.databinding.FragmentProfilesBinding
import com.angelonmx.soncorder.databinding.ItemProfileBinding
import com.angelonmx.soncorder.profiles.data.ProfileJson
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Lista de perfiles. Cada fila se lee de una sola pieza con TalkBack (nombre,
 * formato, fuente y efectos) y su boton de opciones tiene etiqueta propia.
 */
@AndroidEntryPoint
class ProfilesFragment : Fragment() {

    @Inject
    lateinit var profiles: ProfileRepository

    @Inject
    lateinit var capabilities: DeviceAudioCapabilities

    private var _binding: FragmentProfilesBinding? = null
    private val binding get() = _binding!!

    private val adapter = ProfilesAdapter()

    private var allProfiles: List<RecordingProfile> = emptyList()
    private var query: String = ""

    private fun show(list: List<RecordingProfile>) {
        val visible = if (query.isBlank()) {
            list
        } else {
            list.filter { it.name.contains(query, ignoreCase = true) }
        }
        adapter.submit(visible)
        binding.profilesEmpty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentProfilesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.profilesList.layoutManager = LinearLayoutManager(requireContext())
        binding.profilesList.adapter = adapter

        binding.newProfileButton.setOnClickListener {
            findNavController().navigate(
                R.id.profile_editor,
                Bundle().apply { putString(ARG_PROFILE_ID, null) },
            )
        }

        binding.profilesSearchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString().orEmpty().trim()
                show(allProfiles)
            }
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                profiles.profiles.collect { list ->
                    allProfiles = list
                    show(list)
                }
            }
        }
    }

    private fun edit(profile: RecordingProfile) {
        findNavController().navigate(
            R.id.profile_editor,
            Bundle().apply { putString(ARG_PROFILE_ID, profile.id) },
        )
    }

    private fun showActions(profile: RecordingProfile) {
        val duplicate = getString(R.string.profile_action_duplicate)
        val copy = getString(R.string.profile_action_copy_clipboard)
        val editLabel = getString(R.string.profile_action_edit)
        val delete = getString(R.string.profile_action_delete)
        val share = getString(R.string.profile_action_share)
        val cancel = getString(R.string.profile_action_cancel)

        val actions = buildList {
            add(duplicate)
            add(copy)
            add(editLabel)
            if (!profile.builtIn) add(delete)
            add(share)
            add(cancel)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(profile.name)
            .setItems(actions.toTypedArray()) { _, index ->
                when (actions[index]) {
                    duplicate -> {
                        val newProfile = profiles.duplicate(profile.id)
                        Toast.makeText(
                            requireContext(),
                            newProfile?.let { getString(R.string.profile_duplicated, it.name) }
                                ?: getString(R.string.profile_duplicate_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }

                    copy -> copyToClipboard(profile)
                    editLabel -> edit(profile)
                    delete -> confirmDelete(profile)
                    share -> share(profile)
                    else -> Unit
                }
            }
            .show()
    }

    private fun copyToClipboard(profile: RecordingProfile) {
        val clipboard = requireContext()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(profile.name, ProfileJson.toJson(profile).toString(2))
        )
        Toast.makeText(
            requireContext(),
            getString(R.string.profile_copied, profile.name),
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun confirmDelete(profile: RecordingProfile) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.profile_delete_title, profile.name))
            .setMessage(R.string.profile_delete_message)
            .setPositiveButton(R.string.profile_action_delete) { _, _ ->
                profiles.delete(profile.id)
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    /** Comparte el perfil como archivo .scp. */
    private fun share(profile: RecordingProfile) {
        val directory = File(requireContext().cacheDir, "profiles").apply { mkdirs() }
        val file = File(directory, "${profile.name}.${BuildConfig.BRAND_PROFILE_EXTENSION}")
        file.writeText(ProfileJson.toJson(profile).toString(2))

        val uri: Uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            file,
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, profile.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.profile_share_title)))
    }

    private fun describe(profile: RecordingProfile): String {
        val container = capabilities.containers.firstOrNull { it.id == profile.container }
            ?.displayName ?: profile.containerId
        val source = capabilities.audioSourceOptions
            .firstOrNull { it.value == profile.audioSource }?.name
            ?: getString(R.string.start_dialog_source_default)

        val effects = profile.effects.filter { it.enabled }.map {
            when (it) {
                is EffectSettings.Equalizer -> getString(R.string.effect_equalizer)
                is EffectSettings.Limiter -> getString(R.string.effect_limiter)
                is EffectSettings.HighPass -> getString(R.string.effect_high_pass)
                is EffectSettings.Compressor -> getString(R.string.effect_compressor)
                is EffectSettings.AutoGain -> getString(R.string.effect_auto_gain)
                is EffectSettings.DeEsser -> getString(R.string.effect_de_esser)
                is EffectSettings.NoiseGate -> getString(R.string.effect_noise_gate)
                is EffectSettings.SilenceRemover -> getString(R.string.effect_silence_remover)
                is EffectSettings.Saturation -> getString(R.string.effect_saturation)
                is EffectSettings.VoiceCompressor -> getString(R.string.effect_voice_compressor)
            }
        }

        val effectsText = if (effects.isEmpty()) {
            getString(R.string.start_dialog_no_effects)
        } else {
            getString(R.string.start_dialog_effects, effects.joinToString(", "))
        }

        return listOf(container, "${profile.sampleRate / 1000} kHz", source, effectsText)
            .joinToString(" · ")
    }

    private inner class ProfilesAdapter : RecyclerView.Adapter<ProfilesAdapter.Holder>() {

        private val items = mutableListOf<RecordingProfile>()

        fun submit(newItems: List<RecordingProfile>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemProfileBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        inner class Holder(private val itemBinding: ItemProfileBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(profile: RecordingProfile) {
                val summary = describe(profile)

                itemBinding.profileName.text = profile.name
                itemBinding.profileSummary.text = summary

                // Una sola parada de TalkBack por fila, con todo lo importante.
                itemBinding.profileRow.contentDescription = "${profile.name}. $summary"
                itemBinding.profileRow.setOnClickListener { edit(profile) }

                itemBinding.profileOptions.contentDescription =
                    getString(R.string.profile_options_desc_for, profile.name)
                itemBinding.profileOptions.setOnClickListener { showActions(profile) }
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val ARG_PROFILE_ID = "profileId"
    }
}
