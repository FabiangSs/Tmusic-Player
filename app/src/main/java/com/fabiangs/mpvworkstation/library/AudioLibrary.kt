package com.fabiangs.mpvworkstation.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.fabiangs.mpvworkstation.model.Track
import com.fabiangs.mpvworkstation.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FolderEntry(
    val name: String,
    val uri: String,
    val isDirectory: Boolean,
    val mimeType: String?,
    val sizeBytes: Long,
) {
    val isAudio: Boolean
        get() = !isDirectory && (mimeType?.startsWith("audio/") == true ||
            name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS)
}

private val AUDIO_EXTENSIONS = setOf(
    "flac", "wav", "mp3", "aac", "m4a", "alac", "ogg", "oga", "opus", "wv",
    "aiff", "aif", "ape", "dsf", "dff", "mka", "mpc", "wma", "m4b", "caf",
)

/**
 * Library access without broad storage permissions:
 *  - MediaStore for the system music index (READ_MEDIA_AUDIO).
 *  - SAF tree/documents for arbitrary folders (user-granted).
 */
class AudioLibrary(private val context: Context) {

    suspend fun scanMediaStore(): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DISPLAY_NAME,
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
            val sort = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            val tracks = mutableListOf<Track>()
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sort,
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val name = cursor.getString(nameColumn) ?: "Track $id"
                    tracks += Track(
                        id = "mediastore:$id",
                        uri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id,
                        ).toString(),
                        title = cursor.getString(titleColumn)?.takeIf { it.isNotBlank() }
                            ?: name.substringBeforeLast('.'),
                        artist = cursor.getString(artistColumn)?.takeIf {
                            it.isNotBlank() && it != MediaStore.UNKNOWN_STRING
                        },
                        album = cursor.getString(albumColumn)?.takeIf {
                            it.isNotBlank() && it != MediaStore.UNKNOWN_STRING
                        },
                        durationMs = cursor.getLong(durationColumn),
                        mimeType = cursor.getString(mimeColumn),
                        source = TrackSource.MEDIA_STORE,
                    )
                }
            }
            tracks
        }
    }

    suspend fun listChildren(treeUri: Uri): Result<List<FolderEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("No se pudo abrir la carpeta")
            root.listFiles()
                .map { file ->
                    FolderEntry(
                        name = file.name ?: "(sin nombre)",
                        uri = file.uri.toString(),
                        isDirectory = file.isDirectory,
                        mimeType = file.type,
                        sizeBytes = file.length(),
                    )
                }
                .sortedWith(compareByDescending<FolderEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    suspend fun listDocumentChildren(documentUri: Uri): Result<List<FolderEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = DocumentFile.fromSingleUri(context, documentUri)
                    ?: error("Documento no accesible")
                dir.listFiles().map { file ->
                    FolderEntry(
                        name = file.name ?: "(sin nombre)",
                        uri = file.uri.toString(),
                        isDirectory = file.isDirectory,
                        mimeType = file.type,
                        sizeBytes = file.length(),
                    )
                }
            }
        }

    /** Builds a track from a SAF document, reading metadata when possible. */
    suspend fun trackFromDocument(uri: Uri, metadata: TrackMetadataReader): Track =
        withContext(Dispatchers.IO) {
            val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Audio"
            val details = metadata.read(uri, name)
            Track(
                id = uri.toString(),
                uri = uri.toString(),
                title = details.title ?: name.substringBeforeLast('.'),
                artist = details.artist,
                album = details.album,
                durationMs = details.durationMs,
                mimeType = context.contentResolver.getType(uri) ?: name.substringAfterLast('.', ""),
                source = TrackSource.DOCUMENT,
            )
        }

    private fun queryDisplayName(uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
}
