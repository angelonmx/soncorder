package com.angelonmx.soncorder.domain.recorder

import com.angelonmx.soncorder.audio_config.data.data_source.DeviceAudioCapabilitiesImpl.Companion.codecAmrNb
import com.angelonmx.soncorder.audio_config.data.data_source.DeviceAudioCapabilitiesImpl.Companion.container3gpp
import com.angelonmx.soncorder.audio_config.domain.api.AudioConfigReadRepository
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.Resolution
import com.angelonmx.soncorder.entities.audio_settings.SettingsState
import com.angelonmx.soncorder.recorder.domain.events.SystemEvent
import com.angelonmx.soncorder.recorder.domain.events.SystemEventObserver
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorder
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorderFactory
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFile
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFileFactory
import com.angelonmx.soncorder.recorder.domain.recorder.RecordAudioUseCase
import com.angelonmx.soncorder.recorder.domain.recorder.RecordingState
import com.angelonmx.soncorder.recorder.domain.recorder.Stopwatch
import com.angelonmx.soncorder.recorder.domain.settings.UserSettings
import com.angelonmx.soncorder.recorder.domain.settings.UserSettingsReadRepository
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.core.IsInstanceOf.instanceOf
import org.junit.Assert.assertEquals
import org.junit.Test

// todo: make all mocks relaxed
// todo: move to domain/recorder module
// todo: refactor Codec and Container to remove references to MediaRecorder ints
class RecordAudioUseCaseTest {

    val fakeAudioSettings = SettingsState(
        0, container3gpp,
        codecAmrNb, AudioChannels.MONO, 0,
        // todo: redesign this api
        Resolution.Bitrate(0f) as Resolution<BitRateSettingType.BitRateDiscreteValues>,
    )

    val fakeUserSettings = UserSettings(
        stopOnLowBattery = false,
        stopOnLowStorage = false,
        pauseOnCall = false,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `When low battery, stop if setting enabled`() = runTest {
        val scope = this

        val settings = fakeUserSettings.copy(
            stopOnLowBattery = true
        )

        val userSettingsProvider = object : UserSettingsReadRepository {
            val _state = MutableStateFlow(settings)
            override val userSettings: StateFlow<UserSettings>
                get() = _state
        }

        val settingsProvider = object : AudioConfigReadRepository {
            override val state: StateFlow<SettingsState<*>>
                get() = MutableStateFlow(fakeAudioSettings)

            override fun currentSettings(): SettingsState<*> = fakeAudioSettings
        }

        val observer = object : SystemEventObserver {

            override val eventsFlow = MutableSharedFlow<SystemEvent>()

            fun sendEvent() = scope.launch {
                eventsFlow.emit(SystemEvent.LOW_BATTERY)
            }

        }

        fun createUseCase() = RecordAudioUseCase(
            settingsProvider,
            scope = backgroundScope,
            dispatcher = UnconfinedTestDispatcher(testScheduler),
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
            notificationsManager = mockk(relaxed = true), // todo: remove mocking and this dependency too
            systemEventObserver = observer,
            outputFileFactory = object : OutputFileFactory {
                override fun create(namePattern: String, format: Container) = object : OutputFile {

                    override fun close() {

                    }

                    override fun open() {

                    }

                    override fun updateMetadata(duration: Long) {

                    }

                    override fun writeFrom(source: java.io.File) {

                    }

                    override fun switchToWav() {

                    }

                }
            },
            recorderFactory = object : AudioRecorderFactory {
                override fun create(file: OutputFile): AudioRecorder {
                    return mockk(relaxed = true) // todo: return fake impl?
                }
            },
            stopwatch = object : Stopwatch {
                override val timer: StateFlow<Long>
                    get() = MutableStateFlow(0L)

                override fun start() {}

                override fun stop() {}

                override fun pause() {}

                override fun resume() {}

                override fun clear() {}
            },
            userSettings = userSettingsProvider,
        )

        var useCase = createUseCase()

        useCase.start()

        observer.sendEvent().join()

        assertEquals(RecordingState.Stopping, useCase.state.value)

        useCase.stop()

        userSettingsProvider._state.value = settings.copy(
            stopOnLowBattery = false
        )

        useCase = createUseCase()
        useCase.start()

        observer.sendEvent().join()

        assertThat(useCase.state.value, instanceOf(RecordingState.Recording::class.java))
    }

}
