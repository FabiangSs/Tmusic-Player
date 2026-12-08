#!/usr/bin/env bash
# Stage libmpv + FFmpeg shared objects and the matching public mpv headers.
set -Eeuo pipefail

ARCH="${1:?missing mpv arch (arm64|armv7l|x86|x86_64)}"
ABI="${2:?missing Android ABI}"
BUILDSCRIPTS="${3:-native/mpv-android/buildscripts}"
APP_DIR="${4:-app}"

PREFIX="$BUILDSCRIPTS/prefix/$ARCH"
OUT_JNI="$APP_DIR/src/main/jniLibs/$ABI"
OUT_INC="$APP_DIR/src/main/cpp/thirdparty/mpv/include/mpv"

fail() { echo "error: $*" >&2; exit 1; }
trap 'rc=$?; echo "error: staging failed at line $LINENO (exit $rc): $BASH_COMMAND" >&2; exit "$rc"' ERR

[ -f "$PREFIX/lib/libmpv.so" ] || fail "cached/build prefix has no $PREFIX/lib/libmpv.so"

# Find the NDK. A prefix cache does not include the SDK/NDK.
NDK_DIR="$(find "$BUILDSCRIPTS/sdk" -maxdepth 1 -type d -name 'android-ndk-*' 2>/dev/null | sort -V | tail -n1 || true)"
if [ -z "$NDK_DIR" ] && [ -n "${ANDROID_NDK_HOME:-}" ] && [ -d "$ANDROID_NDK_HOME" ]; then
  NDK_DIR="$ANDROID_NDK_HOME"
fi
if [ -z "$NDK_DIR" ]; then
  SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [ -n "$SDK_ROOT" ] && [ -d "$SDK_ROOT/ndk" ]; then
    NDK_DIR="$(find "$SDK_ROOT/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n1 || true)"
  fi
fi
[ -n "$NDK_DIR" ] && [ -d "$NDK_DIR/toolchains/llvm/prebuilt" ] || fail "Android NDK not found"

TOOLCHAIN_BIN="$(find "$NDK_DIR/toolchains/llvm/prebuilt" -mindepth 2 -maxdepth 2 -type d -name bin | head -n1)"
READELF="$TOOLCHAIN_BIN/llvm-readelf"
STRIP="$TOOLCHAIN_BIN/llvm-strip"
[ -x "$READELF" ] || fail "llvm-readelf not found in $NDK_DIR"

rm -rf "$OUT_JNI"
mkdir -p "$OUT_JNI" "$OUT_INC"
echo "== staging $ARCH ($ABI) from $PREFIX"
echo "== NDK: $NDK_DIR"

shopt -s nullglob
libs=("$PREFIX"/lib/*.so)
[ ${#libs[@]} -gt 0 ] || fail "no shared libraries in $PREFIX/lib"
for lib in "${libs[@]}"; do
  [ -f "$lib" ] || fail "broken or missing shared library: $lib"
  # CMake/AGP packages the ABI-matched libc++_shared.so via ANDROID_STL=c++_shared.
  if [ "$(basename "$lib")" = "libc++_shared.so" ]; then
    echo "== skip prefix libc++_shared.so (provided by CMake/NDK)"
    continue
  fi
  cp -Lf "$lib" "$OUT_JNI/"
done
[ -f "$OUT_JNI/libmpv.so" ] || fail "libmpv.so was not staged"

# Verify DT_NEEDED entries only reference staged libs, CMake's libc++_shared.so,
# or Android OS system libraries (never copy NDK sysroot stubs into the APK).
for so in "$OUT_JNI"/*.so; do
  while IFS= read -r needed; do
    [ -n "$needed" ] || continue
    [ -f "$OUT_JNI/$needed" ] && continue
    case "$needed" in
      libc++_shared.so|libc.so|libm.so|libdl.so|libz.so|liblog.so|libandroid.so|libEGL.so|libGLESv2.so|libGLESv3.so|libOpenSLES.so|libmediandk.so|libvulkan.so|libaaudio.so)
        continue
        ;;
      *)
        echo "warning: unresolved DT_NEEDED $needed from $(basename "$so")" >&2
        ;;
    esac
  done < <("$READELF" -d "$so" 2>/dev/null | awk -F'[][]' '/NEEDED/ {print $2}')
done

# Sanity check: make sure every staged .so actually matches the target ABI.
case "$ABI" in
  arm64-v8a)   expected_arch="AArch64" ;;
  armeabi-v7a) expected_arch="ARM" ;;
  x86)         expected_arch="80386" ;;
  x86_64)      expected_arch="X86-64" ;;
  *)           expected_arch="" ;;
esac
if [ -n "$expected_arch" ]; then
  for so in "$OUT_JNI"/*.so; do
    machine="$("$READELF" -h "$so" 2>/dev/null | awk -F: '/Machine:/ {print $2}')"
    if ! echo "$machine" | grep -qi "$expected_arch"; then
      fail "$(basename "$so") has wrong ELF arch '$machine' for $ABI (expected $expected_arch)"
    fi
  done
fi

if [ -x "$STRIP" ]; then
  for so in "$OUT_JNI"/*.so; do
    "$STRIP" --strip-unneeded "$so" || echo "warning: could not strip $so" >&2
  done
fi

HEADER_DIR=""
for candidate in "$PREFIX/include/mpv" "$BUILDSCRIPTS/deps/mpv/include"; do
  if [ -f "$candidate/client.h" ]; then HEADER_DIR="$candidate"; break; fi
done
if [ -z "$HEADER_DIR" ]; then
  MPV_HEADERS="$BUILDSCRIPTS/deps/mpv-headers"
  if [ ! -f "$MPV_HEADERS/include/client.h" ]; then
    mkdir -p "$BUILDSCRIPTS/deps"
    git clone --depth 1 https://github.com/mpv-player/mpv.git "$MPV_HEADERS"
  fi
  [ -f "$MPV_HEADERS/include/client.h" ] || fail "could not obtain mpv client headers"
  HEADER_DIR="$MPV_HEADERS/include"
fi

header_files=("$HEADER_DIR"/*.h)
[ ${#header_files[@]} -gt 0 ] || fail "no public mpv headers found in $HEADER_DIR"
cp -f "${header_files[@]}" "$OUT_INC/"
[ -f "$OUT_INC/client.h" ] || fail "client.h missing after header staging"

echo "== staged shared libraries:"
find "$OUT_JNI" -maxdepth 1 -type f -name '*.so' -printf '   %f (%k KB)\n' | sort
echo "== staged mpv headers from $HEADER_DIR:"
find "$OUT_INC" -maxdepth 1 -type f -name '*.h' -printf '   %f\n' | sort
