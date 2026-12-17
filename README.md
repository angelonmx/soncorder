# SonCorder

Grabadora de voz para Android, en español y accesible con TalkBack.

Hecha por [Ángel (angelonmx)](https://github.com/angelonmx), construida sobre
[RecordingStudio](https://github.com/Leonidius20/RecordingStudio) de Leonidius20.
Licencia GNU GPL v3 (ver [LICENSE](LICENSE)).

## Qué hace

- **Grabación comprimida en vivo**: la captura es PCM con `AudioRecord`, cada bloque pasa por el
  motor de efectos del perfil y va directo al codificador, que escribe el archivo mientras se graba.
  No se guarda un WAV gigante para convertir al final.
- **Formatos**: WAV (PCM de 16 bits o flotante de 32), M4A (AAC), OGG (Opus) y MP3.
  M4A y OGG usan los codificadores de Android (MediaCodec + MediaMuxer); MP3 usa
  [Shine](https://github.com/toots/shine) (LGPL-2.1) compilado dentro de la app.
- **Nunca se pierde una grabación**: si el teléfono no puede codificar el formato elegido, la
  grabación sigue en WAV y el archivo queda como `.wav`.
- **Perfiles**: fuente de micrófono (incluye SIN PROCESAR y VOZ PARA ACTUACIÓN), mono o estéreo,
  frecuencia de muestreo, calidad y efectos (ecualizador de 8 bandas y limitador). Los efectos se
  aplican en vivo y también en los formatos comprimidos.
- **Carpetas de verdad**: las grabaciones se guardan en `Recordings/SonCorder/<carpeta>/`, con
  subcarpetas, buscador, renombrar, borrar y reproducción desde la lista.
- **Exportar e importar**: perfiles (`.scp`) y copia de seguridad completa (`.scbk`).
- **Accesibilidad**: toda la interfaz tiene etiquetas, valores y acciones para TalkBack; el panel
  de navegación se abre con un botón con etiqueta, no con gestos ocultos.

## Estructura del proyecto

- `app/`: interfaz, perfiles, carpetas, exportación/importación, codificadores en vivo y
  `app/src/main/cpp/` con el codificador MP3 (Shine) y su puente JNI.
- `audio_config/`: contenedores, codificadores, fuentes de micrófono y consulta de lo que el
  teléfono puede hacer de verdad.
- `recorder/domain/`, `entities/`, `common/ui/`, `file_import/`, `di/`: piezas heredadas del
  proyecto original.
- `docs/DESARROLLO.md`: notas de arquitectura y del camino de grabación.

## Compilar

Requisitos: JDK 17, Android SDK 37, NDK 26.1.10909125 y CMake 3.22.1.

```bash
./gradlew :app:assembleFullDebug        # APK de depuracion
./gradlew :app:testFullDebugUnitTest    # pruebas unitarias
```

APK de prueba instalable en un telefono (arm64, firmado con la llave de depuracion):

```bash
./gradlew :app:assembleFullPrueba -Psoncorder.abiFilter=arm64-v8a -Psoncorder.compressNativeLibs=true
```

## Firma

El build de release toma la llave de `android-keystore.jks` y las contrasenas de
`secrets.properties` en local, o de las variables de entorno
`SIGNATURE_KEYSTORE_PASSWORD`, `SIGNATURE_KEY_PASSWORD` y `SIGNATURE_KEY_ALIAS` en integración
continua. Las llaves no se guardan en el repositorio.

El flujo `.github/workflows/release.yml` compila el APK de release y lo deja como artefacto del
run. No crea etiquetas ni publica releases: eso lo decide el dueño del repositorio.

## Créditos

- Proyecto original: [RecordingStudio](https://github.com/Leonidius20/RecordingStudio) de
  Leonidius20, GNU GPL v3.
- Codificador MP3: [Shine](https://github.com/toots/shine), de Savonet, GNU LGPL v2.1.
- Codificadores AAC y Opus: los que trae Android.
