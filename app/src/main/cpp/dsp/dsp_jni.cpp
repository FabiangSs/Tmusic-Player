#include <jni.h>

#include "dsp_engine.h"

#include <android/log.h>
#include <memory>

#define LOG_TAG "DspJni"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

mws::ParametricEq* toEq(jlong handle) {
    return reinterpret_cast<mws::ParametricEq*>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeCreate(JNIEnv*, jobject) {
    auto* eq = new mws::ParametricEq();
    eq->prepare(eq->sampleRate(), 2);
    return reinterpret_cast<jlong>(eq);
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    delete toEq(handle);
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativePrepare(
        JNIEnv*, jobject, jlong handle, jdouble sampleRate, jint channels) {
    auto* eq = toEq(handle);
    if (eq != nullptr) {
        eq->prepare(sampleRate, channels);
    }
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeSetBand(
        JNIEnv*, jobject, jlong handle, jint index, jint type,
        jdouble freq, jdouble gainDb, jdouble q) {
    auto* eq = toEq(handle);
    if (eq != nullptr) {
        eq->setBand(index, static_cast<mws::BandType>(type), freq, gainDb, q);
    }
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeSetBandEnabled(
        JNIEnv*, jobject, jlong handle, jint index, jboolean enabled) {
    auto* eq = toEq(handle);
    if (eq != nullptr) {
        eq->setBandEnabled(index, enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeSetPreamp(
        JNIEnv*, jobject, jlong handle, jdouble gainDb) {
    auto* eq = toEq(handle);
    if (eq != nullptr) {
        eq->setPreampDb(gainDb);
    }
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeReset(JNIEnv*, jobject, jlong handle) {
    auto* eq = toEq(handle);
    if (eq != nullptr) {
        eq->reset();
    }
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeBandCount(JNIEnv*, jobject, jlong handle) {
    auto* eq = toEq(handle);
    return eq != nullptr ? eq->bandCount() : 0;
}

JNIEXPORT jdouble JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeResponseDb(
        JNIEnv*, jobject, jlong handle, jdouble freq) {
    auto* eq = toEq(handle);
    return eq != nullptr ? eq->responseDb(freq) : 0.0;
}

JNIEXPORT jdoubleArray JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeResponseCurve(
        JNIEnv* env, jobject, jlong handle, jdoubleArray freqs) {
    auto* eq = toEq(handle);
    const jsize n = env->GetArrayLength(freqs);
    jdoubleArray out = env->NewDoubleArray(n);
    if (out == nullptr) {
        return nullptr;
    }
    jdouble* in = env->GetDoubleArrayElements(freqs, nullptr);
    jdouble* res = env->GetDoubleArrayElements(out, nullptr);
    if (in == nullptr || res == nullptr) {
        if (in != nullptr) env->ReleaseDoubleArrayElements(freqs, in, JNI_ABORT);
        if (res != nullptr) env->ReleaseDoubleArrayElements(out, res, 0);
        return out;
    }
    for (jsize i = 0; i < n; ++i) {
        res[i] = eq != nullptr ? eq->responseDb(in[i]) : 0.0;
    }
    env->ReleaseDoubleArrayElements(freqs, in, JNI_ABORT);
    env->ReleaseDoubleArrayElements(out, res, 0);
    return out;
}

/**
 * Processes an interleaved float buffer in place. Used by the DSP tab's
 * self-test and by any future audio path that hands buffers to the engine.
 */
JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeProcess(
        JNIEnv* env, jobject, jlong handle, jfloatArray buffer, jint frames, jint channels) {
    auto* eq = toEq(handle);
    if (eq == nullptr || buffer == nullptr) {
        return;
    }
    const jsize length = env->GetArrayLength(buffer);
    const jsize needed = frames * channels;
    if (needed <= 0 || needed > length) {
        LOGW("nativeProcess: bad buffer size %d (need %d)", length, needed);
        return;
    }
    jfloat* data = env->GetFloatArrayElements(buffer, nullptr);
    if (data == nullptr) {
        return;
    }
    eq->prepare(eq->sampleRate(), channels);
    eq->process(data, frames);
    env->ReleaseFloatArrayElements(buffer, data, 0);
}

JNIEXPORT jdouble JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeSampleRate(JNIEnv*, jobject, jlong handle) {
    auto* eq = toEq(handle);
    return eq != nullptr ? eq->sampleRate() : 0.0;
}

JNIEXPORT jdouble JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeBandFreq(JNIEnv*, jobject, jlong handle, jint index) {
    auto* eq = toEq(handle);
    return eq != nullptr ? eq->bandFreq(index) : 0.0;
}

JNIEXPORT jdouble JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeBandGain(JNIEnv*, jobject, jlong handle, jint index) {
    auto* eq = toEq(handle);
    return eq != nullptr ? eq->bandGain(index) : 0.0;
}

JNIEXPORT jdouble JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeBandQ(JNIEnv*, jobject, jlong handle, jint index) {
    auto* eq = toEq(handle);
    return eq != nullptr ? eq->bandQ(index) : 0.0;
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeBandType(JNIEnv*, jobject, jlong handle, jint index) {
    auto* eq = toEq(handle);
    return eq != nullptr ? static_cast<jint>(eq->bandType(index)) : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeBandEnabled(JNIEnv*, jobject, jlong handle, jint index) {
    auto* eq = toEq(handle);
    return (eq != nullptr && eq->bandEnabled(index)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_dsp_DspNative_nativeApiLevel(JNIEnv*, jobject) {
    return 1;
}

} // extern "C"
