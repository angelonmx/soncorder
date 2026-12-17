# Notas de desarrollo de SonCorder

Fork de [RecordingStudio](https://github.com/Leonidius20/RecordingStudio) de Leonidius20, GPL-3.0.

## Estado

Hecho:
- `branding.properties` en la raíz: nombre, applicationId, prefijo de formatos y
  extensiones (.scbk copia completa, .scp perfil). Es el ÚNICO archivo que hay que
  tocar para renombrar la app.
- `app/build.gradle.kts` lee ese archivo: applicationId, app_name, app_name_short,
  BuildConfig.BRAND_FILE_PREFIX / BRAND_BACKUP_EXTENSION / BRAND_PROFILE_EXTENSION.
- `app/src/main/res/values/strings.xml` traducido al español (44 cadenas).
- Compila: `:app:assembleFullDebug`, APK en `app/build/outputs/apk/full/debug/`.

Pendiente, en orden:
1. Renombrar el paquete del código `io.github.leonidius20.recorder` a
   `com.angelonmx.soncorder` (namespace en los 11 módulos + 537 archivos).
2. Navegación con secciones: Grabación, Carpetas, Perfiles, Ajustes, Acerca de.
3. Carpetas: subcarpetas de `Recordings/SonCorder/` en MediaStore; diálogo al
   iniciar la grabación con nombre, carpeta y perfil.
4. Perfiles: modelo, 4 predefinidos, editor con efectos desplegables en la misma
   pantalla (sin botón de "ajustar", sin ajustes globales), acciones Duplicar,
   Copiar al portapapeles, Editar, Eliminar, Compartir, Cancelar.
5. Efectos: ecualizador y limitador en vivo sobre la ruta PCM/WAV
   (`PcmAudioRecorder`), que es la única ruta donde se puede procesar audio.
   En formatos comprimidos (MediaRecorder) no hay dónde insertar DSP.
6. Exportar/importar solo perfiles (.scp) y copia de seguridad completa (.scbk,
   con ajustes y nombres de carpetas).
7. Repaso de TalkBack: etiquetas en lista y reproductor, descripción combinada
   por fila, sin controles mudos ni gestos crudos.

## Entorno de compilación

- JDK 21, SDK Android 37 (`platforms;android-37.0`), build-tools 37.0.0,
  NDK 26.1.10909125, CMake 3.22.1 (Ninja viene dentro).
- `gradle.properties` ajustado a `-Xmx1400m` y `org.gradle.parallel=false` para
  máquinas con poca memoria; en la de Ángel se puede subir.
- `local.properties` con `sdk.dir` no se versiona.

## Nota de accesibilidad

Cada control nuevo debe llevar etiqueta, valor actual y acción para TalkBack.
Nada de gestos crudos sin acción alternativa.
