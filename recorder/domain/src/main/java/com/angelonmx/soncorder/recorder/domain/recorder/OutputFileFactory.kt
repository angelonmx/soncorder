package com.angelonmx.soncorder.recorder.domain.recorder

import com.angelonmx.soncorder.entities.audio_settings.Container

interface OutputFileFactory {
    fun create(
        namePattern: String,
        format: Container,
    ) : OutputFile
}
