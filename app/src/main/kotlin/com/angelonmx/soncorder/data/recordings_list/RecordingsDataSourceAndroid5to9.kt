package com.angelonmx.soncorder.data.recordings_list

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import com.angelonmx.soncorder.domain.recordings_list.Recording
import com.angelonmx.soncorder.recording.StoragePaths
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class RecordingsDataSourceAndroid5to9 @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
): RecordingsDataSource {

    override fun getCursorForRecordingsFolder(): Cursor? {
        val dateColumn = MediaStore.Audio.Media.DATE_ADDED

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            dateColumn,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATA,
        )

        val selection = "${MediaStore.Audio.Media.DATA} LIKE ?"
        val selectionArgs = arrayOf(
            Environment.getExternalStorageDirectory().absolutePath + "/Music/" +
                StoragePaths.appFolder + "/" + "%",
        )

        // sort by date descending
        val sortOrder = "$dateColumn DESC"

        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )

        return cursor
    }

    override suspend fun getRecordings() = withContext(ioDispatcher) {
        val recordings = mutableListOf<Recording>()

        val dateColumn = MediaStore.Audio.Media.DATE_ADDED

        getCursorForRecordingsFolder()?.use { cursor ->

            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn =
                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val durationColumn =
                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateTakenColumn = cursor.getColumnIndexOrThrow(dateColumn)
            val mimeTypeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val dataColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                // Get values of columns for a given video.
                val id = cursor.getLong(idColumn)
                val name = cursor.getString(nameColumn)
                val duration = cursor.getLong(durationColumn)
                val size = cursor.getInt(sizeColumn)
                val dateTaken = cursor.getLong(dateTakenColumn)
                val mimeType = cursor.getString(mimeTypeColumn)

                val contentUri: Uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id
                )

                // Stores column values and the contentUri in a local object
                // that represents the media file.
                val folder = if (dataColumn >= 0) {
                    folderFromFilePath(cursor.getString(dataColumn))
                } else ""

                recordings.add(
                    Recording(id, contentUri, name, duration, size, dateTaken, mimeType, folder)
                )
            }

        }

        return@withContext recordings
    }

    override fun createRecordingFile(name: String, mimeType: String, folder: String): Uri {
        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)

            // "RELATIVE_PATH" only appeared in android 10
            val folderPath =
                Environment.getExternalStorageDirectory().absolutePath + "/Music/" +
                    StoragePaths.appFolder + "/" +
                    (if (folder.isBlank()) "" else folder.trim().trim('/') + "/")
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            val fullFileName = if (name.endsWith(".$extension", ignoreCase = true)) {
                name
            } else {
                "$name.$extension"
            }
            put(
                MediaStore.MediaColumns.DATA,
                folderPath + fullFileName
            )
            val folder = File(folderPath)
            if (!folder.exists()) folder.mkdirs()
        }

        val uri =
            resolver.insert(//MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, contentValues
            )

        return uri!!
    }

    private fun folderFromFilePath(path: String?): String {
        if (path.isNullOrBlank()) return ""
        val root = Environment.getExternalStorageDirectory().absolutePath +
            "/Music/" + StoragePaths.appFolder + "/"
        if (!path.startsWith(root)) return ""
        val relative = path.removePrefix(root)
        return relative.substringBeforeLast('/', "").trim('/')
    }

}
