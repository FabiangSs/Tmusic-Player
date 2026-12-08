# Arquitectura

## Principios

1. **Una sola instancia de libmpv por proceso.** `PlaybackEngine` (singleton) crea
   exactamente un `MpvEngine`, que posee un único `mpv_handle`. La UI, el servicio en
   primer plano y la terminal hablan con esa instancia. No hay un segundo cliente ni
   JSON IPC entre procesos.
2. **El hilo de audio nunca se bloquea.** El procesamiento real ocurre dentro de
   libmpv (su propio hilo de audio). El JNI sólo envía comandos y lee propiedades;
   los callbacks del hilo de eventos sólo publican a `StateFlow`/`SharedFlow`.
3. **Nada se declara implementado si no lo está.** Si `libmpv.so` no está en el APK,
   el motor queda en `UNAVAILABLE` y la UI lo muestra; no hay reproducción simulada.
4. **Código pesado fuera del teléfono.** Los workflows compilan FFmpeg/libmpv.

## Capas

```
Compose (ui/)  ──  ViewModel  ──┬── PlaybackEngine  ── MpvEngine ── JNI ── libmpv
                               ├── ShellSession ── BuiltinShellBackend ── comandos
                               └── DspEngine ── JNI ── dspengine (C++)
PlaybackService (primer plano, MediaSession, notificación)
AudioLibrary / TrackMetadataReader / MediaStaging (MediaStore, SAF, metadatos)
```

### Playback

- `MpvNative` — superficie JNI (`create`, `initialize`, `commandString`,
  `get/setPropertyString`, `observeProperty`, `destroy`, `clientApiVersion`,
  `errorString`). Carga `libmpv_jni.so` de forma perezosa; si falla, `available=false`.
- `MpvEngine` — opciones de arranque (`vo=null`, `vid=no`, `ao=audiotrack`, `idle=yes`,
  sin config/scripts), observación de propiedades en formato string y traducción de
  eventos (`FILE_LOADED`, `END_FILE`, `PROPERTY_CHANGE`, `LOG_MESSAGE`).
- `PlaybackEngine` — fachada del proceso: cola, índice, transporte, volumen,
  diagnóstico y API para la terminal. El auto-avance se dispara con `END_FILE`
  (reason 0 = EOF) y está protegido contra dobles disparos.
- `PlaybackService` — `startForeground` con tipo `mediaPlayback`, `MediaSessionCompat`,
  notificación `MediaStyle`, acciones vía `MediaButtonReceiver`. No crea reproductor.

### Resolución de URIs

libmpv consume rutas o URLs. Los `content://` (SAF/MediaStore) se copian a
`cacheDir/playback` (`MediaStaging`, con poda de 12 entradas) y se reproducen desde
ruta. Las URLs http/https/rtsp pasan directas. Un callback de stream nativo
(`mpv_stream_cb_add_ro`) es la optimización pendiente, documentada y no simulada.

### Terminal

`ShellSession` mantiene salida, historial y `busy`; `ShellBackend` es la interfaz
extensible. `BuiltinShellBackend` es un intérprete propio con comandos que llaman a
APIs reales (mpv, AudioManager, Build, DSP). `ProcessShellBackend` ejecuta una shell
externa desde `nativeLibraryDir` si existe (hoy no se empaqueta). Ver `docs/TERMINAL.md`.

### DSP

`dspengine` es una librería C++ independiente del reproductor: interfaz `Processor`
(prepare/process/reset), `ParametricEq` con biquads RBJ y estado por canal, y cálculo
de respuesta en frecuencia desde los coeficientes reales. `DspEngine` (Kotlin) expone
bandas, ganancias, habilitación y curva. La inserción en la cadena de audio de mpv es
la fase 5b (`docs/DSP.md`).

## Ciclo de vida

- `WorkstationApp` inicializa el motor una vez (idempotente).
- `MainActivity` sólo compone UI y pide `POST_NOTIFICATIONS` en API 33+.
- El servicio sobrevive a la actividad; `PlaybackEngine` no guarda referencias a
  Activities/Contextos de UI (usa `applicationContext`).
- `MpvEngine.close()` hace `mpv_wakeup` → join del hilo de eventos →
  `mpv_terminate_destroy` y libera la referencia global del observer.

## Hilos

| Contexto | Trabajo |
| --- | --- |
| Main | Compose, servicios, comandos de usuario |
| `Dispatchers.IO` | staging de archivos, MediaStore/SAF, metadatos, comandos del shell |
| Hilo de eventos libmpv | traduce eventos a `StateFlow`/`SharedFlow` (sin UI) |
| Hilo de audio libmpv | decodificación/salida (nunca tocado por el JNI) |

`mpv` documenta que sus APIs son seguras entre hilos, por lo que la terminal puede
enviar comandos desde `Dispatchers.IO` sobre el mismo handle.
