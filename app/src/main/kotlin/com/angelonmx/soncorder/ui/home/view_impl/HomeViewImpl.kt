package com.angelonmx.soncorder.ui.home.view_impl

import android.app.Activity.RESULT_OK
import android.content.ClipData
import android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.arkivanov.mvikotlin.core.utils.diff
import com.arkivanov.mvikotlin.core.view.BaseMviView
import com.arkivanov.mvikotlin.core.view.ViewRenderer
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.audio_config.ui.AudioSettingsBottomSheet
import com.angelonmx.soncorder.data.recorder.RecorderService
import com.angelonmx.soncorder.databinding.FragmentHomeBinding
import com.angelonmx.soncorder.ui.home.RecPauseBtnState
import com.angelonmx.soncorder.folders.FoldersRepository
import com.angelonmx.soncorder.profiles.domain.ApplyProfileUseCase
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.recording.RecordingSetup
import com.angelonmx.soncorder.ui.start.StartRecordingDialogFragment
import com.angelonmx.soncorder.ui.home.RecPermissionManager
import com.angelonmx.soncorder.ui.home.store.HomeStore.Intent
import com.angelonmx.soncorder.ui.home.store.HomeStore.Label
import com.angelonmx.soncorder.ui.home.view.HomeView
import com.angelonmx.soncorder.ui.home.view.HomeView.Model
import kotlinx.coroutines.launch

class HomeViewImpl(
    private val binding: FragmentHomeBinding,
    private val fragment: Fragment,
    private val permissionManager: RecPermissionManager,
    private val profiles: ProfileRepository,
    private val folders: FoldersRepository,
    private val applyProfile: ApplyProfileUseCase,
    private val setup: RecordingSetup,
) : BaseMviView<Model, Intent>(), HomeView {

    private val context get() = binding.root.context

    init {
        with(binding) {
            stopButton.setOnClickListener {
                dispatch(Intent.StopRecording)
            }
            recordButton.setOnClickListener {
                dispatch(Intent.ToggleRecPause)
            }
            audioSettingsButton.setOnClickListener {
                dispatch(Intent.OpenAudioSettings)
            }
        }
    }

    override val renderer: ViewRenderer<Model>
        get() = diff {
            diff(Model::isTimerVisible) {
                binding.recTimer.isVisible = it
            }

            diff(Model::audioSettingsButtonVisible) {
                binding.audioSettingsButton.isVisible = it
            }

            diff(Model::isRecPauseBtnVisible) {
                binding.recordButton.isVisible = it
            }

            diff(Model::isStopButtonVisible) {
                binding.stopButton.isVisible = it
            }

            diff(Model::recPauseBtnState) {
                binding.recordButton.apply {
                    setIconResource(
                        when(it) {
                            RecPauseBtnState.RECORD -> R.drawable.ic_record
                            RecPauseBtnState.PAUSE -> R.drawable.ic_pause
                        }
                    )
                    contentDescription = context.getString(when(it) {
                        RecPauseBtnState.RECORD -> R.string.btn_rec_desc
                        RecPauseBtnState.PAUSE -> R.string.btn_pause_desc
                    })
                }
            }

            diff(Model::loadingIndicatorVisible) {
                binding.loadingIndicator.isVisible = it
            }
        }

    override fun handleLabel(label: Label) {
        when (label) {
            is Label.OpenAudioSettings -> {
                val sheet = AudioSettingsBottomSheet()
                sheet.show(fragment.childFragmentManager, AudioSettingsBottomSheet.TAG)
            }

            is Label.CheckRecordingPermissions -> {
                fragment.viewLifecycleOwner.lifecycleScope.launch {
                    val permissionGranted = permissionManager
                        .checkOrRequestRecordingPermission(fragment)

                    if (!permissionGranted) {
                        Toast.makeText(context, "Denied", Toast.LENGTH_SHORT).show()
                    } else {
                        dispatch(Intent.NotifyRecordingPermissionsConfirmed)
                    }
                }
            }

            is Label.NotifyRecordingDone -> {
                if (fragment.requireActivity().intent?.action == MediaStore.Audio.Media.RECORD_SOUND_ACTION) {
                    // activity was launched with intent, and we need to return the recording
                    val replyIntent = android.content.Intent().apply {
                        setData(label.result)
                        clipData = ClipData.newRawUri("", label.result)
                        setFlags(FLAG_GRANT_READ_URI_PERMISSION)
                    }

                    fragment.requireActivity().run {
                        setResult(RESULT_OK, replyIntent)
                        finish()
                    }
                }
            }

            is Label.RecreateVisualizer -> {
                binding.audioVisualizer.recreate()
            }

            is Label.LaunchRecordingService -> {
                showStartDialog()
            }

            is Label.Error -> {
                // todo: Localize; add snakbar with btn with reporting capability
                Toast.makeText(context, "Error", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Pregunta nombre, carpeta y perfil antes de grabar. Al confirmar aplica
     * el perfil, deja listo el destino del archivo y arranca el servicio.
     */
    private fun showStartDialog() {
        val dialog = StartRecordingDialogFragment()
        dialog.onConfirm = confirm@{ choice ->
            val error = applyProfile.apply(choice.profile)
            if (error != null) {
                Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                return@confirm
            }

            setup.update(
                name = choice.name,
                folder = choice.folder,
                profileId = choice.profile.id,
                effects = choice.profile.effects,
                bitRateKbps = choice.profile.bitRateKbps?.toInt(),
            )

            ContextCompat.startForegroundService(
                context,
                android.content.Intent(context, RecorderService::class.java)
            )
        }
        dialog.show(fragment.childFragmentManager, "start_recording_dialog")
    }

    override fun handleTimerTick(text: String) {
        binding.recTimer.text = text
    }

    override fun handleAmplitudeUpdate(amp: Int) {
        binding.audioVisualizer.update(amp)
    }

}
