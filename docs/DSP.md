# Motor DSP

## Estado

Implementado y funcional **offline**: procesa buffers `float` intercalados en C++ y
calcula su respuesta en frecuencia desde los coeficientes reales. **No** está
insertado todavía en la cadena de audio de libmpv: la pestaña DSP lo indica y la
terminal lo repite (`dsp status` → `cadena mpv: sin insertar`).

## Componentes

```
app/src/main/cpp/dsp/
  dsp_engine.h     Processor, ParametricEq, Biquad
  dsp_engine.cpp   RBJ cookbook, DF2T, magnitud, respuesta
  dsp_jni.cpp      puente con DspNative
app/src/main/java/.../dsp/
  DspNative.kt     firmas JNI
  DspEngine.kt     fachada: bandas, ganancia, curvas, self-test
```

### Interfaz de procesador

```cpp
class Processor {
public:
    virtual ~Processor() = default;
    virtual void prepare(double sampleRate, int channels, int maxFrames) = 0;
    virtual void process(float* interleaved, int frames) = 0;  // sin allocaciones
    virtual void reset() = 0;
    virtual const char* name() const = 0;
};
```

`process()` corre en el hilo de audio: no asigna memoria, no bloquea y no toca JNI.
Todo procesador futuro (convolución, reconstrucción temporal, fase, psicoacústica)
entra por esta interfaz sin tocar al reproductor.

### Ecualizador paramétrico

- 10 bandas ISO (31.25 Hz … 16 kHz), `peak` salvo `lowshelf`/`highshelf` en los
  extremos; `setBand()` permite cualquier frecuencia/Q/tipo.
- Coeficientes RBJ normalizados; estado por canal (máx. 8) en forma directa II
  traspuesta.
- `responseDb(f)` multiplica las magnitudes de cada biquad habilitado por la ganancia
  de preamplificación (`setPreampDb`, ±24 dB).
- Ganancia de banda limitada a ±24 dB; frecuencia a `[10 Hz, 0.49·fs]`; Q a `[0.1, 20]`.

El *self test* genera 0,25 s de seno a 1 kHz, lo pasa por la cadena real y reporta
pico de entrada/salida y RMS. Es una prueba verdadera del código C++, no un mock.

## Cómo se insertará en la reproducción (fase 5b)

Opciones evaluadas, en orden de menor a mayor coste:

1. **Filtros de FFmpeg vía `af`** (ya disponible: `mpv af set "..."`). Cubre EQ y
   dinámica, pero no nuestro código C++ propio.
2. **Salida PCM de mpv + AudioTrack propio**: `ao=pcm` a un pipe/FIFO, el motor
   procesa y nosotros escribimos en `AudioTrack`. Da control total, a cambio de
   gestionar buffering, sync y latencia dentro de la app.
3. **Filtro de audio propio en mpv** (compilar un `af_*` adicional o exponer el
   procesador por la API de filtros de mpv): máxima integración, pero obliga a tocar
   la compilación de mpv y su ABI.

Decisión pendiente de medir en dispositivo; no se declara ninguna como hecha.

## Requisitos de tiempo real

- Tamaño de bloque típico 256–1024 frames; el motor ya procesa por bloques.
- Sin `new`/`malloc`, sin locks, sin JNI dentro de `process()`.
- `prepare()` sólo cuando cambia el formato (sample rate/canales).
- Cambios de coeficientes desde la UI son atómicos por banda; el estado se conserva
  para evitar clics (pendiente: rampas de ganancia suave).
