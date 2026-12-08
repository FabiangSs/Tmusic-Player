# Terminal integrada

## Qué es

Un intérprete **propio** (`mvpsh`) dentro de un panel con fondo oscuro, entrada,
historial, salida en tiempo real y scripts. Controla el mismo `mpv_handle` que el
reproductor: `PlaybackEngine` es el único punto de acceso, así que no hay dos clientes
de mpv ni una reproducción paralela.

No es bash y no finge serlo: `backend` lista los backends y su disponibilidad real.

## Backends

```kotlin
interface ShellBackend {
    val id: String
    val displayName: String
    val available: Boolean
    val description: String
    suspend fun execute(line: String): List<ShellLine>
}
```

| Backend | Estado | Descripción |
| --- | --- | --- |
| `builtin` | **activo** | Intérprete propio con comandos mpv/sys/dsp/run |
| `process` | implementado, **inerte** | Ejecuta un binario de `nativeLibraryDir` (`libbusybox.so`, `libsh.so`, `libproot.so`) con timeout de 15 s. Se activa solo si el binario existe |

`ShellSession` selecciona el primer backend disponible, mantiene historial (200
entradas), limita la salida a 2000 líneas y bloquea la anidación de scripts a 8 niveles.

## Comandos

```
help [comando]            ayuda general o de un comando
clear                     limpia la salida
history                   historial
backend                   backends y disponibilidad
echo <texto>

mpv status                motor, archivo, posición, códec, salida, cola
mpv version               versión de mpv + client API + FFmpeg
mpv file                  ruta/URI actual
mpv play|pause|toggle|stop|next|prev
mpv seek <s|+s|-s>
mpv volume [0-130]
mpv load <ruta|url>
mpv prop get <nombre>
mpv prop set <nombre> <valor>
mpv af [show|set <spec>|clear]
mpv cmd <comando mpv crudo>

sys device                modelo, Android, ABIs, núcleos, RAM
sys audio                 AudioManager + parámetros reales de salida de mpv
sys app                   paquete, versión, estado del motor, nativeLibraryDir

dsp status|bands|set|setband|enable|disable|preamp|reset|response|selftest

scripts [list|read <nombre>]
run <nombre>              ejecuta files/scripts/<nombre>.sh línea a línea
```

Los scripts viven en el directorio privado de la app (`files/scripts`), una orden por
línea, `#` para comentarios. `run` los reinyecta en el propio intérprete, con el
mismo control de recursión.

## Por qué no hay un shell Linux "de verdad" todavía

Requisito del proyecto: no simular un shell. Alternativas evaluadas:

1. **`bash`/`sh` del sistema.** No existe en Android (`/system/bin/sh` es `mksh` y
   sólo sirve para scripts del sistema); `Runtime.exec("sh")` no da un entorno Linux
   utilizable ni paquetes.
2. **Termux como dependencia.** Termux es una app aparte con su propio
   `targetSdk`/`prefix`. No se puede enlazar como librería: su fortaleza es su
   *bootstrap* de binarios y su `$PREFIX`. Compartir su userland desde otra app
   requiere ejecutar binarios fuera de tu sandbox, y en Android 10+ los binarios
   extraídos en el directorio de datos **no son ejecutables** (W^X / `noexec`).
3. **proot-distro dentro de la app.** Técnicamente viable: `proot` intercepta
   syscalls por `ptrace` y permite un rootfs Linux real sin root. Requiere empaquetar
   `proot` y el rootfs, extraer los binarios a un directorio ejecutable, y aceptar el
   coste (~100–300 MB y sobrecoste de `ptrace` en operaciones de fichero).
4. **Busybox estático en `lib/<abi>/libbusybox.so`.** Es el camino más limpio en una
   APK: los ficheros de `nativeLibraryDir` sí son ejecutables, así que un busybox
   estático renombrado a `lib*.so` se puede lanzar con `ProcessBuilder` sin afectar a
   `targetSdk`. Sólo da utilidades busybox, no un Linux completo.

Decisión actual (fase 4): el backend `process` ya implementa el punto 4 (ejecución
real, `redirectErrorStream`, timeout y `exit code`); **no se incluye el binario**, por
lo que `available=false` y la terminal lo reporta como no instalada. El punto 3
(proot + rootfs) queda como fase posterior.

## Aislamiento

- No hay ejecución de shell arbitraria por defecto: los comandos son un registro
  cerrado y cada uno valida argumentos.
- La terminal no recibe permisos adicionales; usa el contexto de la app y sus
  permisos (MediaStore/SAF otorgados por el usuario).
- `process` limita a 15 s y no permite `cd`/pipes fuera del binario.
- Si en el futuro se añade un rootfs, debe vivir en `filesDir` y ejecutarse vía
  `nativeLibraryDir` o proot, nunca con `su`.
