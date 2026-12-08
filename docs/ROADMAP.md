# Fases y estado

## Fase 1 — Auditoría ✅

El repositorio era un seed vacío (un archivo `Comenzamos`, un commit, rama `main`).
No había Gradle, ni código nativo, ni workflows, ni dependencias reutilizables.
Conclusión: proyecto nuevo dentro del mismo repositorio, sin tocar el archivo
preexistente. `mpv-android` no es un AAR: se reutilizan sus buildscripts y se escribe
JNI propio (ver `docs/NATIVE.md`).

## Fase 2 — Esqueleto Android ✅

Gradle 8.11.1 + AGP 8.7.3 + Kotlin 2.0.21 + Compose Material 3, tema oscuro,
navegación inferior PLAYER / TERMINAL / DSP, recursos, manifest con permisos de
audio/notificación y servicio `mediaPlayback`.

## Fase 3 — MPV ⏳ (código completo, sin verificar en dispositivo)

JNI (`mpv_jni.cpp`), `MpvNative`, `MpvEngine` (opciones audio-only, propiedades
observadas, eventos), `PlaybackEngine` (cola, transporte, volumen, diagnóstico),
`PlaybackService` (foreground + MediaSession + notificación), staging de `content://`.

Pendiente de verificación real: primera ejecución del workflow y prueba en hardware.
Riesgos conocidos: nombre del `ao` (`audiotrack`) en el build de mpv-android;
comportamiento de `loadfile` con rutas del cache.

## Fase 4 — Terminal ✅ (parcial por diseño)

Intérprete propio con parser de comillas/comentarios, historial, salida en streaming,
scripts, panel de diagnóstico, control del mismo motor, 3 backends declarados.
Shell Linux real: **no incluida**; backend `process` listo y plan proot/busybox en
`docs/TERMINAL.md`.

## Fase 5 — DSP ✅ (motor) / ⏳ (integración)

Motor C++ con biquads RBJ, respuesta real y self-test; UI con curvas y controles.
Pendiente 5b: insertar el motor en la cadena de audio de libmpv (`docs/DSP.md`).

## Fase 6 — Optimización ⏳

Hecho: sin vídeo/OpenGL, una sola instancia de mpv, `StateFlow` en lugar de polling,
`collectAsStateWithLifecycle`, compilación release sin minify por estabilidad,
staging con caché podada, límites de salida del terminal.

Pendiente tras probar en dispositivo: medir RAM/CPU, `time-pos` (frecuencia de
eventos), tamaño de APK por ABI (split por ABI si hace falta), latencia de audio,
comportamiento con pantalla apagada y con audio focus.

## Siguientes entregables técnicos

1. Ejecutar `android-build.yml` y corregir lo que falle (primera compilación real).
2. Instalar el APK y validar reproducción, servicio y notificación en Android 13–15.
3. `mpv_stream_cb_add_ro` para `content://` (quitar la copia a caché).
4. Decidir la vía de integración DSP y medir latencia.
5. Empaquetar busybox/proot si se quiere un shell Linux real.
6. Splits por ABI y `minifyEnabled` con reglas si el tamaño importa.
