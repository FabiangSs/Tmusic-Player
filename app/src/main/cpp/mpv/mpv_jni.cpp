/**
 * Minimal, audio-focused libmpv JNI bridge.
 *
 * Design notes:
 *  - Exactly one mpv_handle is created by Kotlin (PlaybackEngine) and shared by
 *    the UI, the foreground service and the terminal. The terminal never opens
 *    a second client: it issues commands through this same handle.
 *  - No video output is configured (vo=null, vid=no), so no render thread or
 *    OpenGL context is needed. libmpv drives an AudioTrack output internally.
 *  - Property observation is done in string format (MPV_FORMAT_STRING), which
 *    is safe to read from the event thread without extra locking.
 *  - Every JNI entry point is cheap; blocking work stays inside libmpv.
 *
 * The client API version used here is whatever the bundled mpv provides
 * (mpv_client_api_version() is exposed to Kotlin for diagnostics).
 */
#include <jni.h>
#include <mpv/client.h>
#include <android/log.h>

#include <atomic>
#include <cstring>
#include <string>
#include <thread>

#define LOG_TAG "MpvJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

JavaVM* g_vm = nullptr;

struct MpvHandle {
    mpv_handle* mpv = nullptr;
    jobject observer = nullptr; // global reference
    std::thread eventThread;
    std::atomic<bool> shuttingDown{false};
};

MpvHandle* toHandle(jlong handle) {
    return reinterpret_cast<MpvHandle*>(handle);
}

void dispatchEvent(JNIEnv* env, jobject observer, jmethodID mid,
                   jint type, const char* name, const char* data) {
    jstring jName = name != nullptr ? env->NewStringUTF(name) : nullptr;
    jstring jData = data != nullptr ? env->NewStringUTF(data) : nullptr;
    env->CallVoidMethod(observer, mid, type, jName, jData);
    if (jName != nullptr) env->DeleteLocalRef(jName);
    if (jData != nullptr) env->DeleteLocalRef(jData);
}

void eventLoop(MpvHandle* h) {
    JNIEnv* env = nullptr;
    // JNI's cross-platform signature uses void** for the out-parameter.
    if (g_vm == nullptr ||
        g_vm->AttachCurrentThread(reinterpret_cast<void**>(&env), nullptr) != JNI_OK ||
        env == nullptr) {
        return;
    }

    jclass cls = env->GetObjectClass(h->observer);
    jmethodID onEvent = env->GetMethodID(cls, "onMpvEvent",
                                         "(ILjava/lang/String;Ljava/lang/String;)V");
    jmethodID onLog = env->GetMethodID(cls, "onMpvLog",
                                       "(Ljava/lang/String;Ljava/lang/String;)V");
    if (onEvent == nullptr || onLog == nullptr) {
        LOGW("observer is missing onMpvEvent/onMpvLog");
    }

    while (!h->shuttingDown.load(std::memory_order_relaxed)) {
        mpv_event* event = mpv_wait_event(h->mpv, 0.2);
        if (event == nullptr || event->event_id == MPV_EVENT_NONE) {
            continue;
        }
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        env->PushLocalFrame(8);
        switch (event->event_id) {
            case MPV_EVENT_PROPERTY_CHANGE: {
                auto* prop = static_cast<mpv_event_property*>(event->data);
                if (prop != nullptr && prop->format == MPV_FORMAT_STRING && prop->data != nullptr) {
                    const char* value = *static_cast<char**>(prop->data);
                    if (onEvent != nullptr) {
                        dispatchEvent(env, h->observer, onEvent,
                                      static_cast<jint>(event->event_id),
                                      prop->name, value != nullptr ? value : "");
                    }
                }
                break;
            }
            case MPV_EVENT_LOG_MESSAGE: {
                auto* msg = static_cast<mpv_event_log_message*>(event->data);
                if (msg != nullptr && onLog != nullptr) {
                    std::string text(msg->text != nullptr ? msg->text : "");
                    while (!text.empty() && (text.back() == '\n' || text.back() == '\r')) {
                        text.pop_back();
                    }
                    jstring jLevel = env->NewStringUTF(msg->level != nullptr ? msg->level : "info");
                    jstring jText = env->NewStringUTF(text.c_str());
                    env->CallVoidMethod(h->observer, onLog, jLevel, jText);
                    if (jLevel != nullptr) env->DeleteLocalRef(jLevel);
                    if (jText != nullptr) env->DeleteLocalRef(jText);
                }
                break;
            }
            case MPV_EVENT_END_FILE: {
                auto* end = static_cast<mpv_event_end_file*>(event->data);
                const std::string reason = end != nullptr
                                           ? std::to_string(static_cast<int>(end->reason))
                                           : std::string();
                if (onEvent != nullptr) {
                    dispatchEvent(env, h->observer, onEvent,
                                  static_cast<jint>(event->event_id), nullptr, reason.c_str());
                }
                break;
            }
            default:
                if (onEvent != nullptr) {
                    dispatchEvent(env, h->observer, onEvent,
                                  static_cast<jint>(event->event_id), nullptr, nullptr);
                }
                break;
        }
        env->PopLocalFrame(nullptr);
    }

    if (cls != nullptr) env->DeleteLocalRef(cls);
    g_vm->DetachCurrentThread();
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeCreate(JNIEnv* env, jobject, jobject observer) {
    if (g_vm == nullptr) {
        env->GetJavaVM(&g_vm);
    }
    auto* handle = new MpvHandle();
    handle->mpv = mpv_create();
    if (handle->mpv == nullptr) {
        delete handle;
        LOGW("mpv_create() failed");
        return 0;
    }
    handle->observer = env->NewGlobalRef(observer);
    handle->eventThread = std::thread(eventLoop, handle);
    LOGI("mpv handle created");
    return reinterpret_cast<jlong>(handle);
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeInitialize(JNIEnv*, jobject, jlong handleRaw) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr || h->mpv == nullptr) {
        return MPV_ERROR_INVALID_PARAMETER;
    }
    mpv_request_log_messages(h->mpv, "info");
    return mpv_initialize(h->mpv);
}

JNIEXPORT void JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeDestroy(JNIEnv* env, jobject, jlong handleRaw) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr) {
        return;
    }
    h->shuttingDown.store(true);
    if (h->mpv != nullptr) {
        mpv_wakeup(h->mpv);
    }
    if (h->eventThread.joinable()) {
        h->eventThread.join();
    }
    if (h->mpv != nullptr) {
        mpv_terminate_destroy(h->mpv);
    }
    if (h->observer != nullptr) {
        env->DeleteGlobalRef(h->observer);
    }
    delete h;
    LOGI("mpv handle destroyed");
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeCommandString(
        JNIEnv* env, jobject, jlong handleRaw, jstring command) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr || h->mpv == nullptr || command == nullptr) {
        return MPV_ERROR_INVALID_PARAMETER;
    }
    const char* cmd = env->GetStringUTFChars(command, nullptr);
    if (cmd == nullptr) {
        return MPV_ERROR_INVALID_PARAMETER;
    }
    int rc = mpv_command_string(h->mpv, cmd);
    env->ReleaseStringUTFChars(command, cmd);
    return rc;
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeSetOptionString(
        JNIEnv* env, jobject, jlong handleRaw, jstring name, jstring value) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr || h->mpv == nullptr || name == nullptr) {
        return MPV_ERROR_INVALID_PARAMETER;
    }
    const char* n = env->GetStringUTFChars(name, nullptr);
    const char* v = value != nullptr ? env->GetStringUTFChars(value, nullptr) : nullptr;
    int rc = mpv_set_option_string(h->mpv, n, v);
    if (n != nullptr) env->ReleaseStringUTFChars(name, n);
    if (v != nullptr) env->ReleaseStringUTFChars(value, v);
    return rc;
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeSetPropertyString(
        JNIEnv* env, jobject, jlong handleRaw, jstring name, jstring value) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr || h->mpv == nullptr || name == nullptr || value == nullptr) {
        return MPV_ERROR_INVALID_PARAMETER;
    }
    const char* n = env->GetStringUTFChars(name, nullptr);
    const char* v = env->GetStringUTFChars(value, nullptr);
    int rc = mpv_set_property_string(h->mpv, n, v);
    if (n != nullptr) env->ReleaseStringUTFChars(name, n);
    if (v != nullptr) env->ReleaseStringUTFChars(value, v);
    return rc;
}

JNIEXPORT jstring JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeGetPropertyString(
        JNIEnv* env, jobject, jlong handleRaw, jstring name) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr || h->mpv == nullptr || name == nullptr) {
        return nullptr;
    }
    const char* n = env->GetStringUTFChars(name, nullptr);
    char* value = mpv_get_property_string(h->mpv, n);
    if (n != nullptr) env->ReleaseStringUTFChars(name, n);
    if (value == nullptr) {
        return nullptr;
    }
    jstring result = env->NewStringUTF(value);
    mpv_free(value);
    return result;
}

JNIEXPORT jint JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeObserveProperty(
        JNIEnv* env, jobject, jlong handleRaw, jstring name) {
    MpvHandle* h = toHandle(handleRaw);
    if (h == nullptr || h->mpv == nullptr || name == nullptr) {
        return MPV_ERROR_INVALID_PARAMETER;
    }
    const char* n = env->GetStringUTFChars(name, nullptr);
    int rc = mpv_observe_property(h->mpv, 0, n, MPV_FORMAT_STRING);
    if (n != nullptr) env->ReleaseStringUTFChars(name, n);
    return rc;
}

JNIEXPORT jstring JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeErrorString(JNIEnv* env, jobject, jint code) {
    return env->NewStringUTF(mpv_error_string(code));
}

JNIEXPORT jlong JNICALL
Java_com_fabiangs_mpvworkstation_playback_MpvNative_nativeClientApiVersion(JNIEnv*, jobject) {
    return static_cast<jlong>(mpv_client_api_version());
}

} // extern "C"
