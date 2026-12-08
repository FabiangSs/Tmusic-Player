package com.fabiangs.mpvworkstation.dsp

import kotlin.math.PI
import kotlin.math.sin

/**
 * Facade over the native parametric EQ.
 *
 * Status (see docs/DSP.md): the engine is real and processes float buffers, and
 * its magnitude response is computed from the actual biquad coefficients. It is
 * not yet inserted into libmpv's audio path; that is the next phase and is
 * reported as such in the UI and the terminal.
 */
object DspEngine {

    enum class Shape(val nativeValue: Int, val label: String) {
        PEAKING(0, "peak"),
        LOW_SHELF(1, "lowshelf"),
        HIGH_SHELF(2, "highshelf"),
        LOW_PASS(3, "lowpass"),
        HIGH_PASS(4, "highpass");

        companion object {
            fun fromNative(value: Int): Shape = entries.firstOrNull { it.nativeValue == value } ?: PEAKING
        }
    }

    data class Band(
        val index: Int,
        val freqHz: Double,
        val gainDb: Float,
        val q: Float,
        val shape: Shape,
        val enabled: Boolean,
    )

    private var handle: Long = 0L

    val available: Boolean
        get() = handle != 0L

    val statusMessage: String
        get() = when {
            handle != 0L -> "motor nativo activo"
            !DspNative.available -> "no disponible: ${DspNative.loadError ?: "sin libdspengine.so"}"
            else -> "no inicializado"
        }

    @Synchronized
    fun initialize(): Boolean {
        if (handle != 0L) return true
        if (!DspNative.available) return false
        handle = runCatching { DspNative.nativeCreate() }.getOrDefault(0L)
        if (handle != 0L) {
            runCatching { DspNative.nativePrepare(handle, 48000.0, 2) }
        }
        return handle != 0L
    }

    @Synchronized
    fun bands(): List<Band> {
        if (!ensure()) return emptyList()
        val count = DspNative.nativeBandCount(handle)
        return (0 until count).map { index ->
            Band(
                index = index,
                freqHz = DspNative.nativeBandFreq(handle, index),
                gainDb = DspNative.nativeBandGain(handle, index).toFloat(),
                q = DspNative.nativeBandQ(handle, index).toFloat(),
                shape = Shape.fromNative(DspNative.nativeBandType(handle, index)),
                enabled = DspNative.nativeBandEnabled(handle, index),
            )
        }
    }

    @Synchronized
    fun setBand(index: Int, freqHz: Double, gainDb: Float, q: Float, shape: Shape) {
        if (!ensure()) return
        DspNative.nativeSetBand(handle, index, shape.nativeValue, freqHz, gainDb.toDouble(), q.toDouble())
    }

    @Synchronized
    fun setGain(index: Int, gainDb: Float) {
        if (!ensure()) return
        val band = bands().getOrNull(index) ?: return
        DspNative.nativeSetBand(
            handle,
            index,
            band.shape.nativeValue,
            band.freqHz,
            gainDb.toDouble().coerceIn(-24.0, 24.0),
            band.q.toDouble(),
        )
    }

    @Synchronized
    fun setEnabled(index: Int, enabled: Boolean) {
        if (!ensure()) return
        DspNative.nativeSetBandEnabled(handle, index, enabled)
    }

    @Synchronized
    fun setPreamp(gainDb: Float) {
        if (!ensure()) return
        DspNative.nativeSetPreamp(handle, gainDb.toDouble())
    }

    @Synchronized
    fun reset() {
        if (!ensure()) return
        DspNative.nativeReset(handle)
    }

    /** Magnitude response in dB for each frequency in [freqs]. */
    @Synchronized
    fun responseCurve(freqs: DoubleArray): DoubleArray {
        if (!ensure()) return DoubleArray(freqs.size)
        return DspNative.nativeResponseCurve(handle, freqs)
    }

    @Synchronized
    fun responseAt(freqHz: Double): Double {
        if (!ensure()) return 0.0
        return DspNative.nativeResponseDb(handle, freqHz)
    }

    /** Log-spaced analysis points from 20 Hz to 20 kHz (for plotting). */
    fun analysisFrequencies(points: Int = 96): DoubleArray {
        val min = 20.0
        val max = 20000.0
        return DoubleArray(points) { i ->
            val t = i.toDouble() / (points - 1).toDouble()
            min * Math.pow(max / min, t)
        }
    }

    /**
     * Offline self-test: pushes a 1 kHz sine through the real C++ chain and
     * reports measured peak values, so the terminal can prove the engine works.
     */
    @Synchronized
    fun selfTest(): String {
        if (!ensure()) return "motor DSP no disponible"
        val sampleRate = 48000.0
        val frames = (sampleRate * 0.25).toInt()
        val channels = 1
        val buffer = FloatArray(frames) { i ->
            (0.5 * sin(2.0 * PI * 1000.0 * i / sampleRate)).toFloat()
        }
        val inputPeak = buffer.maxOf { kotlin.math.abs(it) }
        DspNative.nativePrepare(handle, sampleRate, channels)
        DspNative.nativeProcess(handle, buffer, frames, channels)
        val outputPeak = buffer.maxOf { kotlin.math.abs(it) }
        val rms = kotlin.math.sqrt(buffer.sumOf { it.toDouble() * it } / frames)
        return buildString {
            append("entrada 1 kHz: pico %.3f | salida: pico %.3f | rms %.3f".format(inputPeak, outputPeak, rms))
            append(" | banda 1 @ ")
            append("%.1f Hz".format(bands().firstOrNull()?.freqHz ?: 0.0))
        }
    }

    private fun ensure(): Boolean = handle != 0L || initialize()
}
