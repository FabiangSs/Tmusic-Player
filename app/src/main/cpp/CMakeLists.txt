cmake_minimum_required(VERSION 3.22.1)
project(mpv_audio_workstation LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ---------------------------------------------------------------------------
# DSP engine (self-contained C++, no third-party dependencies).
# Always built: the DSP tab works even in a UI-only build.
# ---------------------------------------------------------------------------
add_library(dspengine SHARED
        dsp/dsp_engine.cpp
        dsp/dsp_jni.cpp)
target_include_directories(dspengine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/dsp)
find_library(ANDROID_LOG_LIB log)
target_link_libraries(dspengine ${ANDROID_LOG_LIB})
if(CMAKE_SIZEOF_VOID_P EQUAL 8)
    target_link_options(dspengine PRIVATE "-Wl,-z,max-page-size=16384")
endif()

# ---------------------------------------------------------------------------
# libmpv JNI bridge. libmpv.so and its headers are produced by the GitHub
# Actions native job (scripts/collect-native-libs.sh) and placed in
# app/src/main/jniLibs/<abi>/ and app/src/main/cpp/thirdparty/mpv/include/.
# When they are absent the module is skipped so the app still builds.
# ---------------------------------------------------------------------------
set(MPV_LIB "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libmpv.so")
set(MPV_INCLUDE "${CMAKE_CURRENT_SOURCE_DIR}/thirdparty/mpv/include")

if(EXISTS "${MPV_LIB}" AND EXISTS "${MPV_INCLUDE}/mpv/client.h")
    add_library(mpv_jni SHARED mpv/mpv_jni.cpp)
    target_include_directories(mpv_jni PRIVATE ${MPV_INCLUDE})
    target_link_options(mpv_jni PRIVATE
            "-Wl,-rpath-link,${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")
    if(CMAKE_SIZEOF_VOID_P EQUAL 8)
        target_link_options(mpv_jni PRIVATE "-Wl,-z,max-page-size=16384")
    endif()
    target_link_libraries(mpv_jni ${MPV_LIB} ${ANDROID_LOG_LIB} android)
    message(STATUS "libmpv found for ${ANDROID_ABI}: building mpv_jni")
else()
    message(WARNING "libmpv.so or headers missing for ${ANDROID_ABI}: "
            "building without MPV JNI (engine will report unavailable)")
endif()
