# Licencias y obligaciones de distribución

> No es asesoramiento legal. Antes de publicar el APK en una tienda, revisa las
> licencias exactas de las versiones que compiles.

## Componentes nativos incluidos en el APK

| Componente | Licencia | Notas |
| --- | --- | --- |
| **mpv / libmpv** | **GPLv2+** (configuración por defecto) | Configurable a LGPLv2.1+ con `--enable-lgpl`; los buildscripts usados **no** lo activan |
| **FFmpeg** | LGPLv2.1+ (GPL si se habilitan componentes GPL) | El script de mp-android compila con sus flags; revisa `scripts/ffmpeg.sh` del buildscripts |
| libass | ISC | Subtítulos (aunque aquí no se usa vídeo) |
| dav1d | BSD-2-Clause | Decodificador AV1 |
| mbedTLS | Apache-2.0 | TLS |
| libcurl | curl (MIT-like) | HTTP(S) |
| Lua | MIT | Scripting de mpv (deshabilitado en runtime: `load-scripts=no`) |
| libplacebo | LGPLv2.1+ | Render (no usado en audio) |
| freetype, fontconfig, harfbuzz, fribidi, unibreak, libxml2 | FTL/GPL, MIT-like, MIT, LGPL/MPL, MIT, MIT | Tipografía/subtítulos |
| libc++ | Apache-2.0 with LLVM exception | Runtime C++ del NDK |

## Consecuencia práctica

La configuración por defecto de mpv es **GPLv2+**. Un APK que incluya ese
`libmpv.so` es una obra distribuible sólo si se cumple la GPL: entregar (o poner a
disposición) el **código fuente completo** de la aplicación y del mpv modificado bajo
una licencia compatible, junto con los avisos de copyright.

Este repositorio es público y contiene todo el código de la app, así que la
obligación se satisface mientras permanezca público y se conserven los avisos.
Si necesitas otra licencia para tu app:

1. añade `-Denable-lgpl=true` (o el flag equivalente) al script de mpv de
   `mpv-android/buildscripts` en un fork propio y verifica que ninguna dependencia
   arrastre GPL;
2. o mantén la app bajo GPLv3 (compatible con GPLv2+ de mpv vía "or later").

## Este repositorio

El código propio de la app (Kotlin/C++/workflows) se distribuye bajo **GPLv3** para
ser compatible con el `libmpv` GPLv2+ incluido. Ver `LICENSE`.

## Marcas

"MPV", "FFmpeg" y "Termux" pertenecen a sus respectivos proyectos. Este proyecto no
está afiliado a mpv-android, mpv ni FFmpeg.
