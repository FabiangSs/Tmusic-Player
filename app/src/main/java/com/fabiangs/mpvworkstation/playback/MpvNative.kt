package com.fabiangs.mpvworkstation.playback

import android.util.Log

/**
 * Raw JNI surface of libmpv. One instance of [MpvEngine] owns one handle; the
 * whole app shares it.
 *
 * The library is only present when the GitHub Actions native job ran (see
 * docs/NATIVE.md). [available] is false otherwise and the UI reports the engine
 * as unavailable instead of pretending to play.
 */
internal object MpvNative {

    private const val TAG = "MpvNative"

    val available: Boolean by lazy {
        runCatching {
            System.loadLibrary("mpv_jni")
            true
        }.getOrElse { error ->
            loadError = error.message ?: error::class.java.simpleName
            Log.w(TAG, "libmpv JNI not available in this build: ${error.message}")
            false
        }
    }

    /** Failure detail when [available] is false. */
    var loadError: String? = null
        private set

    external fun create(observer: Any): Long

    external fun initialize(handle: Long): Int

    external fun destroy(handle: Long)

    external fun commandString(handle: Long, command: String): Int

    external fun setOptionString(handle: Long, name: String, value: String): Int

    external fun setPropertyString(handle: Long, name: String, value: String): Int

    external fun getPropertyString(handle: Long, name: String): String?

    external fun observeProperty(handle: Long, name: String): Int

    external fun errorString(code: Int): String

    external fun clientApiVersion(): Long
}

/** Result of a native call that returns an mpv error code. */
class MpvException(val code: Int, message: String) : RuntimeException(message)

internal fun Int.checkMpv(what: String) {
    if (this < 0) {
        val text = runCatching { MpvNative.errorString(this) }.getOrDefault("error $this")
        throw MpvException(this, "$what: $text ($this)")
    }
}
