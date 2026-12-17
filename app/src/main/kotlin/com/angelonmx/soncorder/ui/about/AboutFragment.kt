package com.angelonmx.soncorder.ui.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.databinding.FragmentAboutBinding
import com.angelonmx.soncorder.updates.ApkAbi
import dagger.hilt.android.AndroidEntryPoint
import java.util.zip.ZipFile

/**
 * Acerca de: solo datos tecnicos (arquitectura instalada, arquitectura del
 * dispositivo, version y codigo de version) y dos botones para abrir el
 * codigo: el de esta app y el del proyecto original. Nada de creditos de
 * personas. La licencia y los creditos de las bibliotecas se quedan porque
 * tanto la GPL como la LGPL exigen mostrarlos.
 */
@AndroidEntryPoint
class AboutFragment : Fragment() {

    private var _binding: FragmentAboutBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentAboutBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.aboutAppName.text = BuildConfig.BRAND_APP_FOLDER

        val installedAbi = installedArchitecture(requireContext())
        binding.aboutInstalledAbi.text = installedAbi
        binding.aboutLabelInstalledAbi.contentDescription =
            "${getString(R.string.about_installed_abi)}: $installedAbi"

        val deviceAbi = deviceArchitecture()
        binding.aboutDeviceAbi.text = deviceAbi
        binding.aboutLabelDeviceAbi.contentDescription =
            "${getString(R.string.about_device_abi)}: $deviceAbi"

        binding.aboutVersion.text = BuildConfig.VERSION_NAME
        binding.aboutLabelVersion.contentDescription =
            "${getString(R.string.about_version_label)}: ${BuildConfig.VERSION_NAME}"

        binding.aboutVersionCode.text = BuildConfig.VERSION_CODE.toString()
        binding.aboutLabelVersionCode.contentDescription =
            "${getString(R.string.about_version_code_label)}: ${BuildConfig.VERSION_CODE}"

        binding.aboutRepoLink.setOnClickListener { open(REPO_URL) }
        binding.aboutOriginalLink.setOnClickListener { open(ORIGINAL_URL) }
    }

    /**
     * Que arquitectura trae el APK instalado: se mira dentro del propio APK,
     * asi un APK universal se ve como universal y no como la que eligio Android.
     */
    private fun installedArchitecture(context: Context): String = runCatching {
        val sourceDir = context.applicationInfo.sourceDir ?: return@runCatching unknownAbi()
        ZipFile(sourceDir).use { zip ->
            val entries = zip.entries().asSequence().map { it.name }.toList()
            val abis = ApkAbi.normalize(
                entries.filter { it.startsWith("lib/") }
                    .mapNotNull { it.removePrefix("lib/").substringBefore('/').takeIf { abi -> abi.isNotBlank() } }
                    .distinct()
            )
            if (abis.isEmpty()) unknownAbi() else ApkAbi.label(abis)
        }
    }.getOrElse { unknownAbi() }

    private fun deviceArchitecture(): String {
        val abis = Build.SUPPORTED_ABIS.map { ApkAbi.canonical(it) }.distinct()
        return if (abis.isEmpty()) unknownAbi() else abis.joinToString(", ")
    }

    private fun unknownAbi(): String = getString(R.string.about_unknown)

    private fun open(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val REPO_URL = "https://github.com/angelonmx/soncorder"
        const val ORIGINAL_URL = "https://github.com/Leonidius20/RecordingStudio"
    }
}
