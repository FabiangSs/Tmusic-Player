package com.fabiangs.mpvworkstation.model

/** Where a track came from; affects how it is resolved before playback. */
enum class TrackSource {
    /** Indexed by the system MediaStore. */
    MEDIA_STORE,

    /** Picked through the Storage Access Framework (tree or single document). */
    DOCUMENT,

    /** Plain filesystem path (already readable by the app). */
    FILE,

    /** http/https/icy stream passed straight to libmpv. */
    NETWORK,
}

data class Track(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
    val mimeType: String? = null,
    val source: TrackSource = TrackSource.MEDIA_STORE,
) {
    val displaySubtitle: String
        get() = listOfNotNull(artist?.takeIf { it.isNotBlank() }, album?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
}

/**
 * Technical description of a track. Values are only populated when the platform
 * decoder reports them; `null` means "not reported", never a guessed value.
 */
data class TechInfo(
    val mimeType: String? = null,
    val container: String? = null,
    val bitrateBps: Long? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val bitDepth: Int? = null,
) {
    fun rows(): List<Pair<String, String>> = buildList {
        add("Contenedor" to (container ?: mimeType ?: "—"))
        add("Códec" to (mimeType ?: "—"))
        add("Frecuencia" to (sampleRateHz?.let { "$it Hz" } ?: "—"))
        add("Canales" to (channels?.toString() ?: "—"))
        add("Profundidad" to (bitDepth?.let { "$it bit" } ?: "no reportada"))
        add("Bitrate" to (bitrateBps?.let { "${it / 1000} kbps" } ?: "—"))
    }
}
