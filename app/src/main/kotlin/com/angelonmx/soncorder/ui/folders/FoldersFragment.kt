package com.angelonmx.soncorder.ui.folders

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.core.net.toUri
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.data.recordings_list.RecordingsListRepository
import com.angelonmx.soncorder.databinding.FragmentFoldersBinding
import com.angelonmx.soncorder.databinding.ItemFolderBinding
import com.angelonmx.soncorder.domain.recordings_list.Recording
import com.angelonmx.soncorder.folders.FoldersRepository
import com.angelonmx.soncorder.folders.RecordingFolderScanner
import com.angelonmx.soncorder.sort.RecordingSortOrder
import com.angelonmx.soncorder.sort.SortOrderRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Carpetas de grabaciones: crear, abrir (para ver y reproducir lo que tienen
 * dentro), renombrar y borrar. Si no hay carpetas pero si grabaciones en la
 * raiz, se muestran esas grabaciones con el orden elegido en Ajustes.
 */
@AndroidEntryPoint
class FoldersFragment : Fragment() {

    @Inject
    lateinit var folders: FoldersRepository

    @Inject
    lateinit var recordingsRepository: RecordingsListRepository

    @Inject
    lateinit var sortOrder: SortOrderRepository

    private var _binding: FragmentFoldersBinding? = null
    private val binding get() = _binding!!

    private val adapter = EntryAdapter()

    private var recordings: List<Recording> = emptyList()
    private var query: String = ""
    private var order: RecordingSortOrder = RecordingSortOrder.DEFAULT

    private var player: ExoPlayer? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentFoldersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.foldersList.layoutManager = LinearLayoutManager(requireContext())
        binding.foldersList.adapter = adapter

        binding.newFolderButton.setOnClickListener { askNewFolder() }
        binding.foldersAllFilesNotice.setOnClickListener { openAllFilesSettings() }

        binding.foldersLocationHeader.text = getString(
            R.string.folders_location_header,
            com.angelonmx.soncorder.recording.StoragePaths.baseRelativePath.trimEnd('/'),
        )

        binding.foldersSearchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString().orEmpty().trim()
                refresh()
            }
        })

        binding.foldersPlayerStop.setOnClickListener { stopPlayback() }
        binding.foldersPlayerToggle.setOnClickListener { togglePlayback() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    recordingsRepository.recordings.collect { list ->
                        recordings = list
                        folders.remember(list.map { it.folder }.filter { it.isNotBlank() })
                        refresh()
                    }
                }
                launch {
                    folders.folders.collect { refresh() }
                }
                launch {
                    sortOrder.order.collect { newOrder ->
                        order = newOrder
                        refresh()
                    }
                }
            }
        }
    }

    private fun refresh() {
        if (_binding == null) return
        adapter.submit(buildEntries())
    }

    private sealed interface Entry {
        data class FolderEntry(val path: String) : Entry
        data class RecordingEntry(val recording: Recording) : Entry
    }

    /**
     * Buscando se muestran grabaciones de todas las carpetas. Sin buscar, las
     * carpetas; y si no hay ninguna carpeta, las grabaciones de la raiz.
     */
    private fun buildEntries(): List<Entry> {
        if (query.isNotBlank()) {
            return order
                .sort(recordings.filter { it.name.contains(query, ignoreCase = true) })
                .map { Entry.RecordingEntry(it) }
        }

        // La pantalla aterriza directo en lo que hay dentro de la carpeta
        // principal: primero las carpetas que viven ahi, despues las
        // grabaciones sueltas, en el orden elegido en Ajustes. No hay un nivel
        // extra de "carpeta principal" que haya que abrir.
        val subfolders = folders.childrenOf("").sorted().map { Entry.FolderEntry(it) }
        val files = order
            .sort(recordings.filter { it.folder.isBlank() })
            .map { Entry.RecordingEntry(it) }

        return subfolders + files
    }

    private fun labelFor(folder: String): String =
        if (folder == ROOT_FOLDER) getString(R.string.start_dialog_folder_root) else folder

    private fun countFor(folder: String): Int =
        if (folder == ROOT_FOLDER) recordings.count { it.folder.isBlank() }
        else recordings.count { it.folder == folder }

    private fun askNewFolder() {
        val input = TextInputEditText(requireContext()).apply {
            hint = getString(R.string.folders_name_hint)
            contentDescription = getString(R.string.folders_name_hint)
            maxLines = 1
        }
        val layout = TextInputLayout(requireContext()).apply { addView(input) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.folders_new)
            .setView(layout)
            .setPositiveButton(R.string.folder_action_create) { _, _ ->
                val error = folders.create(input.text?.toString().orEmpty())
                if (error != null) {
                    Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
                } else {
                    refresh()
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun askRename(folder: String) {
        val input = TextInputEditText(requireContext()).apply {
            setText(folder)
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
                    refresh()
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun confirmDelete(folder: String) {
        val count = countFor(folder)

        if (count > 0 || folders.hasChildren(folder)) {
            Toast.makeText(requireContext(), R.string.folder_delete_not_empty, Toast.LENGTH_LONG)
                .show()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.folder_delete_title, folder.substringAfterLast('/')))
            .setMessage(R.string.folder_delete_message)
            .setPositiveButton(R.string.profile_action_delete) { _, _ ->
                folders.delete(folder)
                refresh()
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun open(folder: String) {
        findNavController().navigate(
            R.id.folder_detail,
            Bundle().apply {
                putString(FolderDetailFragment.ARG_FOLDER, if (folder == ROOT_FOLDER) "" else folder)
            },
        )
    }

    // ---------------- reproduccion ----------------

    private fun play(recording: Recording) {
        stopPlayback()

        val exoPlayer = ExoPlayer.Builder(requireContext()).build()
        player = exoPlayer
        exoPlayer.setMediaItem(MediaItem.fromUri(recording.uri))
        exoPlayer.prepare()
        exoPlayer.play()

        binding.foldersPlayer.visibility = View.VISIBLE
        binding.foldersPlayerTitle.text = recording.name
        binding.foldersPlayerTitle.contentDescription =
            getString(R.string.player_now_playing, recording.name)
        binding.foldersPlayerToggle.contentDescription = getString(R.string.player_pause)
        binding.foldersPlayerToggle.setIconResource(android.R.drawable.ic_media_pause)
    }

    private fun togglePlayback() {
        val exoPlayer = player ?: return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            binding.foldersPlayerToggle.contentDescription = getString(R.string.player_play)
            binding.foldersPlayerToggle.setIconResource(android.R.drawable.ic_media_play)
        } else {
            exoPlayer.play()
            binding.foldersPlayerToggle.contentDescription = getString(R.string.player_pause)
            binding.foldersPlayerToggle.setIconResource(android.R.drawable.ic_media_pause)
        }
    }

    private fun stopPlayback() {
        player?.release()
        player = null
        if (_binding != null) binding.foldersPlayer.visibility = View.GONE
    }

    private fun formatDuration(millis: Long): String {
        val totalSeconds = millis / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return minutes.toString() + ":" + seconds.toString().padStart(2, '0')
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryAdapter.Holder>() {

        private val items = mutableListOf<Entry>()

        fun submit(newItems: List<Entry>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFolderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            when (val entry = items[position]) {
                is Entry.FolderEntry -> holder.bindFolder(entry.path)
                is Entry.RecordingEntry -> holder.bindRecording(entry.recording)
            }
        }

        inner class Holder(private val itemBinding: ItemFolderBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bindFolder(folder: String) {
                val isRoot = folder == ROOT_FOLDER
                val label = labelFor(folder)
                val count = countFor(folder)
                val summary = resources.getQuantityString(
                    R.plurals.folder_recordings_count, count, count,
                )

                itemBinding.folderName.text = label
                itemBinding.folderSummary.text = summary
                itemBinding.folderRow.contentDescription = label + ". " + summary
                itemBinding.folderRow.setOnClickListener { open(folder) }

                itemBinding.folderOptions.contentDescription =
                    getString(R.string.folder_options_desc_for, label)
                itemBinding.folderOptions.setOnClickListener {
                    val actions = if (isRoot) {
                        arrayOf(
                            getString(R.string.folder_action_open),
                            getString(R.string.profile_action_cancel),
                        )
                    } else {
                        arrayOf(
                            getString(R.string.folder_action_open),
                            getString(R.string.folder_action_rename),
                            getString(R.string.folder_action_delete),
                            getString(R.string.profile_action_cancel),
                        )
                    }

                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(label)
                        .setItems(actions) { _, index ->
                            when (actions[index]) {
                                getString(R.string.folder_action_open) -> open(folder)
                                getString(R.string.folder_action_rename) -> askRename(folder)
                                getString(R.string.folder_action_delete) -> confirmDelete(folder)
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
                val summary = getString(R.string.recording_entry_subtitle, duration, folderLabel)

                itemBinding.folderName.text = recording.name
                itemBinding.folderSummary.text = summary
                itemBinding.folderRow.contentDescription = recording.name + ". " + summary
                itemBinding.folderRow.setOnClickListener { play(recording) }

                itemBinding.folderOptions.contentDescription =
                    getString(R.string.entry_options_desc_for, recording.name)
                itemBinding.folderOptions.setOnClickListener {
                    val actions = arrayOf(
                        getString(R.string.player_play),
                        getString(R.string.recordings_list_action_share),
                        getString(R.string.recordings_list_action_delete_forever),
                        getString(R.string.profile_action_cancel),
                    )
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(recording.name)
                        .setItems(actions) { _, index ->
                            when (index) {
                                0 -> play(recording)
                                1 -> share(recording)
                                2 -> recordingsRepository.delete(listOf(recording.uri))
                            }
                        }
                        .show()
                }
            }
        }
    }

    private fun share(recording: Recording) {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = recording.mimeType
            putExtra(android.content.Intent.EXTRA_STREAM, recording.uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(
            android.content.Intent.createChooser(
                intent, getString(R.string.recordings_list_action_share)
            )
        )
    }

    override fun onResume() {
        super.onResume()
        // cada vez que se abre la pantalla se vuelve a leer el disco: asi
        // aparecen las carpetas hechas fuera de la app, aunque esten vacias,
        // y desaparecen las que se movieron o se borraron fuera
        folders.refresh()
        updateAllFilesNotice()
    }

    /** El aviso para conceder acceso a todas las carpetas, si hace falta. */
    private fun updateAllFilesNotice() {
        if (_binding == null) return
        val needed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !RecordingFolderScanner.hasFullAccess()
        binding.foldersAllFilesNotice.visibility = if (needed) View.VISIBLE else View.GONE
    }

    private fun openAllFilesSettings() {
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

    override fun onDestroyView() {
        stopPlayback()
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        /** Marca interna para la entrada de la raiz. */
        const val ROOT_FOLDER = "\u0000root"
    }
}
