package com.angelonmx.soncorder.ui.about

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.angelonmx.soncorder.BuildConfig
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.databinding.FragmentAboutBinding
import dagger.hilt.android.AndroidEntryPoint

/**
 * Acerca de: nombre, version, creditos a Angel y al proyecto original, y la
 * licencia. Los enlaces son botones con etiqueta, no texto suelto.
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
        binding.aboutVersion.text = getString(
            R.string.about_version_format,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE,
        )

        binding.aboutAuthorLink.setOnClickListener {
            open(AUTHOR_URL)
        }

        binding.aboutOriginalLink.setOnClickListener {
            open(ORIGINAL_URL)
        }
    }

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
        const val AUTHOR_URL = "https://github.com/angelonmx"
        const val ORIGINAL_URL = "https://github.com/Leonidius20/RecordingStudio"
    }
}
