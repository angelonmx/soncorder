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
