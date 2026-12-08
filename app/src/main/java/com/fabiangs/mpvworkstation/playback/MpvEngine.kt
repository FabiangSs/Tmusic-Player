package com.fabiangs.mpvworkstation.playback

import androidx.annotation.Keep
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Thin, thread-safe wrapper around one mpv_handle.
 *
 * Ownership: [PlaybackEngine] creates exactly one instance for the process. The
 * terminal and the UI both talk to that instance through the facade, so there is
 * never a second mpv client controlling the same playback.
 */
internal class MpvEngine private constructor() {

    /** mpv event ids used by the bridge (see mpv/client.h). */
    private object Event {
        const val START_FILE = 6
        const val END_FILE = 7
        const val FILE_LOADED = 8
        const val PROPERTY_CHANGE = 22
    }

    /** mpv_end_file_reason values. */
    private object EndReason {
        const val EOF = 0
        const val STOP = 2
        const val QUIT = 3
        const val ERROR = 4
    }

    sealed interface EventOut {
        data object FileLoaded : EventOut
        data class PlaybackEnded(val reason: Int) : EventOut
        data class Log(val level: String, val text: String) : EventOut
    }

    private var handle: Long = 0L
    private val _properties = MutableStateFlow<Map<String, String>>(emptyMap())
    val properties: StateFlow<Map<String, String>> = _properties.asStateFlow()

    private val _events = MutableSharedFlow<EventOut>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<EventOut> = _events.asSharedFlow()

    val isRunning: Boolean get() = handle != 0L

    fun initialize(): Result<Unit> = runCatching {
        check(MpvNative.available) { MpvNative.loadError ?: "libmpv not bundled in this APK" }
        if (handle != 0L) return@runCatching

        val created = MpvNative.create(this)
        check(created != 0L) { "mpv_create() returned NULL" }
        handle = created

        // Audio-only configuration: no video output, no window, no config files.
        OPTIONS.forEach { (name, value) ->
            MpvNative.setOptionString(handle, name, value).checkMpv("set option $name")
        }
        MpvNative.initialize(handle).checkMpv("mpv_initialize")

        OBSERVED_PROPERTIES.forEach { name ->
            // Individual failures are non-fatal: some properties do not exist
            // until a file is loaded.
            runCatching { MpvNative.observeProperty(handle, name).checkMpv("observe $name") }
        }
        Unit
    }

    // ---------------------------------------------------------------- commands

    fun command(vararg args: String) {
        commandString(args.joinToString(" ") { quote(it) })
    }

    /** Raw mpv command string, e.g. `loadfile "a.flac" replace`. */
    fun commandString(raw: String) {
        ensureHandle().let { MpvNative.commandString(it, raw).checkMpv("command: $raw") }
    }

    fun loadFile(uri: String, mode: String = "replace") {
        command("loadfile", uri, mode)
    }

    fun setPause(paused: Boolean) = setProperty("pause", if (paused) "yes" else "no")

    fun togglePause() = setPause(!isPaused)

    val isPaused: Boolean get() = properties.value["pause"] == "yes"

    fun stop() = command("stop")

    fun seekTo(seconds: Double) = command("seek", seconds.coerceAtLeast(0.0).toString(), "absolute+exact")

    fun seekBy(deltaSeconds: Double) = command("seek", deltaSeconds.toString(), "relative")

    fun setVolume(volume: Int) = setProperty("volume", volume.coerceIn(0, 130).toString())

    fun setAudioFilters(spec: String) = setProperty("af", spec)

    fun setSpeed(speed: Double) = setProperty("speed", speed.coerceIn(0.25, 4.0).toString())

    // -------------------------------------------------------------- properties

    fun setProperty(name: String, value: String) {
        ensureHandle().let { MpvNative.setPropertyString(it, name, value).checkMpv("set $name=$value") }
    }

    fun getProperty(name: String): String? =
        handle.takeIf { it != 0L }?.let { MpvNative.getPropertyString(it, name) }

    fun propertySnapshot(): Map<String, String> = _properties.value

    fun apiVersion(): Long = if (handle != 0L) MpvNative.clientApiVersion() else 0L

    fun close() {
        val current = handle
        handle = 0L
        if (current != 0L) {
            runCatching { MpvNative.destroy(current) }
        }
    }

    private fun ensureHandle(): Long {
        val current = handle
        check(current != 0L) { "mpv engine is not initialised" }
        return current
    }

    private fun quote(value: String): String =
        if (value.isEmpty() || value.any { it.isWhitespace() || it == '"' }) {
            "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        } else {
            value
        }

    // ------------------------------------------------- native -> Kotlin events
    // Called from the libmpv event thread. Only thread-safe structures are
    // touched here: StateFlow/MutableSharedFlow and no UI work.

    @Keep
    @Suppress("unused")
    fun onMpvEvent(type: Int, name: String?, data: String?) {
        when (type) {
            Event.PROPERTY_CHANGE -> {
                if (name != null) {
                    _properties.update { current -> current + (name to (data ?: "")) }
                }
            }

            Event.FILE_LOADED -> {
                _properties.update { it + ("eof-reached" to "no") }
                _events.tryEmit(EventOut.FileLoaded)
            }

            Event.START_FILE -> _events.tryEmit(EventOut.FileLoaded)

            Event.END_FILE -> {
                val reason = data?.toIntOrNull() ?: -1
                _properties.update { it + ("pause" to "yes") + ("eof-reached" to "yes") }
                if (reason == EndReason.EOF || reason == EndReason.STOP ||
                    reason == EndReason.QUIT || reason == EndReason.ERROR
                ) {
                    _events.tryEmit(EventOut.PlaybackEnded(reason))
                }
            }
        }
    }

    @Keep
    @Suppress("unused")
    fun onMpvLog(level: String, text: String) {
        _events.tryEmit(EventOut.Log(level, text))
    }

    companion object {
        fun open(): Result<MpvEngine> = runCatching {
            MpvEngine().also { it.initialize().getOrThrow() }
        }

        /** Options applied before mpv_initialize(). Audio-only, no config files. */
        private val OPTIONS = linkedMapOf(
            "vo" to "null",
            "vid" to "no",
            "audio-display" to "no",
            "ao" to "audiotrack",
            "idle" to "yes",
            "keep-open" to "no",
            "gapless-audio" to "yes",
            "audio-client-name" to "MPV Audio Workstation",
            "config" to "no",
            "terminal" to "no",
            "input-default-bindings" to "no",
            "input-vo-keyboard" to "no",
            "osc" to "no",
            "load-scripts" to "no",
            "volume-max" to "130",
        )

        private val OBSERVED_PROPERTIES = listOf(
            "pause",
            "volume",
            "time-pos",
            "duration",
            "media-title",
            "path",
            "filename",
            "eof-reached",
            "idle-active",
            "audio-codec-name",
            "audio-params/format",
            "audio-params/samplerate",
            "audio-params/channel-count",
            "audio-out-params/samplerate",
            "audio-out-params/channel-count",
            "audio-out-params/hr-channels",
            "metadata/by-key/Title",
            "metadata/by-key/Artist",
            "metadata/by-key/Album",
            "af",
        )
    }
}
