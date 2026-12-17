package com.angelonmx.soncorder.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.arkivanov.essenty.instancekeeper.instanceKeeper
import com.arkivanov.essenty.lifecycle.essentyLifecycle
import dagger.hilt.android.AndroidEntryPoint
import com.angelonmx.soncorder.databinding.FragmentHomeBinding
import com.angelonmx.soncorder.ui.common.RecStudioFragment
import com.angelonmx.soncorder.ui.home.controller.HomeController
import com.angelonmx.soncorder.folders.FoldersRepository
import com.angelonmx.soncorder.profiles.domain.ApplyProfileUseCase
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.recording.RecordingSetup
import com.angelonmx.soncorder.ui.home.view_impl.HomeViewImpl
import javax.inject.Inject

@AndroidEntryPoint
class HomeFragment : RecStudioFragment() {

    private var _binding: FragmentHomeBinding? = null

    // This property is only valid between onCreateView and
    // onDestroyView.
    private val binding get() = _binding!!

    private lateinit var controller: HomeController

    @Inject
    lateinit var permissionManager: RecPermissionManager

    @Inject
    lateinit var controllerFactory: HomeController.Factory

    @Inject
    lateinit var profiles: ProfileRepository

    @Inject
    lateinit var folders: FoldersRepository

    @Inject
    lateinit var applyProfile: ApplyProfileUseCase

    @Inject
    lateinit var recordingSetup: RecordingSetup

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        val root: View = binding.root

        controller = controllerFactory.create(
            instanceKeeper = instanceKeeper()
        )

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        controller.onViewCreated(
            HomeViewImpl(
                binding = binding,
                fragment = this,
                permissionManager = permissionManager,
                profiles = profiles,
                folders = folders,
                applyProfile = applyProfile,
                setup = recordingSetup,
            ),
            viewLifecycleOwner.essentyLifecycle()
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

}
