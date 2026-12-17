package com.angelonmx.soncorder.ui.updates

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.databinding.FragmentUpdatesBinding
import com.angelonmx.soncorder.updates.UpdateChecker
import com.angelonmx.soncorder.updates.UpdatePrefs
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Pantalla "Actualizaciones": busca version nueva en el archivo publicado en
 * el repositorio, ensena que trae y, si el usuario quiere, descarga e instala.
 * Todo con etiquetas y estados para TalkBack.
 */
@AndroidEntryPoint
class UpdatesFragment : Fragment() {

    @Inject
    lateinit var prefs: UpdatePrefs

    private var _binding: FragmentUpdatesBinding? = null
    private val binding get() = _binding!!

    private var available: com.angelonmx.soncorder.updates.UpdateInfo? = null
    private var downloaded: File? = null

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

        binding.updatesCurrent.text = getString(
            R.string.updates_current_version,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE,
        )

        binding.updatesCheck.setOnClickListener { check() }
        binding.updatesAction.setOnClickListener { downloadAndInstall() }
        binding.updatesAction.visibility = View.GONE

        check()
    }

    private fun check() {
        setStatus(getString(R.string.updates_checking))
        binding.updatesAction.visibility = View.GONE
        available = null
        downloaded = null

        viewLifecycleOwner.lifecycleScope.launch {
            when (val result = UpdateChecker.check(requireContext())) {
                is UpdateChecker.Result.UpToDate -> {
                    prefs.lastCheckAt = System.currentTimeMillis()
                    setStatus(getString(R.string.updates_up_to_date))
                }

                is UpdateChecker.Result.Available -> {
                    prefs.lastCheckAt = System.currentTimeMillis()
                    available = result.info
                    showAvailable(result.info)
                }

                is UpdateChecker.Result.Failed -> {
                    setStatus(UpdateChecker.describe(result.failure))
                }
            }
        }
    }

    private fun showAvailable(info: com.angelonmx.soncorder.updates.UpdateInfo) {
        val notes = info.notes["es"] ?: info.notes["en"] ?: emptyList()
        val notesText = if (notes.isEmpty()) "" else "\n\n" + notes.joinToString("\n") { "• $it" }
        setStatus(
            getString(R.string.updates_available, info.versionName, info.versionCode) + notesText
        )
        binding.updatesAction.setText(R.string.updates_download)
        binding.updatesAction.visibility = View.VISIBLE
        binding.updatesAction.contentDescription = getString(
            R.string.updates_download_description,
            info.versionName,
        )
    }

    private fun downloadAndInstall() {
        val info = available ?: return

        val existing = downloaded
        if (existing != null && existing.exists()) {
            install(existing)
            return
        }

        setStatus(getString(R.string.updates_downloading))
        binding.updatesAction.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            when (val result = UpdateChecker.download(requireContext(), info)) {
                is UpdateChecker.Result.Available -> {
                    val file = File(requireContext().cacheDir, "soncorder-${info.versionCode}.apk")
                    downloaded = file
                    binding.updatesAction.isEnabled = true
                    setStatus(getString(R.string.updates_downloaded, info.versionName))
                    install(file)
                }

                is UpdateChecker.Result.Failed -> {
                    binding.updatesAction.isEnabled = true
                    setStatus(UpdateChecker.describe(result.failure))
                }

                else -> {
                    binding.updatesAction.isEnabled = true
                    setStatus(getString(R.string.updates_error_generic))
                }
            }
        }
    }

    private fun install(file: File) {
        runCatching {
            val uri: Uri = FileProvider.getUriForFile(
                requireContext(),
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }.onFailure {
            Toast.makeText(requireContext(), R.string.updates_install_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun setStatus(text: String) {
        binding.updatesStatus.text = text
        binding.updatesStatus.contentDescription = text
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
