package com.fabiangs.mpvworkstation.library

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.fabiangs.mpvworkstation.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * libmpv needs a filesystem path or a URL. Android hands us `content://` URIs
 * for SAF and MediaStore entries, so those are staged into the app cache before
 * playback. Network URLs are passed through untouched.
 *
 * A native content:// stream callback would avoid the copy; it is listed as a
 * follow-up in docs/NATIVE.md and is deliberately not faked here.
 */
object MediaStaging {

    private const val CACHE_ENTRIES = 12

    suspend fun resolve(context: Context, track: Track): String = withContext(Dispatchers.IO) {
        val uri = track.uri
        when {
            uri.startsWith("http://") || uri.startsWith("https://") ||
                uri.startsWith("rtsp://") || uri.startsWith("icy://") -> uri

            uri.startsWith("file://") -> Uri.parse(uri).path ?: uri

            !uri.startsWith("content://") -> uri

            else -> stageContentUri(context, track)
        }
    }

    private fun stageContentUri(context: Context, track: Track): String {
        val dir = File(context.cacheDir, "playback").apply { mkdirs() }
        val extension = track.mimeType
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?: Uri.parse(track.uri).lastPathSegment?.substringAfterLast('.', "")?.take(5)
                ?.takeIf { it.isNotBlank() }
            ?: "audio"

        val baseName = track.title
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
            .take(48)
            .ifBlank { "track" }
        val key = Integer.toHexString(track.uri.hashCode())
        val target = File(dir, "$key-$baseName.$extension")

        if (target.exists() && target.length() > 0L) {
            target.setLastModified(System.currentTimeMillis())
            return target.absolutePath
        }

        context.contentResolver.openInputStream(Uri.parse(track.uri))?.use { input ->
            target.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
        } ?: error("No se pudo abrir el documento: ${track.uri}")

        prune(dir)
        return target.absolutePath
    }

    private fun prune(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(CACHE_ENTRIES).forEach { stale -> stale.delete() }
    }
}
