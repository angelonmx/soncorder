package com.angelonmx.soncorder.recorder.domain.recorder

interface OutputFile {

    fun open()

    fun close()

    fun updateMetadata(duration: Long)

}
