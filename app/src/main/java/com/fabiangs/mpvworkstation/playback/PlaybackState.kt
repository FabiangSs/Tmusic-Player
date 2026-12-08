package com.fabiangs.mpvworkstation.playback

import com.fabiangs.mpvworkstation.model.Track

enum class EngineStatus {
    IDLE,
    INITIALIZING,
    READY,
    UNAVAILABLE,
    FAILED,
}

/**
 * Immutable snapshot of the player. Produced only from real libmpv properties;
 * unknown values stay null.
 */
data class PlaybackState(
    val engineStatus: EngineStatus = EngineStatus.IDLE,
    val statusMessage: String? = null,
    val current: Track? = null,
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = -1,
    val paused: Boolean = true,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val volume: Int = 100,
    val codec: String? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val audioOutRateHz: Int? = null,
    val audioFilters: String? = null,
) {
    val hasEngine: Boolean
        get() = engineStatus == EngineStatus.READY
}
