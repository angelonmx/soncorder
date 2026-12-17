package com.angelonmx.soncorder.audio_config.presentation.view

import com.arkivanov.mvikotlin.core.view.MviView
import com.angelonmx.soncorder.audio_config.presentation.store.AudioSettingsStore

interface AudioSettingsView : MviView<AudioSettingsStore.State, AudioSettingsStore.Intent>
