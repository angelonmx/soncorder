package com.angelonmx.soncorder.domain.recorder

import android.content.ContentValues
import android.content.Context
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.angelonmx.soncorder.data.recordings_list.RecordingsListRepository
import com.angelonmx.soncorder.recording.RecordingSetup
import com.angelonmx.soncorder.entities.audio_settings.Container
import com.angelonmx.soncorder.entities.audio_settings.ContainerId
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFile
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFileFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

class OutputFileImpl(
    private val context: Context,
    repo: RecordingsListRepository,
    namePattern: String,
    val format: Container,
    setup: RecordingSetup,
) : OutputFile {

    private val dateFormat = SimpleDateFormat(namePattern, Locale.getDefault())

    private val fileName: String = setup.name
        ?.let(::sanitizeFileName)
        ?.takeIf { it.isNotBlank() }
        ?: dateFormat.format(Date(System.currentTimeMillis()))

    private val folder: String = setup.folder

    // El nombre lleva su extension puesta: si se deja a MediaStore, en algunos
    // telefonos (Samsung) un audio/mp4 puede salir con extension que no toca.
    // http://androidxref.com/4.4.4_r1/xref/frameworks/base/media/java/android/media/MediaFile.java#174
    val fileUri = repo.createRecordingFile(
        "$fileName.${extensionFor(format)}", format.mimeType, folder,
    )

    lateinit var descriptor: ParcelFileDescriptor

    private var closed = false

    override fun open() {
        descriptor = context.contentResolver.openFileDescriptor(fileUri, "rw")!!
        closed = false
    }

    override fun close() {
        if (!closed && ::descriptor.isInitialized) {
            runCatching { descriptor.close() }
            closed = true
        }
    }

    /** Escribe el contenido final (ya codificado) en la grabacion de MediaStore. */
    override fun writeFrom(source: java.io.File) {
        close()
        val output = context.contentResolver.openOutputStream(fileUri, "wt")
            ?: error("No se pudo abrir la grabacion para escribir")
        output.use { out ->
            source.inputStream().use { input -> input.copyTo(out) }
        }
    }

    /**
     * Deja la grabacion como WAV. Se usa cuando el telefono no pudo codificar
     * el formato pedido: preferimos guardar el audio que perderlo.
     */
    override fun switchToWav() {
        close()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$fileName.wav")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav")
        }
        runCatching { context.contentResolver.update(fileUri, values, null, null) }
    }

    private fun extensionFor(format: Container): String = when (format.id) {
        ContainerId.WAV -> "wav"
        ContainerId.MP3 -> "mp3"
        ContainerId.OGG -> "ogg"
        ContainerId.MPEG4 -> "m4a"
        ContainerId.AAC_ADTS -> "aac"
        ContainerId.THREE_GPP -> "3gp"
        ContainerId.AMR_NB, ContainerId.AMR_WB -> "amr"
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "")
            .take(80)

    override fun updateMetadata(duration: Long) {
        context.contentResolver.update(fileUri, ContentValues().apply {
            put(MediaStore.MediaColumns.SIZE, descriptor.statSize)
            put(MediaStore.MediaColumns.DURATION, duration)
        }, null, null)
    }

}

class OutputFileFactoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repo: RecordingsListRepository,
    private val setup: RecordingSetup,
) : OutputFileFactory {

    override fun create(namePattern: String, format: Container) =
        OutputFileImpl(
            context, repo, namePattern, format, setup
        )

}
