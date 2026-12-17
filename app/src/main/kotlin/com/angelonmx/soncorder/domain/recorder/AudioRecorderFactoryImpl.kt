package com.angelonmx.soncorder.domain.recorder

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.angelonmx.soncorder.audio.encode.AudioFormatEncoder
import com.angelonmx.soncorder.audio.effects.EffectChain
import com.angelonmx.soncorder.data.recorder.StreamingAudioRecorder
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import com.angelonmx.soncorder.audio_config.domain.api.AudioConfigReadRepository
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.data.recorder.MediaRecorderWrapper
import com.angelonmx.soncorder.data.recorder.PcmAudioRecorder
import com.angelonmx.soncorder.di.Scope
import com.angelonmx.soncorder.recording.RecordingSetup
import com.angelonmx.soncorder.entities.audio_settings.Resolution
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorder
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorderFactory
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFile
import kotlinx.coroutines.CoroutineScope
import java.io.IOException
import javax.inject.Inject

class AudioRecorderFactoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: AudioConfigReadRepository, // todo maybe pass in method instead of injecting
    @param:Scope.App private val scope: CoroutineScope,
    private val setup: RecordingSetup,
    private val formatEncoder: AudioFormatEncoder,
    private val inputDevices: com.angelonmx.soncorder.audio.input.InputDeviceResolver,
) : AudioRecorderFactory {

    @Throws(IOException::class)
    override fun create(
        file: OutputFile,
    ): AudioRecorder {
        // todo pass here so that it doesn't get changed between file creation and now
        // lectura fresca, igual que al crear el archivo
        val settingsState = settings.currentSettings()
        val fileFormat = settingsState.outputFormat

        // todo: do something about this
        val file = file as OutputFileImpl

        val resolution = settingsState.resolution
        val effects = EffectChain(setup.effects, settingsState.sampleRate)
            .takeIf { !it.isEmpty }

        // Dispositivo de entrada del perfil. Si ya no esta (un Bluetooth que se
        // desconecto), se deja la decision a Android en vez de fallar.
        val preferredInput = inputDevices.resolve(
            com.angelonmx.soncorder.audio.input.InputDevicePreference.fromName(setup.inputDevice)
        )

        // MP3, M4A y OGG los codifica la app despues de grabar en PCM, asi que
        // grabar nunca depende de si el MediaRecorder del telefono los acepta.
        if (formatEncoder.handles(fileFormat.id)) {
            val bitrate = (resolution as? Resolution.Bitrate)?.value?.toInt() ?: 192
            return StreamingAudioRecorder(
                cacheDir = context.cacheDir,
                outputFile = file,
                container = fileFormat.id,
                bitrateKbps = bitrate,
                audioSource = settingsState.audioSource,
                sampleRate = settingsState.sampleRate,
                channels = settingsState.numOfChannels,
                coroutineScope = scope,
                cpuDispatcher = kotlinx.coroutines.Dispatchers.Default,
                effectChain = effects,
                preferredInput = preferredInput,
            )
        }

        return when(resolution) {
            is Resolution.BitDepth -> {
                PcmAudioRecorder(
                    descriptor = file.descriptor,
                    audioSource = settingsState.audioSource,
                    sampleRate = settingsState.sampleRate,
                    monoOrStereo = settingsState.numOfChannels,
                    // todo: redo when settings allow
                    bitDepth = resolution.value as? PcmBitDepthOption
                        ?: PcmBitDepthOption.PCM_16BIT_INT,
                    coroutineScope = scope,
                    effectChain = effects,
                    preferredInput = preferredInput,
                )
            }
            else -> {
                val bitrate = when(resolution) {
                    is Resolution.None -> null
                    is Resolution.Bitrate -> resolution.value
                    else -> throw IllegalStateException() // todo: can we remove?
                }

                MediaRecorderWrapper(
                    audioSource = settingsState.audioSource,
                    container = fileFormat,
                    descriptor = file.descriptor,
                    encoder = settingsState.encoder,
                    channels = settingsState.numOfChannels,
                    sampleRate = settingsState.sampleRate,
                    bitRate = bitrate
                )
            }
        }
    }

}
