# Deco TDT

Reproductor minimo de TDT por antena para el **Deco 4K V2 de Euskaltel**
(Vantiva/Technicolor, ref. UZE4052EKT / DCTI392, Android 9 / API 28).

El deco trae sintonizador DVB-T, pero la app de TV de Euskaltel no lo usa si el
aparato no esta provisionado (error "Error 2. El deco no esta provisionado").
Esta app sintoniza directamente la entrada de TV del sistema
(`com.technicolor.android.dtvinput/.DtvInputService`) con un `TvView` estandar,
igual que hace la app de pruebas de Technicolor (`DtvPlayerTest-App`).

> Estado: **probado en el deco el 2026-12-20**: una app normal si puede
> sintonizar la entrada `dtvinput` sin provisionar. Lista de 40 canales de
> TV (sin radios) cosechada de la app de pruebas; ETB1=10920, ETB2=10918.

## Requisitos previos en el deco

1. Antena conectada al deco.
2. Haber escaneado canales: Ajustes > Aplicaciones > "TV Channels Setup" > escanear.
3. Depuracion USB / ADB activada para instalar el APK.

## Lista de canales

Edita `app/src/main/assets/canales.txt` (una linea por canal: `nombre,id`).
El id es el numero final de la URI que muestra la app de pruebas de Technicolor,
por ejemplo `ETB1` -> `content://android.media.tv/channel/10920`, asi que la linea es:

```
ETB1,10920
```

Si se reescanea el deco, los ids pueden cambiar y habra que recosecharlos.

## Compilar

- **GitHub Actions**: cada push a `main` compila el APK. Se descarga en la pestana
  *Actions* > ultima ejecucion > artefacto `DecoTDT-apk`.
- **Firma fija**: si existen los secretos `DECO_KEYSTORE_BASE64`,
  `DECO_KEYSTORE_PASSWORD`, `DECO_KEY_ALIAS` y `DECO_KEY_PASSWORD`, el APK
  sale firmado siempre con la misma clave y actualiza encima del instalado.
  Sin secretos, sale el debug con firma efimera de cada runner y hay que
  desinstalar antes de instalar. El keystore se genera en tu PC con
  `tools/generar-keystore.ps1` y nunca entra en el repositorio.
- **Local**: Android Studio (JDK 17) o `gradle assembleDebug` con Gradle 8.7.
  El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar y usar

```
adb connect IP_DEL_DECO:5555
adb install -r app-debug.apk
adb shell monkey -p local.decotdt -c android.intent.category.LAUNCHER 1
```

Mando: flecha arriba/abajo (o canal +/-) cambia de canal, OK abre la lista
con el canal actual marcado y los favoritos con estrella, los numeros
saltan al canal por posicion, flecha izquierda (o tecla de canal anterior)
vuelve al canal anterior y atras cancela un numero a medias. Tecla amarilla
o menu marca/desmarca el canal actual como favorito; tecla azul alterna el
modo solo favoritos (tambien desde la lista); tecla verde o de subtitulos
recorre las pistas de subtitulos y la roja o de audio las de audio,
recordando el idioma elegido. Al arrancar vuelve al ultimo canal
(guardado por id, no por posicion).

## Diagnostico

Cada `tune()` y cada callback de `TvView` se registra en logcat con el tag
`DecoTDT`. En pantalla solo se ve el nombre del canal al cambiar y un aviso
si pasados unos segundos sigue sin haber video (senal debil, sin video con
su motivo, o el error si `tune()` lanza una excepcion). Para recogerlo:

```
adb logcat -c
adb shell monkey -p local.decotdt -c android.intent.category.LAUNCHER 1
adb logcat -s DecoTDT
```


## Aviso

Este repositorio no contiene codigo ni binarios de Technicolor/Vantiva ni de Euskaltel.
Solo usa la API publica de Android TV (`TvView`, `TvContract`) para uso personal.
