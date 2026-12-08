package com.fabiangs.mpvworkstation.library

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.fabiangs.mpvworkstation.model.TechInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class TrackDetails(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
)

/**
 * Reads tags, embedded artwork and container info using platform APIs
 * (MediaMetadataRetriever / MediaExtractor). No third-party parser is pulled in;
 * formats the platform cannot parse simply return nulls and the UI shows "—".
 */
class TrackMetadataReader(private val context: Context) {

    suspend fun read(uri: Uri, fallbackName: String? = null): TrackDetails =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                TrackDetails(
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.takeIf(String::isNotBlank)
                        ?: fallbackName?.substringBeforeLast('.'),
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.takeIf(String::isNotBlank),
                    album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.takeIf(String::isNotBlank),
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L,
                )
            } catch (_: Exception) {
                TrackDetails(title = fallbackName?.substringBeforeLast('.'))
            } finally {
                runCatching { retriever.release() }
            }
        }

    suspend fun artwork(uri: Uri, maxSizePx: Int = 1024): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val bytes = retriever.embeddedPicture ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxSizePx ||
                    bounds.outHeight / (sample * 2) >= maxSizePx
                ) {
                    sample *= 2
                }
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

    suspend fun techInfo(uri: Uri): TechInfo = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            val afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
                ?: return@withContext TechInfo()
            afd.use {
                extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                for (index in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(index)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (!mime.startsWith("audio/")) continue
                    return@withContext TechInfo(
                        mimeType = mime,
                        container = context.contentResolver.getType(uri),
                        bitrateBps = format.optLong(MediaFormat.KEY_BIT_RATE),
                        sampleRateHz = format.optInt(MediaFormat.KEY_SAMPLE_RATE),
                        channels = format.optInt(MediaFormat.KEY_CHANNEL_COUNT),
                        bitDepth = format.optInt("bits-per-sample"),
                    )
                }
            }
            TechInfo()
        } catch (_: Exception) {
            TechInfo(mimeType = context.contentResolver.getType(uri))
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun MediaFormat.optInt(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun MediaFormat.optLong(key: String): Long? =
        if (containsKey(key)) runCatching { getLong(key) }.getOrNull() else null
}
