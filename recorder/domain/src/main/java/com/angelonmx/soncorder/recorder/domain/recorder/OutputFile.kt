package com.angelonmx.soncorder.recorder.domain.recorder

import java.io.File

interface OutputFile {

    fun open()

    fun close()

    fun updateMetadata(duration: Long)

    /** Escribe el contenido final del archivo (ya codificado) en la grabacion. */
    fun writeFrom(source: File)

    /** Cambia la grabacion a WAV, para cuando no se pudo codificar al formato pedido. */
    fun switchToWav()

}
