package com.angelonmx.soncorder.ui.folders

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.data.recordings_list.RecordingsListRepository
import com.angelonmx.soncorder.databinding.FragmentFolderDetailBinding
import com.angelonmx.soncorder.databinding.ItemFolderDetailEntryBinding
import com.angelonmx.soncorder.domain.recordings_list.Recording
import com.angelonmx.soncorder.folders.FoldersRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Contenido de una carpeta: primero las subcarpetas por nombre y despues las
 * grabaciones, de la mas nueva a la mas vieja. Arriba el buscador y el boton
 * de crear carpeta; al tocar una grabacion se reproduce.
 */
@AndroidEntryPoint
class FolderDetailFragment : Fragment() {

    @Inject
    lateinit var folders: FoldersRepository

    @Inject
    lateinit var recordingsRepository: RecordingsListRepository

    @Inject
    lateinit var sortOrder: com.angelonmx.soncorder.sort.SortOrderRepository

    private var _binding: FragmentFolderDetailBinding? = null
    private val binding get() = _binding!!

    private val adapter = EntryAdapter()
    private var path: String = ""
    private var query: String = ""
    private var recordings: List<Recording> = emptyList()
    private var order: com.angelonmx.soncorder.sort.RecordingSortOrder =
        com.angelonmx.soncorder.sort.RecordingSortOrder.DEFAULT

    private var player: ExoPlayer? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentFolderDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        // se relee el disco al abrir, para ver lo que cambio fuera de la app
        folders.refresh()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        path = arguments?.getString(ARG_FOLDER).orEmpty()
        (activity as? AppCompatActivity)?.supportActionBar?.title = titleFor(path)

        binding.detailList.layoutManager = LinearLayoutManager(requireContext())
        binding.detailList.adapter = adapter

        binding.detailNewFolder.setOnClickListener { askNewFolder() }

        binding.detailSearchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString().orEmpty().trim()
                adapter.submit(buildEntries())
            }
        })

        binding.detailPlayerStop.setOnClickListener { stopPlayback() }
        binding.detailPlayerToggle.setOnClickListener { togglePlayback() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    recordingsRepository.recordings.collect { list ->
                        recordings = list
                        folders.remember(list.map { it.folder }.filter { it.isNotBlank() })
                        adapter.submit(buildEntries())
                    }
                }
                launch {
                    folders.folders.collect { adapter.submit(buildEntries()) }
                }
                launch {
                    sortOrder.order.collect { newOrder ->
                        order = newOrder
                        adapter.submit(buildEntries())
                    }
                }
            }
        }
    }

    private fun titleFor(folder: String): String =
        if (folder.isBlank()) getString(R.string.start_dialog_folder_root) else folder

    private sealed interface Entry {
        data class FolderEntry(val path: String) : Entry
        data class RecordingEntry(val recording: Recording) : Entry
    }

    private fun buildEntries(): List<Entry> {
        if (query.isNotBlank()) {
            // buscando: se buscan grabaciones en todas las carpetas
            return order
                .sort(recordings.filter { it.name.contains(query, ignoreCase = true) })
                .map { Entry.RecordingEntry(it) }
        }

        val subfolders = folders.childrenOf(path).sorted().map { Entry.FolderEntry(it) }
        val files = order
            .sort(recordings.filter { it.folder == path })
            .map { Entry.RecordingEntry(it) }

        return subfolders + files
    }

    private fun openFolder(folder: String) {
        findNavController().navigate(
            R.id.folder_detail,
            Bundle().apply { putString(ARG_FOLDER, folder) },
        )
    }

    private fun askNewFolder() {
        val input = TextInputEditText(requireContext()).apply {
            hint = getString(R.string.folders_name_hint)
            contentDescription = getString(R.string.folders_name_hint)
            maxLines = 1
        }
        val layout = TextInputLayout(requireContext()).apply { addView(input) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.folder_picker_new_inside, titleFor(path)))
            .setView(layout)
            .setPositiveButton(R.string.folder_action_create) { _, _ ->
                val error = folders.create(path, input.text?.toString().orEmpty())
                if (error != null) {
                    Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
                } else {
                    adapter.submit(buildEntries())
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    // ---------------- reproduccion ----------------

    private fun play(recording: Recording) {
        stopPlayback()

        val exoPlayer = ExoPlayer.Builder(requireContext()).build()
        player = exoPlayer
        exoPlayer.setMediaItem(MediaItem.fromUri(recording.uri))
        exoPlayer.prepare()
        exoPlayer.play()

        binding.detailPlayer.visibility = View.VISIBLE
        binding.detailPlayerTitle.text = recording.name
        binding.detailPlayerTitle.contentDescription =
            getString(R.string.player_now_playing, recording.name)
        binding.detailPlayerToggle.contentDescription = getString(R.string.player_pause)
        binding.detailPlayerToggle.setIconResource(android.R.drawable.ic_media_pause)
    }

    private fun togglePlayback() {
        val exoPlayer = player ?: return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            binding.detailPlayerToggle.contentDescription = getString(R.string.player_play)
            binding.detailPlayerToggle.setIconResource(android.R.drawable.ic_media_play)
        } else {
            exoPlayer.play()
            binding.detailPlayerToggle.contentDescription = getString(R.string.player_pause)
            binding.detailPlayerToggle.setIconResource(android.R.drawable.ic_media_pause)
        }
    }

    private fun stopPlayback() {
        player?.release()
        player = null
        if (_binding != null) binding.detailPlayer.visibility = View.GONE
    }

    private fun share(recording: Recording) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = recording.mimeType
            putExtra(Intent.EXTRA_STREAM, recording.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.recordings_list_action_share)))
    }

    private fun askRename(recording: Recording) {
        val input = TextInputEditText(requireContext()).apply {
            setText(recording.name)
            contentDescription = getString(R.string.recordings_list_choose_new_name)
            maxLines = 1
        }
        val layout = TextInputLayout(requireContext()).apply { addView(input) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.recordings_list_action_rename)
            .setView(layout)
            .setPositiveButton(R.string.profile_action_edit) { _, _ ->
                val newName = input.text?.toString()?.trim().orEmpty()
                if (newName.isNotBlank()) {
                    recordingsRepository.rename(recording.uri, recording.id, newName)
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun confirmDelete(recording: Recording) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.folder_delete_title, recording.name))
            .setMessage(R.string.profile_delete_message)
            .setPositiveButton(R.string.recordings_list_action_delete_forever) { _, _ ->
                recordingsRepository.delete(listOf(recording.uri))
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun showOptions(recording: Recording) {
        val actions = arrayOf(
            getString(R.string.player_play),
            getString(R.string.recordings_list_action_share),
            getString(R.string.recordings_list_action_rename),
            getString(R.string.recordings_list_action_delete_forever),
            getString(R.string.profile_action_cancel),
        )

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(recording.name)
            .setItems(actions) { _, index ->
                when (index) {
                    0 -> play(recording)
                    1 -> share(recording)
                    2 -> askRename(recording)
                    3 -> confirmDelete(recording)
                }
            }
            .show()
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryAdapter.Holder>() {

        private val items = mutableListOf<Entry>()

        fun submit(newItems: List<Entry>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(
                ItemFolderDetailEntryBinding.inflate(
                    LayoutInflater.from(parent.context), parent, false
                )
            )

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            when (val entry = items[position]) {
                is Entry.FolderEntry -> holder.bindFolder(entry.path)
                is Entry.RecordingEntry -> holder.bindRecording(entry.recording)
            }
        }

        inner class Holder(private val itemBinding: ItemFolderDetailEntryBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bindFolder(folder: String) {
                val name = folder.substringAfterLast('/')
                val count = recordings.count { it.folder == folder }
                val subtitle = resources.getQuantityString(
                    R.plurals.folder_recordings_count, count, count,
                )

                itemBinding.entryTitle.text = name
                itemBinding.entrySubtitle.text = subtitle
                itemBinding.entryRow.contentDescription =
                    getString(R.string.folder_picker_enter_desc, name) + ". " + subtitle
                itemBinding.entryRow.setOnClickListener { openFolder(folder) }

                itemBinding.entryOptions.contentDescription =
                    getString(R.string.folder_options_desc_for, name)
                itemBinding.entryOptions.setOnClickListener {
                    val actions = arrayOf(
                        getString(R.string.folder_action_open),
                        getString(R.string.folder_action_rename),
                        getString(R.string.folder_action_delete),
                        getString(R.string.profile_action_cancel),
                    )
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(name)
                        .setItems(actions) { _, index ->
                            when (index) {
                                0 -> openFolder(folder)
                                1 -> askRenameFolder(folder)
                                2 -> confirmDeleteFolder(folder)
                            }
                        }
                        .show()
                }
            }

            fun bindRecording(recording: Recording) {
                val duration = formatDuration(recording.durationMs)
                val folderLabel = if (recording.folder.isBlank()) {
                    getString(R.string.start_dialog_folder_root)
                } else {
                    recording.folder
                }
                val subtitle = getString(R.string.recording_entry_subtitle, duration, folderLabel)

                itemBinding.entryTitle.text = recording.name
                itemBinding.entrySubtitle.text = subtitle
                itemBinding.entryRow.contentDescription = recording.name + ". " + subtitle
                itemBinding.entryRow.setOnClickListener { play(recording) }

                itemBinding.entryOptions.contentDescription =
                    getString(R.string.entry_options_desc_for, recording.name)
                itemBinding.entryOptions.setOnClickListener { showOptions(recording) }
            }
        }
    }

    private fun askRenameFolder(folder: String) {
        val input = TextInputEditText(requireContext()).apply {
            setText(folder.substringAfterLast('/'))
            contentDescription = getString(R.string.folders_name_hint)
            maxLines = 1
        }
        val layout = TextInputLayout(requireContext()).apply { addView(input) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.folder_rename_title)
            .setView(layout)
            .setPositiveButton(R.string.profile_action_edit) { _, _ ->
                val error = folders.rename(folder, input.text?.toString().orEmpty())
                if (error != null) {
                    Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
                } else {
                    adapter.submit(buildEntries())
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun confirmDeleteFolder(folder: String) {
        val hasRecordings = recordings.any { it.folder == folder }
        val hasSubfolders = folders.hasChildren(folder)

        if (hasRecordings || hasSubfolders) {
            Toast.makeText(requireContext(), R.string.folder_delete_not_empty, Toast.LENGTH_LONG)
                .show()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.folder_delete_title, folder.substringAfterLast('/')))
            .setMessage(R.string.folder_delete_message)
            .setPositiveButton(R.string.profile_action_delete) { _, _ ->
                folders.delete(folder)
                adapter.submit(buildEntries())
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun formatDuration(millis: Long): String {
        val totalSeconds = millis / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return minutes.toString() + ":" + seconds.toString().padStart(2, '0')
    }

    override fun onDestroyView() {
        stopPlayback()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val ARG_FOLDER = "folder"
    }
}
