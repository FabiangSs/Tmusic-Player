package com.fabiangs.mpvworkstation.dsp

import android.util.Log

/**
 * JNI surface of the native DSP engine (libdspengine.so). The library is pure
 * C++ with no player dependency, so it is built even without libmpv.
 */
internal object DspNative {

    private const val TAG = "DspNative"

    @Volatile
    var loadError: String? = null
        private set

    val available: Boolean by lazy {
        runCatching {
            System.loadLibrary("dspengine")
            true
        }.getOrElse { error ->
            loadError = error.message
            Log.w(TAG, "dsp engine not available: ${error.message}")
            false
        }
    }

    external fun nativeCreate(): Long

    external fun nativeDestroy(handle: Long)

    external fun nativePrepare(handle: Long, sampleRate: Double, channels: Int)

    external fun nativeSetBand(handle: Long, index: Int, type: Int, freq: Double, gainDb: Double, q: Double)

    external fun nativeSetBandEnabled(handle: Long, index: Int, enabled: Boolean)

    external fun nativeSetPreamp(handle: Long, gainDb: Double)

    external fun nativeReset(handle: Long)

    external fun nativeBandCount(handle: Long): Int

    external fun nativeBandFreq(handle: Long, index: Int): Double

    external fun nativeBandGain(handle: Long, index: Int): Double

    external fun nativeBandQ(handle: Long, index: Int): Double

    external fun nativeBandType(handle: Long, index: Int): Int

    external fun nativeBandEnabled(handle: Long, index: Int): Boolean

    external fun nativeSampleRate(handle: Long): Double

    external fun nativeResponseDb(handle: Long, freq: Double): Double

    external fun nativeResponseCurve(handle: Long, freqs: DoubleArray): DoubleArray

    external fun nativeProcess(handle: Long, buffer: FloatArray, frames: Int, channels: Int)

    external fun nativeApiLevel(): Int
}
