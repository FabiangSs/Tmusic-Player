# Capa nativa: FFmpeg + libmpv + JNI

## Estrategia

`mpv-android` **no es una librería AAR**. Su README lo dice explícitamente: hay que
reutilizar `MPVLib`, `BaseMPVView`, el código nativo de `app/src/main/jni` y, sobre
todo, sus **buildscripts**.

Este proyecto:

- reutiliza `mpv-android/buildscripts` (compilación reproducible de FFmpeg, libass,
  dav1d, mbedTLS, libxml2, fontconfig, freetype, fribidi, harfbuzz, libunibreak, Lua,
  libplacebo, curl y mpv);
- **no** copia el APK ni el módulo Gradle de mpv-android;
- escribe su propio JNI mínimo y orientado a audio (`app/src/main/cpp/mpv/mpv_jni.cpp`),
  sin `BaseMPVView`, sin render OpenGL y sin decodificación de vídeo.

## Qué compila el CI

`.github/workflows/native-deps.yml`, matriz por ABI:

| mpv-android arch | Android ABI |
| --- | --- |
| `arm64` | `arm64-v8a` |
| `armv7l` | `armeabi-v7a` |
| `x86_64` | `x86_64` |

Pasos reales del workflow:

1. `git clone --depth 1 --branch <ref> https://github.com/mpv-android/mpv-android`
2. Lee `buildscripts/include/depinfo.sh` para obtener las versiones (NDK, FFmpeg).
3. Verifica que `mpvNdkVersion` de `gradle.properties` coincide con `v_ndk_n`.
4. Restaura la caché `native/mpv-android/buildscripts/prefix/<arch>` con clave
   `libmpv-<abi>-buildscripts-<sha>-ndk<ndk>-ffmpeg<ffmpeg>-mpv<tag>`.
5. Si no hay caché: instala dependencias de host, ejecuta
   `buildscripts/include/download-sdk.sh` (SDK cmdline-tools + NDK) y
   `include/download-deps.sh` (FFmpeg fijado a `v_ci_ffmpeg`, resto de fuentes).
6. `./buildall.sh --arch <arch> mpv` → `prefix/<arch>/lib/libmpv.so` + headers en
   `prefix/<arch>/include/mpv`.
7. `scripts/collect-native-libs.sh` copia los `.so`, resuelve `DT_NEEDED` que falten
   (típicamente `libc++_shared.so` del mismo NDK), aplica `llvm-strip --strip-unneeded`
   y copia los headers a `app/src/main/cpp/thirdparty/mpv/include`.

Versiones actuales (las fija `buildscripts/include/depinfo.sh`, no este repo):
NDK r30 / `30.0.16248370`, FFmpeg `n9.1` (pin de CI), mpv `master` salvo que se
indique `mpv_version` al lanzar el workflow.

## Por qué el NDK debe coincidir

`libmpv.so` y los `libav*.so` se enlazan con `libc++_shared.so` del NDK que los
compiló. El JNI de la app se compila con el NDK que declara Gradle
(`ndkVersion = mpvNdkVersion`). Si no coinciden, el proceso carga dos runtimes C++
distintos: símbolos duplicados y posibles caídas. El workflow falla a propósito si
`gradle.properties` y `buildscripts` no coinciden.

## Salida en el APK

- `app/src/main/jniLibs/<abi>/*.so` (generado, git-ignored)
- `app/src/main/cpp/thirdparty/mpv/include/mpv/*.h` (generado, git-ignored)

`CMakeLists.txt` sólo compila `mpv_jni` cuando encuentra `libmpv.so` y
`mpv/client.h` para esa ABI; sin ellos el APK se sigue generando y la UI informa
`NO LIBMPV`.

## Configuración de mpv

Opciones aplicadas antes de `mpv_initialize()`:

```
vo=null  vid=no  audio-display=no  ao=audiotrack  idle=yes  keep-open=no
gapless-audio=yes  audio-client-name=MPV Audio Workstation
config=no  terminal=no  input-default-bindings=no  input-vo-keyboard=no
osc=no  load-scripts=no  volume-max=130
```

Sin salida de vídeo no hay contexto OpenGL ni hilo de render: menos RAM y CPU,
importante para dispositivos de 4 GB.

## Propiedades observadas

`pause`, `volume`, `time-pos`, `duration`, `media-title`, `path`, `filename`,
`eof-reached`, `idle-active`, `audio-codec-name`, `audio-params/format`,
`audio-params/samplerate`, `audio-params/channel-count`, `audio-out-params/*`,
`metadata/by-key/{Title,Artist,Album}`, `af`.

## Pendientes técnicos (declarados, no simulados)

1. **Stream callback para `content://`** en lugar de copiar a caché
   (`mpv_stream_cb_add_ro` + `ContentResolver` desde JNI). Elimina la copia previa.
2. **Audio filter propio**: insertar el motor DSP en la cadena de mpv (ver `docs/DSP.md`).
3. **`libmpv` LGPL**: si se prefiere evitar obligaciones GPL, hay que añadir
   `--enable-lgpl` al script de mpv y revisar dependencias (`docs/LICENSES.md`).
