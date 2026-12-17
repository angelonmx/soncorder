package com.angelonmx.soncorder.ui.profiles

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.angelonmx.soncorder.R
import com.angelonmx.soncorder.audio.effects.EffectSettings
import com.angelonmx.soncorder.audio.input.InputDevicePreference
import com.angelonmx.soncorder.audio.input.InputDeviceResolver
import com.angelonmx.soncorder.audio.encode.AudioFormatEncoder
import com.angelonmx.soncorder.audio_config.domain.impl.DeviceAudioCapabilities
import com.angelonmx.soncorder.audio_config.domain.impl.PcmBitDepthOption
import com.angelonmx.soncorder.audio_config.domain.impl.availableCodecs
import com.angelonmx.soncorder.databinding.FragmentProfileEditorBinding
import com.angelonmx.soncorder.entities.audio_settings.AudioChannels
import com.angelonmx.soncorder.entities.audio_settings.BitRateSettingType
import com.angelonmx.soncorder.entities.audio_settings.Codec
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import com.angelonmx.soncorder.profiles.domain.RecordingProfile
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Editor de un perfil. Todos los ajustes viven aqui: formato, calidad, fuente
 * del microfono y efectos. Al encender el interruptor de un efecto sus ajustes
 * se despliegan en esta misma pantalla; no hay boton de "ajustar" ni ajustes
 * globales de efectos.
 */
@AndroidEntryPoint
class ProfileEditorFragment : Fragment() {

    @Inject
    lateinit var profiles: ProfileRepository

    @Inject
    lateinit var capabilities: DeviceAudioCapabilities

    @Inject
    lateinit var formatEncoder: AudioFormatEncoder

    @Inject
    lateinit var inputDevices: InputDeviceResolver

    private var _binding: FragmentProfileEditorBinding? = null
    private val binding get() = _binding!!

    private var current: RecordingProfile? = null

    private var containers: List<Container> = emptyList()
    private var codecs: List<Codec<*>> = emptyList()
    private var sampleRates: List<Int> = emptyList()
    private var resolutionLabels: List<String> = emptyList()
    private var resolutionValues: List<Any> = emptyList()
    private val sourceOptions get() = capabilities.audioSourceOptions

    private lateinit var equalizerCard: MaterialCardView
    private lateinit var limiterCard: MaterialCardView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentProfileEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val profileId = arguments?.getString(ProfilesFragment.ARG_PROFILE_ID)
        current = profileId?.let { profiles.getById(it) } ?: newProfileFromSelected()

        containers = capabilities.containers
        binding.profileFormatInput.setText(
            current!!.container?.let { id -> containers.firstOrNull { it.id == id }?.displayName }
                ?: containers.first().displayName,
            false,
        )
        binding.profileFormatInput.setAdapter(
            dropdown(containers.map { it.displayName })
        )
        binding.profileFormatInput.setOnItemClickListener { _, _, position, _ ->
            applyContainer(containers[position])
        }

        binding.profileNameInput.setText(current!!.name)
        binding.profileSampleRateInput.setAdapter(dropdown(emptyList()))
        binding.profileCodecInput.setAdapter(dropdown(emptyList()))
        binding.profileResolutionInput.setAdapter(dropdown(emptyList()))
        binding.profileChannelsInput.setAdapter(
            dropdown(listOf(getString(R.string.channels_mono), getString(R.string.channels_stereo)))
        )
        binding.profileChannelsInput.setText(
            if (current!!.channels == AudioChannels.STEREO) getString(R.string.channels_stereo)
            else getString(R.string.channels_mono),
            false,
        )
        binding.profileChannelsInput.setOnItemClickListener { _, _, position, _ ->
            current = current!!.copy(
                channels = if (position == 1) AudioChannels.STEREO else AudioChannels.MONO
            )
        }

        binding.profileSourceInput.setAdapter(dropdown(sourceOptions.map { it.name }))
        binding.profileSourceInput.setText(
            sourceOptions.firstOrNull { it.value == current!!.audioSource }?.name
                ?: sourceOptions.first().name,
            false,
        )
        binding.profileSourceInput.setOnItemClickListener { _, _, position, _ ->
            current = current!!.copy(audioSource = sourceOptions[position].value)
        }

        binding.profileCodecInput.setOnItemClickListener { _, _, position, _ ->
            applyCodec(codecs[position])
        }
        binding.profileResolutionInput.setOnItemClickListener { _, _, position, _ ->
            applyResolution(position)
        }
        binding.profileSampleRateInput.setOnItemClickListener { _, _, position, _ ->
            current = current!!.copy(sampleRate = sampleRates[position])
        }

        setupInputDevice()

        buildEffectsSection()

        binding.editorSave.setOnClickListener { save() }
        binding.editorCancel.setOnClickListener { findNavController().navigateUp() }

        applyContainer(containers.firstOrNull { it.id == current!!.container } ?: containers.first())
    }

    /** Opciones del ajuste de dispositivo de entrada, en el orden que se muestran. */
    private val inputDeviceOptions = mutableListOf<InputDevicePreference>()

    /**
     * Ajuste de dispositivo de entrada: "a decision de Android" (lo de hoy),
     * "microfono del telefono" y los dispositivos que el telefono reporta en
     * este momento. Se guarda el tipo, no un id: si el Bluetooth ya no esta,
     * se avisa aqui y al grabar se usa la decision de Android.
     */
    private fun setupInputDevice() {
        inputDeviceOptions.clear()
        inputDeviceOptions += InputDevicePreference.SYSTEM
        inputDeviceOptions += InputDevicePreference.BUILTIN_MIC
        for (type in inputDevices.availableTypes()) {
            val preference = InputDevicePreference.entries.firstOrNull { it.audioDeviceType == type }
            if (preference != null && preference != InputDevicePreference.SYSTEM &&
                preference !in inputDeviceOptions
            ) {
                inputDeviceOptions += preference
            }
        }

        val saved = current!!.inputDevicePreference
        if (saved !in inputDeviceOptions) inputDeviceOptions += saved

        binding.profileDeviceInput.setAdapter(dropdown(inputDeviceOptions.map(::inputDeviceLabel)))
        binding.profileDeviceInput.setText(inputDeviceLabel(saved), false)
        binding.profileDeviceInput.contentDescription = inputDeviceLabel(saved)
        binding.profileDeviceLayout.error = if (inputDevices.isMissing(saved)) {
            getString(R.string.profile_editor_input_device_missing)
        } else {
            null
        }

        binding.profileDeviceInput.setOnItemClickListener { _, _, position, _ ->
            val chosen = inputDeviceOptions[position]
            current = current!!.copy(inputDevice = chosen.name)
            binding.profileDeviceInput.contentDescription = inputDeviceLabel(chosen)
            binding.profileDeviceLayout.error = if (inputDevices.isMissing(chosen)) {
                getString(R.string.profile_editor_input_device_missing)
            } else {
                null
            }
        }
    }

    private fun inputDeviceLabel(preference: InputDevicePreference): String = when (preference) {
        InputDevicePreference.SYSTEM -> getString(R.string.input_device_system)
        InputDevicePreference.BUILTIN_MIC -> getString(R.string.input_device_builtin)
        InputDevicePreference.BLUETOOTH_SCO -> getString(R.string.input_device_bluetooth)
        InputDevicePreference.WIRED_HEADSET -> getString(R.string.input_device_wired)
        InputDevicePreference.USB_DEVICE,
        InputDevicePreference.USB_HEADSET,
        -> getString(R.string.input_device_usb)
    }

    private fun newProfileFromSelected(): RecordingProfile {
        val base = profiles.selectedProfile() ?: RecordingProfile.defaults().first()
        return base.copy(id = java.util.UUID.randomUUID().toString(), name = "", builtIn = false)
    }

    private fun dropdown(labels: List<String>): ArrayAdapter<String> =
        ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, labels)

    // ---------------- formato, codec, frecuencia, resolucion ----------------

    private fun applyContainer(container: Container) {
        containers.firstOrNull { it.id == container.id }?.let {
            binding.profileFormatInput.setText(it.displayName, false)
        }
        // el contenedor elegido se guarda en el perfil: antes se conservaba el
        // anterior y por eso salian combinaciones imposibles como WAV con Opus
        current = current!!.copy(containerId = container.id.name)

        // si el telefono no puede con este formato, se dice aqui y con el motivo
        binding.profileFormatLayout.error = formatEncoder.unavailableReason(container.id)
        codecs = container.availableCodecs(capabilities)
        binding.profileCodecInput.setAdapter(dropdown(codecs.map { it.displayName }))

        val codec = codecs.firstOrNull { it.id == current!!.codec } ?: codecs.first()
        applyCodec(codec)
    }

    private fun applyCodec(codec: Codec<*>) {
        binding.profileCodecInput.setText(codec.displayName, false)

        sampleRates = codec.supportedSampleRates
            .intersect(capabilities.sampleRatesSupportedByDevice)
            .sorted()
            .ifEmpty { codec.supportedSampleRates }

        binding.profileSampleRateInput.setAdapter(
            dropdown(sampleRates.map { "${it / 1000} kHz" })
        )
        val rate = current!!.sampleRate.takeIf { it in sampleRates }
            ?: sampleRates.lastOrNull() ?: current!!.sampleRate
        binding.profileSampleRateInput.setText("${rate / 1000} kHz", false)

        resolutionLabels = emptyList<String>().toMutableList()
        val labels = mutableListOf<String>()
        val values = mutableListOf<Any>()

        when (val options = codec.resolutionOptions) {
            is BitRateSettingType.BitDepthDiscreteValues -> {
                options.availableOptions.forEach { depth ->
                    labels += bitDepthLabel(depth)
                    values += depth
                }
            }

            is BitRateSettingType.BitRateDiscreteValues -> {
                options.bitRateOptions.forEach { rateKbps ->
                    labels += "$rateKbps kbps"
                    values += rateKbps
                }
            }

            is BitRateSettingType.BitRateContinuousRange -> {
                var value = options.min
                while (value <= options.max) {
                    labels += "${value.toInt()} kbps"
                    values += value
                    value += 16f
                }
            }

            is BitRateSettingType.BitRateValues -> {
                labels += "${options.default} kbps"
                values += options.default
            }

            BitRateSettingType.None -> {
                labels += getString(R.string.profile_editor_resolution_fixed)
                values += Unit
            }
        }

        resolutionLabels = labels
        resolutionValues = values
        binding.profileResolutionInput.setAdapter(dropdown(labels))

        val selectedLabel = labels.firstOrNull() ?: ""
        binding.profileResolutionInput.setText(selectedLabel, false)
        applyResolution(0)

        current = current!!.copy(
            codecId = codec.id.name,
            sampleRate = rate,
        )
    }

    private fun applyResolution(position: Int) {
        val label = resolutionLabels.getOrElse(position) { "" }
        binding.profileResolutionInput.setText(label, false)
        when (val value = resolutionValues.getOrNull(position)) {
            is PcmBitDepthOption -> current = current!!.copy(
                bitDepth = value.name,
                bitRateKbps = null,
            )

            is Float -> current = current!!.copy(
                bitRateKbps = value,
                bitDepth = null,
            )

            else -> current = current!!.copy(bitRateKbps = null, bitDepth = null)
        }
    }

    private fun bitDepthLabel(depth: com.angelonmx.soncorder.entities.audio_settings.BitDepthOption): String =
        when (depth) {
            PcmBitDepthOption.PCM_BIT_FLOAT -> getString(R.string.bit_depth_float)
            PcmBitDepthOption.PCM_16BIT_INT -> getString(R.string.bit_depth_16)
            else -> depth.displayName
        }

    // ---------------- efectos ----------------

    private fun buildEffectsSection() {
        binding.effectsContainer.removeAllViews()

        val equalizer = current!!.effects.filterIsInstance<EffectSettings.Equalizer>()
            .firstOrNull() ?: EffectSettings.Equalizer()
        val limiter = current!!.effects.filterIsInstance<EffectSettings.Limiter>()
            .firstOrNull() ?: EffectSettings.Limiter()

        equalizerCard = effectCard(
            title = getString(R.string.effect_equalizer),
            enabled = equalizer.enabled,
            onToggle = { enabled ->
                current = current!!.copy(effects = replaceEffect(equalizer.copy(enabled = enabled)))
            },
        ) { content ->
            buildEqualizerControls(content, equalizer)
        }

        limiterCard = effectCard(
            title = getString(R.string.effect_limiter),
            enabled = limiter.enabled,
            onToggle = { enabled ->
                current = current!!.copy(effects = replaceEffect(limiter.copy(enabled = enabled)))
            },
        ) { content ->
            buildLimiterControls(content, limiter)
        }

        buildAdvancedEffects()
    }

    /**
     * Los efectos que no son el ecualizador ni el limitador: cada uno con su
     * interruptor y sus ajustes, igual que los demas.
     */
    private fun buildAdvancedEffects() {
        val highPass = effectOf<EffectSettings.HighPass>() ?: EffectSettings.HighPass()
        effectCard(
            title = getString(R.string.effect_high_pass),
            enabled = highPass.enabled,
            onToggle = { enabled -> updateEffect(highPass.copy(enabled = enabled)) },
        ) { content ->
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_cutoff_hz),
                    min = EffectSettings.HighPass.MIN_HZ.toInt(),
                    max = EffectSettings.HighPass.MAX_HZ.toInt(),
                    initial = highPass.cutoffHz.toInt(),
                    unit = "Hz",
                    onChange = { value -> updateEffect(highPass.copy(cutoffHz = value.toFloat())) },
                )
            )
        }

        val noiseGate = effectOf<EffectSettings.NoiseGate>() ?: EffectSettings.NoiseGate()
        effectCard(
            title = getString(R.string.effect_noise_gate),
            enabled = noiseGate.enabled,
            onToggle = { enabled -> updateEffect(noiseGate.copy(enabled = enabled)) },
        ) { content ->
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_threshold_db),
                    min = EffectSettings.NoiseGate.MIN_THRESHOLD_DB.toInt(),
                    max = EffectSettings.NoiseGate.MAX_THRESHOLD_DB.toInt(),
                    initial = noiseGate.thresholdDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(noiseGate.copy(thresholdDb = value.toFloat())) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_depth_db),
                    min = 0,
                    max = EffectSettings.NoiseGate.MAX_DEPTH_DB.toInt(),
                    initial = noiseGate.depthDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(noiseGate.copy(depthDb = value.toFloat())) },
                )
            )
        }

        val deEsser = effectOf<EffectSettings.DeEsser>() ?: EffectSettings.DeEsser()
        effectCard(
            title = getString(R.string.effect_de_esser),
            enabled = deEsser.enabled,
            onToggle = { enabled -> updateEffect(deEsser.copy(enabled = enabled)) },
        ) { content ->
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_center_hz),
                    min = EffectSettings.DeEsser.MIN_HZ.toInt(),
                    max = EffectSettings.DeEsser.MAX_HZ.toInt(),
                    initial = deEsser.centerHz.toInt(),
                    unit = "Hz",
                    onChange = { value -> updateEffect(deEsser.copy(centerHz = value.toFloat())) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_threshold_db),
                    min = EffectSettings.DeEsser.MIN_THRESHOLD_DB.toInt(),
                    max = EffectSettings.DeEsser.MAX_THRESHOLD_DB.toInt(),
                    initial = deEsser.thresholdDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(deEsser.copy(thresholdDb = value.toFloat())) },
                )
            )
        }

        val compressor = effectOf<EffectSettings.Compressor>() ?: EffectSettings.Compressor()
        effectCard(
            title = getString(R.string.effect_compressor),
            enabled = compressor.enabled,
            onToggle = { enabled -> updateEffect(compressor.copy(enabled = enabled)) },
        ) { content ->
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_threshold_db),
                    min = EffectSettings.Compressor.MIN_THRESHOLD_DB.toInt(),
                    max = EffectSettings.Compressor.MAX_THRESHOLD_DB.toInt(),
                    initial = compressor.thresholdDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(compressor.copy(thresholdDb = value.toFloat())) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_ratio),
                    min = EffectSettings.Compressor.MIN_RATIO.toInt(),
                    max = EffectSettings.Compressor.MAX_RATIO.toInt(),
                    initial = compressor.ratio.toInt(),
                    unit = ":1",
                    onChange = { value -> updateEffect(compressor.copy(ratio = value.toFloat())) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_attack_ms),
                    min = EffectSettings.Compressor.MIN_ATTACK_MS,
                    max = EffectSettings.Compressor.MAX_ATTACK_MS,
                    initial = compressor.attackMs,
                    unit = "ms",
                    onChange = { value -> updateEffect(compressor.copy(attackMs = value)) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_release_ms),
                    min = EffectSettings.Compressor.MIN_RELEASE_MS,
                    max = EffectSettings.Compressor.MAX_RELEASE_MS,
                    initial = compressor.releaseMs,
                    unit = "ms",
                    onChange = { value -> updateEffect(compressor.copy(releaseMs = value)) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_makeup_db),
                    min = EffectSettings.Compressor.MIN_MAKEUP_DB.toInt(),
                    max = EffectSettings.Compressor.MAX_MAKEUP_DB.toInt(),
                    initial = compressor.makeupDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(compressor.copy(makeupDb = value.toFloat())) },
                )
            )
        }

        val autoGain = effectOf<EffectSettings.AutoGain>() ?: EffectSettings.AutoGain()
        effectCard(
            title = getString(R.string.effect_auto_gain),
            enabled = autoGain.enabled,
            onToggle = { enabled -> updateEffect(autoGain.copy(enabled = enabled)) },
        ) { content ->
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_target_db),
                    min = EffectSettings.AutoGain.MIN_TARGET_DB.toInt(),
                    max = EffectSettings.AutoGain.MAX_TARGET_DB.toInt(),
                    initial = autoGain.targetDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(autoGain.copy(targetDb = value.toFloat())) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_max_gain_db),
                    min = 0,
                    max = EffectSettings.AutoGain.MAX_MAX_GAIN_DB.toInt(),
                    initial = autoGain.maxGainDb.toInt(),
                    unit = "dB",
                    onChange = { value -> updateEffect(autoGain.copy(maxGainDb = value.toFloat())) },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_speed_ms),
                    min = EffectSettings.AutoGain.MIN_SPEED_MS,
                    max = EffectSettings.AutoGain.MAX_SPEED_MS,
                    initial = autoGain.speedMs,
                    unit = "ms",
                    onChange = { value -> updateEffect(autoGain.copy(speedMs = value)) },
                )
            )
        }

        val silenceRemover = effectOf<EffectSettings.SilenceRemover>()
            ?: EffectSettings.SilenceRemover()
        effectCard(
            title = getString(R.string.effect_silence_remover),
            enabled = silenceRemover.enabled,
            onToggle = { enabled -> updateEffect(silenceRemover.copy(enabled = enabled)) },
        ) { content ->
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_threshold_db),
                    min = EffectSettings.SilenceRemover.MIN_THRESHOLD_DB.toInt(),
                    max = EffectSettings.SilenceRemover.MAX_THRESHOLD_DB.toInt(),
                    initial = silenceRemover.thresholdDb.toInt(),
                    unit = "dB",
                    onChange = { value ->
                        updateEffect(silenceRemover.copy(thresholdDb = value.toFloat()))
                    },
                )
            )
            content.addView(
                sliderRow(
                    label = getString(R.string.effect_hold_ms),
                    min = EffectSettings.SilenceRemover.MIN_HOLD_MS,
                    max = EffectSettings.SilenceRemover.MAX_HOLD_MS,
                    initial = silenceRemover.holdMs,
                    unit = "ms",
                    onChange = { value -> updateEffect(silenceRemover.copy(holdMs = value)) },
                )
            )
        }
    }

    private inline fun <reified T : EffectSettings> effectOf(): T? =
        current?.effects?.filterIsInstance<T>()?.firstOrNull()

    /** Cambia el efecto del mismo tipo y deja los demas como estan. */
    private fun updateEffect(effect: EffectSettings) {
        current = current?.copy(
            effects = current!!.effects.map {
                if (it::class == effect::class) effect else it
            }
        )
    }

    private fun replaceEffect(effect: EffectSettings): List<EffectSettings> =
        current!!.effects.map {
            when {
                it is EffectSettings.Equalizer && effect is EffectSettings.Equalizer -> effect
                it is EffectSettings.Limiter && effect is EffectSettings.Limiter -> effect
                else -> it
            }
        }

    private fun effectCard(
        title: String,
        enabled: Boolean,
        onToggle: (Boolean) -> Unit,
        buildContent: (LinearLayout) -> Unit,
    ): MaterialCardView {
        val card = MaterialCardView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = (16 * resources.displayMetrics.density).toInt() }
            setContentPadding(24, 16, 24, 16)
        }

        val column = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
        }

        val switch = MaterialSwitch(requireContext()).apply {
            text = title
            isChecked = enabled
            contentDescription = getString(R.string.effect_toggle_desc, title)
        }

        val content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (enabled) View.VISIBLE else View.GONE
        }

        switch.setOnCheckedChangeListener { _, checked ->
            content.visibility = if (checked) View.VISIBLE else View.GONE
            onToggle(checked)
        }

        buildContent(content)

        column.addView(switch)
        column.addView(content)
        card.addView(column)

        binding.effectsContainer.addView(card)
        return card
    }

    private fun buildEqualizerControls(container: LinearLayout, equalizer: EffectSettings.Equalizer) {
        val gains = equalizer.gainsDb.toMutableList()

        container.addView(sliderRow(
            label = getString(R.string.effect_preamp_desc),
            min = EffectSettings.Equalizer.MIN_PREAMP_DB.toInt(),
            max = EffectSettings.Equalizer.MAX_PREAMP_DB.toInt(),
            initial = equalizer.preampDb.toInt(),
            unit = "dB",
            onChange = { value ->
                current = current!!.copy(
                    effects = replaceEffect(
                        (current!!.effects.filterIsInstance<EffectSettings.Equalizer>().first())
                            .copy(preampDb = value.toFloat())
                    )
                )
            },
        ))

        EffectSettings.Equalizer.BAND_LABELS.forEachIndexed { index, bandLabel ->
            container.addView(sliderRow(
                label = getString(R.string.effect_band_desc, bandLabel),
                min = EffectSettings.Equalizer.MIN_GAIN_DB.toInt(),
                max = EffectSettings.Equalizer.MAX_GAIN_DB.toInt(),
                initial = gains.getOrElse(index) { 0f }.toInt(),
                unit = "dB",
                onChange = { value ->
                    gains[index] = value.toFloat()
                    val updated = current!!.effects
                        .filterIsInstance<EffectSettings.Equalizer>()
                        .first()
                        .copy(gainsDb = gains.toList())
                    current = current!!.copy(effects = replaceEffect(updated))
                },
            ))
        }
    }

    private fun buildLimiterControls(container: LinearLayout, limiter: EffectSettings.Limiter) {
        container.addView(sliderRow(
            label = getString(R.string.effect_threshold_desc),
            min = EffectSettings.Limiter.MIN_THRESHOLD_DB.toInt(),
            max = EffectSettings.Limiter.MAX_THRESHOLD_DB.toInt(),
            initial = limiter.thresholdDb.toInt(),
            unit = "dB",
            onChange = { value ->
                val updated = current!!.effects
                    .filterIsInstance<EffectSettings.Limiter>()
                    .first()
                    .copy(thresholdDb = value.toFloat())
                current = current!!.copy(effects = replaceEffect(updated))
            },
        ))

        container.addView(sliderRow(
            label = getString(R.string.effect_release_desc),
            min = EffectSettings.Limiter.MIN_RELEASE_MS,
            max = EffectSettings.Limiter.MAX_RELEASE_MS,
            initial = limiter.releaseMs,
            unit = "ms",
            onChange = { value ->
                val updated = current!!.effects
                    .filterIsInstance<EffectSettings.Limiter>()
                    .first()
                    .copy(releaseMs = value)
                current = current!!.copy(effects = replaceEffect(updated))
            },
        ))
    }

    /** Fila con etiqueta visible, control y valor; todo etiquetado para TalkBack. */
    private fun sliderRow(
        label: String,
        min: Int,
        max: Int,
        initial: Int,
        unit: String,
        onChange: (Int) -> Unit,
    ): LinearLayout {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }

        val labelView = TextView(requireContext()).apply {
            text = label
            textSize = 15f
        }

        val valueView = TextView(requireContext()).apply {
            text = "$initial $unit"
            textSize = 14f
        }

        val seekBar = SeekBar(requireContext()).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (initial - min).coerceIn(0, this.max)
            contentDescription = "$label: $initial $unit"
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                val value = min + progress
                valueView.text = "$value $unit"
                bar.contentDescription = "$label: $value $unit"
                onChange(value)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        row.addView(labelView)
        row.addView(valueView)
        row.addView(seekBar)
        return row
    }

    // ---------------- guardar ----------------

    private fun save() {
        val profile = current ?: return
        val name = binding.profileNameInput.text?.toString()?.trim().orEmpty()

        if (name.isBlank()) {
            binding.profileNameLayout.error = getString(R.string.profile_editor_name_required)
            binding.profileNameInput.requestFocus()
            return
        }

        val toSave = profile.copy(name = RecordingProfile.sanitizeName(name))
        profiles.save(toSave)
        Toast.makeText(requireContext(), R.string.profile_editor_saved, Toast.LENGTH_SHORT).show()
        findNavController().navigateUp()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
