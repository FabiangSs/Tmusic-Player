package com.fabiangs.mpvworkstation.playback

import android.content.Context
import android.util.Log
import com.fabiangs.mpvworkstation.library.MediaStaging
import com.fabiangs.mpvworkstation.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Process-wide playback facade.
 *
 * Exactly one [MpvEngine] exists for the whole app; the player UI, the
 * foreground service and the terminal all go through this object, so the
 * terminal controls the very same playback the player shows.
 */
object PlaybackEngine {

    private const val TAG = "PlaybackEngine"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null

    @Volatile
    private var engine: MpvEngine? = null

    @Volatile
    private var started = false

    private val queue = mutableListOf<Track>()
    private var currentIndex = -1

    @Volatile
    private var handlingEnd = false

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _diagnostics = MutableSharedFlow<String>(
        extraBufferCapacity = 512,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val diagnostics: SharedFlow<String> = _diagnostics.asSharedFlow()

    // ------------------------------------------------------------------- setup

    fun initialize(context: Context) {
        synchronized(this) {
            if (started) return
            started = true
            appContext = context.applicationContext
        }
        _state.update { it.copy(engineStatus = EngineStatus.INITIALIZING) }
        scope.launch {
            MpvEngine.open()
                .onSuccess { opened ->
                    engine = opened
                    listenProperties(opened)
                    listenEvents(opened)
                    val api = opened.apiVersion()
                    _state.update {
                        it.copy(
                            engineStatus = EngineStatus.READY,
                            statusMessage = "libmpv client API ${api shr 16}.${api and 0xFFFF}",
                        )
                    }
                }
                .onFailure { error ->
                    Log.w(TAG, "engine init failed", error)
                    engine = null
                    _state.update {
                        it.copy(
                            engineStatus = if (MpvNative.available) {
                                EngineStatus.FAILED
                            } else {
                                EngineStatus.UNAVAILABLE
                            },
                            statusMessage = error.message ?: "Error desconocido",
                        )
                    }
                }
        }
    }

    private fun listenProperties(engine: MpvEngine) {
        scope.launch {
            engine.properties.collect { props ->
                _state.update { current ->
                    current.copy(
                        paused = props["pause"] != "no",
                        positionSec = props["time-pos"]?.toDoubleOrNull() ?: current.positionSec,
                        durationSec = props["duration"]?.toDoubleOrNull()
                            ?.takeIf { it > 0.0 } ?: current.durationSec,
                        volume = props["volume"]?.toIntOrNull() ?: current.volume,
                        codec = props["audio-codec-name"]?.takeIf(String::isNotBlank),
                        sampleRateHz = props["audio-params/samplerate"]?.toIntOrNull(),
                        channels = props["audio-params/channel-count"]?.toIntOrNull(),
                        audioOutRateHz = props["audio-out-params/samplerate"]?.toIntOrNull(),
                        audioFilters = props["af"]?.takeIf(String::isNotBlank),
                    )
                }
            }
        }
    }

    private fun listenEvents(engine: MpvEngine) {
        scope.launch {
            engine.events.collect { event ->
                when (event) {
                    is MpvEngine.EventOut.Log -> _diagnostics.tryEmit("[${event.level}] ${event.text}")
                    is MpvEngine.EventOut.FileLoaded -> {
                        handlingEnd = false
                        val props = engine.propertySnapshot()
                        val title = props["metadata/by-key/Title"]?.takeIf(String::isNotBlank)
                        val artist = props["metadata/by-key/Artist"]?.takeIf(String::isNotBlank)
                        val album = props["metadata/by-key/Album"]?.takeIf(String::isNotBlank)
                        _state.update { current ->
                            val base = current.current
                            current.copy(
                                current = base?.copy(
                                    title = base.title.ifBlank { title ?: props["filename"] ?: "—" },
                                    artist = base.artist ?: artist,
                                    album = base.album ?: album,
                                ),
                                paused = props["pause"] == "yes" || props["pause"] == null,
                            )
                        }
                    }

                    is MpvEngine.EventOut.PlaybackEnded -> {
                        // reason 0 == EOF
                        if (event.reason == 0 && !handlingEnd) {
                            handlingEnd = true
                            if (currentIndex + 1 < queue.size) {
                                playIndex(currentIndex + 1)
                            } else {
                                _state.update { it.copy(paused = true, positionSec = it.durationSec) }
                            }
                        } else {
                            _state.update { it.copy(paused = true) }
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ queue

    fun setQueue(tracks: List<Track>) {
        queue.clear()
        queue.addAll(tracks)
        _state.update { it.copy(queue = queue.toList()) }
    }

    fun enqueue(tracks: List<Track>) {
        queue.addAll(tracks)
        _state.update { it.copy(queue = queue.toList()) }
    }

    fun clearQueue() {
        stop()
        queue.clear()
        currentIndex = -1
        _state.update { it.copy(queue = emptyList(), queueIndex = -1, current = null) }
    }

    fun playIndex(index: Int) {
        val engine = engine
        val context = appContext
        if (engine == null || context == null) {
            _state.update { it.copy(statusMessage = "Motor no disponible") }
            return
        }
        val track = synchronized(queue) { queue.getOrNull(index) } ?: return
        currentIndex = index
        handlingEnd = false
        _state.update {
            it.copy(
                current = track,
                queueIndex = index,
                paused = false,
                positionSec = 0.0,
                durationSec = track.durationMs / 1000.0,
            )
        }
        scope.launch {
            runCatching {
                val target = MediaStaging.resolve(context, track)
                engine.loadFile(target)
            }.onFailure { error ->
                Log.w(TAG, "cannot play ${track.uri}", error)
                _state.update {
                    it.copy(paused = true, statusMessage = "No se pudo reproducir: ${error.message}")
                }
                _diagnostics.tryEmit("error: ${error.message}")
            }
        }
    }

    fun play(track: Track, context: Context? = null) {
        context?.let { initialize(it) }
        val existing = queue.indexOfFirst { it.uri == track.uri }
        if (existing >= 0) {
            playIndex(existing)
        } else {
            queue.add(track)
            _state.update { it.copy(queue = queue.toList()) }
            playIndex(queue.lastIndex)
        }
    }

    fun playAll(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        setQueue(tracks)
        playIndex(startIndex.coerceIn(0, tracks.lastIndex))
    }

    // --------------------------------------------------------------- transport

    fun pause() = withEngine { it.setPause(true) }

    fun resume() = withEngine {
        if (it.getProperty("path").isNullOrBlank() && queue.isNotEmpty()) {
            playIndex(if (currentIndex >= 0) currentIndex else 0)
        } else {
            it.setPause(false)
        }
    }

    fun togglePlayPause() {
        val engine = engine ?: return
        if (engine.getProperty("path").isNullOrBlank() && queue.isNotEmpty()) {
            playIndex(if (currentIndex >= 0) currentIndex else 0)
        } else {
            runCatching { engine.togglePause() }
        }
    }

    fun stop() = withEngine { it.stop() }

    fun next() {
        if (currentIndex + 1 < queue.size) {
            playIndex(currentIndex + 1)
        } else {
            stop()
        }
    }

    fun previous() {
        val position = _state.value.positionSec
        if (position > 3.0) {
            seekTo(0.0)
        } else if (currentIndex > 0) {
            playIndex(currentIndex - 1)
        } else {
            seekTo(0.0)
        }
    }

    fun seekTo(seconds: Double) = withEngine { it.seekTo(seconds) }

    fun seekBy(deltaSeconds: Double) = withEngine { it.seekBy(deltaSeconds) }

    fun setVolume(volume: Int) {
        _state.update { it.copy(volume = volume.coerceIn(0, 130)) }
        withEngine { it.setVolume(volume) }
    }

    fun setAudioFilters(spec: String): Result<Unit> = runCatching {
        val engine = engine ?: error("Motor no inicializado")
        engine.setAudioFilters(spec)
    }

    // ------------------------------------------------- terminal-facing controls
    // Called from the terminal backend on an IO thread; libmpv is thread-safe.

    fun runMpvCommand(raw: String): Result<Unit> = runCatching {
        val engine = engine ?: error(MpvNative.loadError ?: "Motor no inicializado")
        engine.commandString(raw)
    }

    fun getProperty(name: String): String? =
        runCatching { engine?.getProperty(name) }.getOrNull()

    fun setProperty(name: String, value: String): Result<Unit> = runCatching {
        val engine = engine ?: error("Motor no inicializado")
        engine.setProperty(name, value)
    }

    fun propertySnapshot(): Map<String, String> = engine?.propertySnapshot().orEmpty()

    fun engineDescription(): String {
        val engine = engine ?: return when (_state.value.engineStatus) {
            EngineStatus.UNAVAILABLE -> "libmpv no incluido (${MpvNative.loadError ?: "sin detalle"})"
            EngineStatus.FAILED -> "fallo al inicializar: ${_state.value.statusMessage}"
            EngineStatus.INITIALIZING -> "inicializando…"
            else -> "sin motor"
        }
        val api = engine.apiVersion()
        val version = engine.getProperty("mpv-version") ?: "desconocida"
        val ffmpeg = engine.getProperty("ffmpeg-version") ?: "desconocida"
        return "$version (client API ${api shr 16}.${api and 0xFFFF}), FFmpeg $ffmpeg"
    }

    fun emitDiagnostic(line: String) {
        _diagnostics.tryEmit(line)
    }

    private inline fun withEngine(block: (MpvEngine) -> Unit) {
        val engine = engine ?: return
        runCatching { block(engine) }.onFailure { error ->
            Log.w(TAG, "engine call failed", error)
            _state.update { it.copy(statusMessage = error.message) }
        }
    }
}
