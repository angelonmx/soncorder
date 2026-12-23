package com.angelonmx.soncorder.ui.start

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.databinding.DialogFolderPickerBinding
import com.angelonmx.soncorder.databinding.ItemFolderPickerBinding
import com.angelonmx.soncorder.folders.FoldersRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Selector de carpeta: se navega entrando a las carpetas, se pueden crear
 * subcarpetas dentro de la carpeta actual y se confirma con "Seleccionar".
 */
@AndroidEntryPoint
class FolderPickerDialogFragment : DialogFragment() {

    @Inject
    lateinit var folders: FoldersRepository

    /** Carpeta inicial ("" = raiz). */
    var initialFolder: String = ""

    var onFolderSelected: ((String) -> Unit)? = null

    private lateinit var binding: DialogFolderPickerBinding
    private var current: String = ""
    private val adapter = PickerAdapter()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        binding = DialogFolderPickerBinding.inflate(LayoutInflater.from(requireContext()))
        current = initialFolder

        binding.pickerList.layoutManager = LinearLayoutManager(requireContext())
        binding.pickerList.adapter = adapter
        binding.pickerNewFolder.setOnClickListener { askNewFolder() }
        refresh()

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.folder_picker_title)
            .setView(binding.root)
            .setPositiveButton(R.string.folder_picker_select) { _, _ ->
                onFolderSelected?.invoke(current)
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .create()
    }

    private fun labelFor(path: String): String =
        if (path.isBlank()) getString(R.string.start_dialog_folder_root) else path

    private fun refresh() {
        // el selector tambien lee el disco, para ofrecer las carpetas que se
        // crearon fuera de la app
        folders.refresh()
        binding.pickerCurrentPath.text =
            getString(R.string.folder_picker_current, labelFor(current))
        adapter.submit(current)
    }

    /** Crea una carpeta dentro de la carpeta actual, aunque quede vacia. */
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
                val error = folders.create(current, input.text?.toString().orEmpty())
                if (error != null) {
                    Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
                } else {
                    refresh()
                }
            }
            .setNegativeButton(R.string.profile_action_cancel, null)
            .show()
    }

    private fun enter(path: String) {
        current = path
        refresh()
    }

    private fun goUp() {
        current = current.substringBeforeLast('/', "")
        refresh()
    }

    private inner class PickerAdapter : RecyclerView.Adapter<PickerAdapter.Holder>() {

        private val children = mutableListOf<String>()

        fun submit(parent: String) {
            children.clear()
            children.addAll(folders.childrenOf(parent).sorted())
            notifyDataSetChanged()
        }

        private fun hasUp() = current.isNotBlank()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFolderPickerBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount(): Int = children.size + if (hasUp()) 1 else 0

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val offset = if (hasUp()) 1 else 0

            when {
                hasUp() && position == 0 -> holder.bind(
                    text = getString(R.string.folder_picker_up),
                    description = getString(R.string.folder_picker_up_desc),
                    onClick = { goUp() },
                )

                else -> {
                    val path = children[position - offset]
                    val name = path.substringAfterLast('/')
                    holder.bind(
                        text = name,
                        description = getString(R.string.folder_picker_enter_desc, name),
                        onClick = { enter(path) },
                    )
                }
            }
        }

        inner class Holder(private val itemBinding: ItemFolderPickerBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(text: String, description: String, onClick: () -> Unit) {
                (itemBinding.root as TextView).text = text
                itemBinding.root.contentDescription = description
                itemBinding.root.setOnClickListener { onClick() }
            }
        }
    }

    override fun onDestroyView() {
        onFolderSelected = null
        super.onDestroyView()
    }
}
