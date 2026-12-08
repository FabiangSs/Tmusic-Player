#!/usr/bin/env bash
# Stage libmpv + FFmpeg shared objects and the matching public mpv headers.
# The prefix cache intentionally contains only the installed prefix, not the
# source checkout, so header discovery must not assume deps/mpv is present.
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

mkdir -p "$OUT_JNI" "$OUT_INC"
echo "== staging $ARCH ($ABI) from $PREFIX"
echo "== NDK: $NDK_DIR"

shopt -s nullglob
libs=("$PREFIX"/lib/*.so)
[ ${#libs[@]} -gt 0 ] || fail "no shared libraries in $PREFIX/lib"
for lib in "${libs[@]}"; do
  [ -f "$lib" ] || fail "broken or missing shared library: $lib"
  # CMake/AGP stages the NDK-matched libc++_shared.so automatically because
  # the JNI targets use ANDROID_STL=c++_shared. Do not also stage the copy
  # from mpv's prefix: AGP rejects duplicate jniLibs-vs-CMake entries.
  if [ "$(basename "$lib")" = "libc++_shared.so" ]; then
    echo "== skip prefix libc++_shared.so (provided by CMake/NDK)"
    continue
  fi
  cp -Lf "$lib" "$OUT_JNI/"
done
[ -f "$OUT_JNI/libmpv.so" ] || fail "libmpv.so was not staged"

# Copy any NDK-provided shared dependency that is not already in the prefix.
# Parse the bracketed SONAME from llvm-readelf rather than relying on columns.
for so in "$OUT_JNI"/*.so; do
  while IFS= read -r needed; do
    [ -n "$needed" ] || continue
    # The app's CMake targets package the NDK-matched C++ runtime.
    [ "$needed" = "libc++_shared.so" ] && continue
    [ -f "$OUT_JNI/$needed" ] && continue
    candidate="$(find "$NDK_DIR/toolchains/llvm/prebuilt" -path '*/sysroot/usr/lib/*' -name "$needed" -type f 2>/dev/null | head -n1 || true)"
    if [ -n "$candidate" ]; then
      cp -Lf "$candidate" "$OUT_JNI/$needed"
    else
      echo "warning: unresolved DT_NEEDED $needed from $(basename "$so")" >&2
    fi
  done < <("$READELF" -d "$so" 2>/dev/null | awk -F'[][]' '/NEEDED/ {print $2}')
done

if [ -x "$STRIP" ]; then
  for so in "$OUT_JNI"/*.so; do
    "$STRIP" --strip-unneeded "$so" || echo "warning: could not strip $so" >&2
  done
fi

# First use headers installed by meson. If a restored prefix lacks them, use
# the source checkout if present; otherwise clone upstream mpv headers. The
# public client API is stable and these headers are needed only to compile JNI.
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
