# MPV AUDIO WORKSTATION (Android)

Reproductor de audio Hi-Fi basado en **libmpv + FFmpeg**, con una **terminal integrada**
que controla el mismo motor y una **arquitectura DSP nativa en C++**, empaquetado como
una sola APK Android (Kotlin + Jetpack Compose + NDK).

Todo el trabajo pesado (FFmpeg, libmpv, JNI, Gradle) ocurre en **GitHub Actions**.
No se compila nada en el teléfono: desde Android abres Actions → ejecutas el workflow →
descargas el APK de los *Artifacts*.

---

## Estado real (fase 4 de 6)

| Área | Estado |
| --- | --- |
| Proyecto Gradle/Kotlin/Compose | Creado desde cero (repo semilla vacío) |
| UI Player / Terminal / DSP | Implementada (navegación inferior, tema oscuro) |
| libmpv compartido (una instancia) | JNI propio: crear, opciones, comandos, propiedades observadas, log, cierre limpio |
| Reproducción de audio | `vo=null`, `ao=audiotrack`, sin vídeo; carga de archivos, pausa, stop, seek, volumen, cola con auto-avance en EOF |
| Servicio en primer plano + MediaSession | Implementado (notificación multimedia, media buttons, Android 13+/15) |
| Terminal | Intérprete propio real (`mvpsh`) con comandos `mpv`, `sys`, `dsp`, scripts. **No** es bash |
| Shell Linux real (Termux/proot) | **No incluida**. Backend `process` implementado pero inerte sin binario; análisis y plan en `docs/TERMINAL.md` |
| Motor DSP C++ | Ecualizador paramétrico real (biquad RBJ) + respuesta en frecuencia + self-test |
| DSP insertado en la cadena de mpv | **Pendiente** (fase 5b). La UI lo declara explícitamente |
| Workflows CI | `android-build.yml` (APK) y `native-deps.yml` (libmpv/FFmpeg con caché) |

Lo que **no** está verificado: el APK no se ha compilado todavía en este entorno
(sin SDK/NDK aquí). La primera ejecución del workflow es la verificación real.

---

## Cómo obtener el APK (desde el teléfono)

1. Abre el repositorio en GitHub → pestaña **Actions**.
2. Elige **Android build (APK)** → **Run workflow**.
   * `build_type`: `debug` (rápido) o `both` (debug + release firmada si hay secretos).
   * `archs`: `arm64` es suficiente para móviles actuales.
3. Espera: la primera ejecución compila FFmpeg + libmpv por ABI
   (30–90 min por ABI); las siguientes reutilizan la caché del *prefix* (minutos).
4. Descarga **`apk-debug`** desde **Artifacts** e instálalo.

`skip_native = true` reutiliza las librerías nativas ya publicadas como artifacts
(útil para iterar sólo en Kotlin/Compose).

---

## Estructura

```
app/src/main/java/com/fabiangs/mpvworkstation/
  MainActivity.kt, WorkstationApp.kt        # entrada + navegación inferior
  ui/player|terminal|dsp/                   # pantallas Compose
  playback/                                 # MpvNative (JNI), MpvEngine, PlaybackEngine, PlaybackService
  library/                                  # MediaStore, SAF, metadatos, carátulas, staging
  terminal/                                 # ShellSession, parser, backend integrado, comandos
  dsp/                                      # DspNative (JNI), DspEngine
app/src/main/cpp/
  mpv/mpv_jni.cpp                           # puente libmpv (sólo audio)
  dsp/dsp_engine.{h,cpp}, dsp_jni.cpp       # motor DSP (sin dependencias)
  CMakeLists.txt
.github/workflows/android-build.yml         # workflow principal
.github/workflows/native-deps.yml           # workflow reutilizable (FFmpeg + libmpv)
scripts/collect-native-libs.sh              # staging de .so + headers en el módulo
docs/                                       # arquitectura, build, terminal, DSP, licencias
```

## Documentación

- [Arquitectura](docs/ARCHITECTURE.md)
- [Compilación y CI](docs/BUILD.md)
- [Capa nativa / libmpv](docs/NATIVE.md)
- [Terminal](docs/TERMINAL.md)
- [DSP](docs/DSP.md)
- [Licencias](docs/LICENSES.md)
- [Roadmap y fases](docs/ROADMAP.md)

## Comandos rápidos de la terminal

```
help                 lista de comandos
mpv status           estado real del motor (propiedades observadas)
mpv volume 80        volumen del motor mpv
mpv seek 90          salto absoluto en segundos
mpv af set "equalizer=f=1000:t=q:w=1:g=3"
sys audio            dispositivo de audio, sample rate, salida mpv
dsp bands            bandas del ecualizador nativo
dsp selftest         procesa un seno de 1 kHz en C++ y reporta picos
run mi_script        ejecuta files/scripts/mi_script.sh línea a línea
```

## Aviso de licencias

El APK incluye **libmpv (GPLv2+ en la configuración por defecto de mpv)** y
**FFmpeg**, además de libass, dav1d, mbedTLS, curl, Lua y libplacebo.
Si distribuyes el APK, debes cumplir GPL/LGPL: ver [docs/LICENSES.md](docs/LICENSES.md).
