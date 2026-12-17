package com.angelonmx.soncorder.ui.folders

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.data.recordings_list.RecordingsListRepository
import com.angelonmx.soncorder.databinding.FragmentFoldersBinding
import com.angelonmx.soncorder.databinding.ItemFolderBinding
import com.angelonmx.soncorder.domain.recordings_list.Recording
import com.angelonmx.soncorder.folders.FoldersRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Carpetas de grabaciones: crear, abrir (para ver y reproducir lo que tienen
 * dentro), renombrar y borrar. Todo etiquetado para TalkBack.
 */
@AndroidEntryPoint
class FoldersFragment : Fragment() {

    @Inject
    lateinit var folders: FoldersRepository

    @Inject
    lateinit var recordingsRepository: RecordingsListRepository

    private var _binding: FragmentFoldersBinding? = null
    private val binding get() = _binding!!

    private val adapter = FoldersAdapter()

    private var recordings: List<Recording> = emptyList()
    private var query: String = ""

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

        binding.foldersLocationHeader.text = getString(
            R.string.folders_location_header,
            com.angelonmx.soncorder.recording.StoragePaths.baseRelativePath.trimEnd('/'),
        )

        binding.foldersSearchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString().orEmpty().trim()
                adapter.submit(if (query.isBlank()) buildEntries() else searchResults())
            }
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    recordingsRepository.recordings.collect { list ->
                        recordings = list
                        folders.remember(list.map { it.folder }.filter { it.isNotBlank() })
                        adapter.submit(if (query.isBlank()) buildEntries() else searchResults())
                    }
                }
                launch {
                    folders.folders.collect {
                        adapter.submit(if (query.isBlank()) buildEntries() else searchResults())
                    }
                }
            }
        }
    }

    /**
     * Resultados del buscador: grabaciones de todas las carpetas, con el
     * nombre de su carpeta para saber de donde salieron.
     */
    private fun searchResults(): List<String> =
        recordings
            .filter { it.name.contains(query, ignoreCase = true) }
            .sortedByDescending { it.dateTaken }
            .map { it.folder.ifBlank { ROOT_FOLDER } }

    /** La raiz siempre aparece, aunque este vacia. */
    private fun buildEntries(): List<String> =
        listOf(ROOT_FOLDER) + folders.folders.value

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
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun confirmDelete(folder: String) {
        val count = recordings.count { it.folder == folder }
        val message = if (count > 0) {
            getString(R.string.folder_delete_message_with_recordings, count)
        } else {
            getString(R.string.folder_delete_message)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.folder_delete_title, folder))
            .setMessage(message)
            .setPositiveButton(R.string.profile_action_delete) { _, _ ->
                if (count > 0) {
                    Toast.makeText(
                        requireContext(),
                        R.string.folder_delete_not_empty,
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    folders.delete(folder)
                }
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

    private inner class FoldersAdapter : RecyclerView.Adapter<FoldersAdapter.Holder>() {

        private val items = mutableListOf<String>()

        fun submit(newItems: List<String>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFolderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        inner class Holder(private val itemBinding: ItemFolderBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(folder: String) {
                val isRoot = folder == ROOT_FOLDER
                val label = labelFor(folder)
                val count = countFor(folder)
                val summary = resources.getQuantityString(
                    R.plurals.folder_recordings_count, count, count,
                )

                itemBinding.folderName.text = label
                itemBinding.folderSummary.text = summary
                itemBinding.folderRow.contentDescription = "$label. $summary"
                itemBinding.folderRow.setOnClickListener { open(folder) }

                itemBinding.folderOptions.contentDescription =
                    getString(R.string.folder_options_desc_for, label)
                itemBinding.folderOptions.setOnClickListener {
                    // la raiz solo se abre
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
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        /** Marca interna para la entrada de la raiz. */
        const val ROOT_FOLDER = "\u0000root"
    }
}
