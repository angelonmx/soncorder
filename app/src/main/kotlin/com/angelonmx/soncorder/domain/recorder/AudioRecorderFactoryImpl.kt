package com.angelonmx.soncorder.domain.recorder

import com.angelonmx.soncorder.audio.effects.EffectChain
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
    private val settings: AudioConfigReadRepository, // todo maybe pass in method instead of injecting
    @param:Scope.App private val scope: CoroutineScope,
    private val setup: RecordingSetup,
) : AudioRecorderFactory {

    @Throws(IOException::class)
    override fun create(
        file: OutputFile,
    ): AudioRecorder {
        // todo pass here so that it doesn't get changed between file creation and now
        val settingsState = settings.state.value
        val fileFormat = settingsState.outputFormat

        // todo: do something about this
        val file = file as OutputFileImpl

        // todo: support for other codecs with bit depth, etc
        //  or remove mediarecorderwrapper at all
        return when(val resolution = settingsState.resolution) {
            is Resolution.BitDepth -> {
                val effects = EffectChain(setup.effects, settingsState.sampleRate)
                    .takeIf { !it.isEmpty }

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
