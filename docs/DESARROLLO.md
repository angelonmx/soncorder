# SonCorder: notas de desarrollo

Fork de [RecordingStudio](https://github.com/Leonidius20/RecordingStudio) de Leonidius20, GPL-3.0.
App de Ángel (angelonmx).

## Identidad

Todo se cambia en `branding.properties` (raíz del proyecto): nombre visible, applicationId,
nombre de la carpeta dentro de Recordings/, prefijo de formatos y extensiones (.scbk copia
completa, .scp perfil). El build genera además BuildConfig.BRAND_APP_FOLDER,
BRAND_FILE_PREFIX, BRAND_BACKUP_EXTENSION y BRAND_PROFILE_EXTENSION.

Para renombrar también el paquete del código hay que cambiar `namespace` en los
`build.gradle.kts` de los módulos y las declaraciones `package` (hoy `com.angelonmx.soncorder`).

## Qué hay hecho

- Español completo en la interfaz.
- Motor de efectos propio en `audio/effects/`: ecualizador de 8 bandas (biquads RBJ) y
  limitador de picos, con pruebas unitarias (`EffectChainTest`, 5 pruebas).
- Perfiles en `profiles/`: modelo, JSON, repositorio con los cuatro de fábrica, editor con
  interruptor por efecto y ajustes desplegados en la misma pantalla, y acciones duplicar,
  copiar al portapapeles, editar, eliminar, compartir y cancelar.
- Carpetas en `folders/`: nombre persistente y archivos en MediaStore bajo
  `Recordings/SonCorder/<carpeta>/`.
- Diálogo de inicio (`ui/start/`): nombre, carpeta y perfil antes de grabar.
- Navegación de cinco secciones: Grabación, Carpetas, Perfiles, Ajustes, Acerca de.
- Copia de seguridad (`backup/BackupManager`): exportar e importar perfiles (.scp) y copia
  completa (.scbk) desde Ajustes, en dos secciones separadas.
- Efectos en vivo en la ruta PCM/WAV (`PcmAudioRecorder`) y procesado al terminar para
  formatos comprimidos (`CompressedAudioPostProcessor`, decodifica, procesa y recomprime;
  si falla, deja el archivo original).
- Accesibilidad: filas de grabaciones con descripción combinada, perfiles y carpetas con
  descripción y botón de opciones etiquetado, controles del editor con nombre y valor.

## Compilar

```
export JAVA_HOME=/ruta/jdk21 ANDROID_HOME=/ruta/android-sdk
./gradlew :app:assembleFullDebug              # APK de desarrollo, todas las ABI
./gradlew :app:assembleFullPrueba -Psoncorder.abiFilter=arm64-v8a \
    -Psoncorder.compressNativeLibs=true       # APK de prueba, firmado con debug, arm64
./gradlew :app:testFullDebugUnitTest          # pruebas unitarias
```

Necesita JDK 21, SDK de Android 37, NDK 26.1.10909125 y CMake 3.22.1 (Ninja viene dentro).

`gradle.properties` está con poca memoria (1250 MB) porque el entorno de compilación tiene 2 GB;
en una máquina normal se puede subir a 3 GB.

## Pendiente

- Probar en el teléfono: grabación en WAV con "sin procesar", diálogo de inicio, procesado
  posterior en comprimidos y repaso con TalkBack.
- Subir targetSdk de 36 a 37 cuando la prueba en Android 17 salga bien.
- Fijar versionName y versionCode propios (hoy vienen del autoversion del proyecto original).
- Sustituir el enlace del repositorio de reportes de fallos por el del repositorio de SonCorder.


## Grabacion y codificacion

- Captura: AudioRecord con la fuente del perfil (incluye SIN PROCESAR y VOZ PARA ACTUACION), mono o estereo, PCM de 16 bits.
- WAV: se escribe PCM directamente, con los efectos aplicados en vivo.
- M4A (AAC), OGG (Opus) y MP3: la captura PCM pasa por el motor de efectos y va directo al codificador, que escribe el archivo mientras se graba.
  - M4A y OGG: MediaCodec + MediaMuxer (OGG necesita Android 10 o mas nuevo y codificador Opus en el telefono).
  - MP3: Shine (LGPL-2.1), compilado como biblioteca nativa en app/src/main/cpp.
- Si el codificador no arranca, la grabacion sigue en WAV y el archivo queda como .wav: nunca se pierde el audio.
- Los formatos y los codificadores van amarrados: cada contenedor ofrece solo sus codigos validos y los perfiles con combinaciones imposibles se migran al abrirlos.
