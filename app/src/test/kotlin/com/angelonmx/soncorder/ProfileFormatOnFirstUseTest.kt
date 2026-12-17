package com.angelonmx.soncorder

import android.media.MediaRecorder
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.angelonmx.soncorder.audio_config.data.data_source.AudioSettingsDataSourceImpl
import com.angelonmx.soncorder.audio_config.data.data_source.DeviceAudioCapabilitiesImpl.Companion.container3gpp
import com.angelonmx.soncorder.audio_config.domain.api.AudioConfigReadRepository
import com.angelonmx.soncorder.audio_config.domain.impl.AudioSourceOption
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.repository.AudioConfigWriteRepository
import com.angelonmx.soncorder.audio_config.domain.impl.use_cases.SanitizeSettingsUseCase
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.CodecId
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import com.angelonmx.soncorder.entities.audio_settings.Resolution
import com.angelonmx.soncorder.entities.audio_settings.SettingsState
import com.angelonmx.soncorder.profiles.domain.ApplyProfileUseCase
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import com.angelonmx.soncorder.recorder.domain.events.SystemEvent
import com.angelonmx.soncorder.recorder.domain.events.SystemEventObserver
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorder
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorderFactory
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFile
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFileFactory
import com.angelonmx.soncorder.recorder.domain.recorder.RecordAudioUseCase
import com.angelonmx.soncorder.recorder.domain.recorder.Stopwatch
import com.angelonmx.soncorder.recorder.domain.settings.UserSettings
import com.angelonmx.soncorder.recorder.domain.settings.UserSettingsReadRepository
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Reproduce lo que reporto el usuario: instalar la app, no tocar el perfil y
 * grabar con el. El formato tiene que ser el del perfil desde la primera
 * grabacion, sin abrir ni guardar el perfil antes.
 *
 * La copia de la logica del repositorio (stateIn) y de la escritura es
 * intencional: esas dos clases son internal del modulo audio_config:data y no
 * se pueden construir desde aqui. Es el mismo codigo, linea por linea.
 */
@Config(sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ProfileFormatOnFirstUseTest {

    private val codecAac: Codec<BitRateSettingType.BitRateDiscreteValues> = Codec(
        id = CodecId.AAC,
        value = MediaRecorder.AudioEncoder.AAC,
        displayName = "AAC",
        supportedSampleRates = listOf(44_100, 48_000),
        resolutionOptions = BitRateSettingType.BitRateDiscreteValues(
            bitRateOptions = listOf(128f, 192f),
            default = 192f,
        ),
    )

    private val containerMpeg4 = Container(
        id = ContainerId.MPEG4,
        value = MediaRecorder.OutputFormat.MPEG_4,
        displayName = "MPEG4",
        mimeType = "audio/mp4",
        supportedCodecIds = listOf(CodecId.AAC),
    )

    private val capabilities = object : DeviceAudioCapabilities {
        override val sampleRatesSupportedByDevice = sortedSetOf(44_100, 48_000)
        override val containers = listOf(container3gpp, containerMpeg4)
        override val containersMap = mapOf(
            container3gpp.value to container3gpp,
            containerMpeg4.value to containerMpeg4,
        )
        override val codecs = listOf(codecAac)
        override val codecById = mapOf(CodecId.AAC to codecAac as Codec<out BitRateSettingType>)
        override val codecByValue = mapOf(codecAac.value to codecAac as Codec<out BitRateSettingType>)
        override val audioSourceOptions = listOf(
            AudioSourceOption(MediaRecorder.AudioSource.MIC, "Micrófono", ""),
            AudioSourceOption(9, "Sin procesar", ""),
        )
    }

    private fun freshPreferences() = PreferenceManager
        .getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
        .also { it.edit().clear().commit() }

    private fun appScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * El flujo se queda a proposito con el valor viejo (como cuando el motor
     * de grabacion lee antes de que el flujo se actualice). El motor tiene que
     * usar la configuracion guardada, no el flujo.
     */
    private fun readRepository(dataSource: AudioSettingsDataSourceImpl): AudioConfigReadRepository {
        val sanitize = SanitizeSettingsUseCase(capabilities)
        val stale = sanitize(dataSource.getCurrentSettingsState())
        return object : AudioConfigReadRepository {
            override val state: StateFlow<SettingsState<*>> = MutableStateFlow(stale)
            override fun currentSettings(): SettingsState<*> =
                sanitize(dataSource.getCurrentSettingsState())
        }
    }

    private fun writeRepository(
        dataSource: AudioSettingsDataSourceImpl,
    ): AudioConfigWriteRepository {
        val sanitize = SanitizeSettingsUseCase(capabilities)
        return object : AudioConfigWriteRepository {
            override fun setAudioSource(value: Int) = Unit
            override fun setOutputFormat(format: Container) = Unit
            override fun setCodec(codec: Codec<*>) = Unit
            override fun setNumberOfChannels(channels: AudioChannels) = Unit
            override fun setSampleRate(rate: Int) = Unit
            override fun setBitDepth(bitDepth: com.angelonmx.soncorder.entities.audio_settings.BitDepthOption) = Unit
            override fun setBitRate(rate: Float) = Unit

            override fun applyConfiguration(
                audioSource: Int,
                outputFormat: Container,
                codec: Codec<*>,
                channels: AudioChannels,
                sampleRate: Int,
                resolution: Resolution<*>,
            ) {
                dataSource.saveSettingsToDisk(
                    sanitize(
                        dataSource.getCurrentSettingsState(),
                        audioSource = audioSource,
                        outputFormat = outputFormat,
                        encoder = codec,
                        numOfChannels = channels,
                        sampleRate = sampleRate,
                        resolution = resolution,
                    )
                )
            }
        }
    }

    @Test
    fun `el perfil recien instalado graba en su propio formato sin editarlo`() {
        val prefs = freshPreferences()
        val dataSource = AudioSettingsDataSourceImpl(prefs, capabilities)
        val read = readRepository(dataSource)

        // recien instalada: el formato guardado es el de fabrica de Android
        assertEquals(ContainerId.THREE_GPP, read.state.value.outputFormat.id)

        val apple = RecordingProfile.defaults().first { it.name == "Tipo Apple" }

        // lo que hace el dialogo al confirmar: aplicar el perfil, sin editarlo
        val error = ApplyProfileUseCase(capabilities, writeRepository(dataSource)).apply(apple)
        assertNull("el perfil se debe poder aplicar", error)

        // el formato que ve el motor de grabacion al arrancar (lectura fresca)
        val formatoDelMotor = read.currentSettings().outputFormat

        // lo que la grabacion usa para crear el archivo
        var formatoDelArchivo: ContainerId? = null
        val useCase = buildUseCase(read) { formatoDelArchivo = it }

        useCase.start()

        assertEquals(
            "el archivo se debe crear con el formato del perfil, no con el de fabrica",
            ContainerId.MPEG4,
            formatoDelArchivo,
        )
        assertEquals(ContainerId.MPEG4, formatoDelMotor.id)
    }

    private fun buildUseCase(
        settings: AudioConfigReadRepository,
        onFormat: (ContainerId) -> Unit,
    ): RecordAudioUseCase {
        val scope = appScope()
        return RecordAudioUseCase(
            settings,
            scope = scope,
            dispatcher = Dispatchers.Main,
            defaultDispatcher = Dispatchers.Default,
            notificationsManager = mockk(relaxed = true),
            systemEventObserver = object : SystemEventObserver {
                override val eventsFlow = MutableSharedFlow<SystemEvent>()
            },
            outputFileFactory = object : OutputFileFactory {
                override fun create(namePattern: String, format: Container): OutputFile {
                    onFormat(format.id)
                    return object : OutputFile {
                        override fun open() = Unit
                        override fun close() = Unit
                        override fun updateMetadata(duration: Long) = Unit
                        override fun writeFrom(source: java.io.File) = Unit
                        override fun switchToWav() = Unit
                    }
                }
            },
            recorderFactory = object : AudioRecorderFactory {
                override fun create(file: OutputFile): AudioRecorder = mockk(relaxed = true)
            },
            stopwatch = object : Stopwatch {
                override val timer: StateFlow<Long> = MutableStateFlow(0L)
                override fun start() = Unit
                override fun stop() = Unit
                override fun pause() = Unit
                override fun resume() = Unit
                override fun clear() = Unit
            },
            userSettings = object : UserSettingsReadRepository {
                override val userSettings: StateFlow<UserSettings> = MutableStateFlow(
                    UserSettings(stopOnLowBattery = false, stopOnLowStorage = false, pauseOnCall = false)
                )
            },
        )
    }
}
