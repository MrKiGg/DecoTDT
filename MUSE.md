# Instrucciones para Muse: generar el APK de Deco TDT

Eres el agente que se encarga de **compilar el APK** de este proyecto y de dejarlo listo
para instalar. El codigo fuente ya esta escrito. No lo has de reescribir: tu trabajo es
compilarlo, corregir lo minimo si no compila, y entregar el APK con un informe.

## 1. Objetivo

App de Android TV que reproduce la TDT por antena en un **Deco 4K V2 de Euskaltel**
(Vantiva/Technicolor, UZE4052EKT, Android 9, API 28, ARM 32 bit `armeabi-v7a`).
La app sintoniza la entrada de TV del sistema con un `TvView`.

## 2. Contexto tecnico ya verificado (por analisis del codigo del deco)

- Entrada de TV: `com.technicolor.android.dtvinput/.DtvInputService`, servicio estandar
  `TvInputService` protegido con `android.permission.BIND_TV_INPUT` (permiso del sistema
  que solo exige el framework, no la app cliente).
- La app de pruebas de Technicolor hace exactamente esto:
  `tvView.tune("com.technicolor.android.dtvinput/.DtvInputService", uri)` con
  `uri = content://android.media.tv/channel/<id>`.
- `DtvInputSession.onTune(Uri)` **no comprueba quien llama**: busca el canal en la base de
  datos de TV del sistema con sus propios permisos (privilegiado) y dibuja en el `Surface`
  del `TvView`.
- Una app normal **no puede leer** la lista de canales (`ACCESS_ALL_EPG_DATA` es privilegiado),
  por eso los ids se meten a mano en `app/src/main/assets/canales.txt`.
- Los ids son numeros no consecutivos (ej. ETB1 = 10543). No intentes adivinarlos.

## 3. Lo que NO esta verificado

- Que una app normal pueda sintonizar esa entrada en el deco real. Es la hipotesis
  principal; se prueba en el paso 6 y la hace el usuario (tu no tienes el deco).
- La compilacion: el proyecto se escribio sin compilarlo nunca.

## 4. Reglas

- No cambies el `INPUT_ID`, el formato de la URI ni la logica de `tune()` salvo que la
  compilacion lo exija.
- `minSdk 28` y `targetSdk 28` son intencionados (el deco es Android 9). No los subas.
- No anadas dependencias (AndroidX, Kotlin, etc.). El proyecto no usa ninguna.
- No anadas Gradle wrapper (`gradlew`, `gradle-wrapper.*`). El workflow usa Gradle 8.7
  instalado por `gradle/actions/setup-gradle`. Solo si el usuario lo pide expresamente.
- No incluyas APK, claves ni keystores en el repositorio (`.gitignore` ya los excluye).
- No incluyas codigo ni binarios de Technicolor/Vantiva/Euskaltel.
- No hagas `git push --force` ni cambies la rama por defecto.

## 5. Tareas

1. **Compilar** con la ruta que tengas disponible:
   - GitHub Actions: lanza el workflow `Build APK` (`workflow_dispatch`) y descarga el
     artefacto `DecoTDT-debug-apk`.
   - Local: JDK 17, Android SDK (platform 34, build-tools 34), Gradle 8.7,
     y ejecuta `gradle assembleDebug` en la raiz.
2. Si falla, corrige **solo lo necesario** (version de AGP, SDK, sintaxis). Anota cada
   cambio en el informe. Versiones de partida: AGP 8.5.2, Gradle 8.7, compileSdk 34.
3. Comprueba que `app/build/outputs/apk/debug/app-debug.apk` existe y que
   `aapt dump badging` indica: package `local.decotdt`, minSdk 28, targetSdk 28 y una
   actividad con `LAUNCHER` y `LEANBACK_LAUNCHER`.
4. Entrega el APK al usuario junto con el informe del apartado 7.

## 6. Prueba que ha de hacer el usuario en el deco (incluyela en tu informe)

```
adb connect IP_DEL_DECO:5555
adb install -r app-debug.apk
adb logcat -c
adb shell monkey -p local.decotdt -c android.intent.category.LAUNCHER 1
adb logcat | findstr /i "DtvInputService onTune TvView local.decotdt"
```

Resultados posibles y que hacer:

| Resultado | Significado | Siguiente paso |
|---|---|---|
| Se ve ETB1 | Funciona | Anadir mas canales a `canales.txt` |
| Pantalla negra y mensaje "Senal debil" | Sintonia bien, falta senal o antena | Revisar antena/cable |
| Mensaje "No se pudo conectar con la entrada de TV" | El sistema rechaza la app | Pedir `adb logcat` completo al usuario; considerar lanzar la app de pruebas de Technicolor por intent (`com.technicolor.dtvplayertestapp`) como alternativa |
| Pantalla negra sin mensaje y sin `onTune` en el log | La orden no llega al servicio | Pedir al usuario el log; comprobar que ya escaneo con "TV Channels Setup" |
| `SecurityException` en el log | Hay una comprobacion de permisos que no vimos | Pegar el texto exacto al usuario |

## 7. Informe que debes devolver

- Como compilaste (Actions o local) y la version de herramientas usada.
- Lista de cambios hechos al codigo o a Gradle, con el motivo.
- Ruta del APK y su tamano.
- La salida de `aapt dump badging` (primeras lineas).
- Cualquier advertencia de compilacion relevante.
- Aviso claro de que **no se ha probado en el deco** si no lo has podido probar.
