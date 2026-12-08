# Compilación y GitHub Actions

## Regla del proyecto

No se compila nada en el teléfono. FFmpeg, libmpv, el JNI y Gradle corren en
GitHub Actions; el resultado son APK en *Artifacts*.

## Workflows

### `android-build.yml` — Android build (APK)

Disparadores:

- `push` a `main` (ignora cambios sólo de documentación) → APK debug.
- `pull_request` → APK debug.
- `workflow_dispatch` (manual) con entradas:
  - `build_type`: `debug` | `release` | `both`
  - `archs`: `arm64` | `arm64 armv7l` | `arm64 armv7l x86_64`
  - `skip_native`: reutiliza las librerías nativas de artifacts recientes

Jobs:

1. **Native deps** → llama a `native-deps.yml`.
2. **Build APK**
   - descarga los artifacts `mpv-native-*` en `app/src/main/` (merge);
   - detecta las ABIs con `libmpv.so` y pasa `-PtargetAbis=...` a Gradle;
   - instala el NDK de `gradle.properties` con `sdkmanager`;
   - `gradle :app:assembleDebug` (y `assembleRelease` si hay firma);
   - publica `apk-debug` (14 días) y `apk-release` (30 días);
   - escribe un resumen con ABIs, tipo y tamaños.

### `native-deps.yml` — Native dependencies (FFmpeg + libmpv)

`workflow_call` + `workflow_dispatch`. Matriz por arquitectura con `fail-fast: false`
y pasos de compilación con `continue-on-error`, de modo que **una ABI secundaria que
falle no bloquea la entrega de `arm64-v8a`**; el resumen indica qué ABI falló.

Caché: `native/mpv-android/buildscripts/prefix/<arch>` con clave

```
libmpv-<abi>-buildscripts-<sha>-ndk<ndk>-ffmpeg<ffmpeg>-mpv<mpv_version>
```

Cambiar de ref de buildscripts, de NDK, de FFmpeg o de tag de mpv invalida sólo lo
necesario. Un *cache hit* salta SDK/NDK/descarga/compilación y sólo vuelve a hacer el
staging en `jniLibs`.

## Firma de release (opcional)

Define estos secretos del repositorio (Settings → Secrets and variables → Actions):

| Secreto | Contenido |
| --- | --- |
| `KEYSTORE_BASE64` | keystore JKS en base64 (`base64 -w0 release.jks`) |
| `KEYSTORE_PASSWORD` | contraseña del keystore |
| `KEY_ALIAS` | alias de la clave |
| `KEY_PASSWORD` | contraseña de la clave |

Sin ellos, el workflow sólo produce debug (instalable y suficiente para probar) y
escribe un aviso en el resumen. Nunca se imprime ni se commitea material de firma:
el keystore se decodifica en el runner, se usa y se borra en un paso `always()`.

## Comandos locales permitidos (sin compilaciones pesadas)

```bash
bash -n scripts/collect-native-libs.sh         # sintaxis del script
python3 -c "import yaml;[yaml.safe_load(open(f)) for f in ['.github/workflows/android-build.yml','.github/workflows/native-deps.yml']]"
python3 -c "import xml.etree.ElementTree as E;E.parse('app/src/main/AndroidManifest.xml')"
g++ -std=c++17 -fsyntax-only -fno-exceptions -fno-rtti app/src/main/cpp/dsp/dsp_engine.cpp
```

Si en el equipo de desarrollo hay Android SDK/JDK, `gradle :app:assembleDebug
-PdisableNative=true` compila sólo la parte Kotlin (sin NDK ni libmpv), útil para
iterar en la UI.

## Solución de problemas

| Síntoma | Causa / solución |
| --- | --- |
| `NDK mismatch` en el workflow nativo | `mpvNdkVersion` (gradle.properties) ≠ `v_ndk_n` del buildscripts. Deben coincidir. |
| `No libmpv.so staged for any ABI` | Todas las ABIs fallaron o `skip_native` sin artifacts recientes. Ejecuta `native-deps.yml` sin `skip_native`. |
| `mpvCreate` nulo / motor UNAVAILABLE | El APK se construyó sin librerías nativas (build local con `-PdisableNative=true`), o el staging falló. |
| Compilación nativa agotada por tiempo | Los jobs tienen 300 min; FFmpeg es lo más lento. Reduce `archs` a `arm64`. |
| APK no instala | targetSdk 35 + minSdk 24; verifica la ABI del dispositivo (`arm64-v8a` para móviles actuales). |
| Release sin firmar | Configura los secretos de firma: un release sin firmar no se instala. |

## Versionado

Las versiones de Gradle/AGP/Kotlin están en `gradle/libs.versions.toml`; la versión de
la app en `app/build.gradle.kts` (`versionCode`/`versionName`). Gradle se instala en CI
con `gradle/actions/setup-gradle` (8.11.1); si prefieres wrapper, ejecuta
`gradle wrapper --gradle-version 8.11.1` una vez y usa `./gradlew`.
