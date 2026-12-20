# Deco TDT

Reproductor minimo de TDT por antena para el **Deco 4K V2 de Euskaltel**
(Vantiva/Technicolor, ref. UZE4052EKT / DCTI392, Android 9 / API 28).

El deco trae sintonizador DVB-T, pero la app de TV de Euskaltel no lo usa si el
aparato no esta provisionado (error "Error 2. El deco no esta provisionado").
Esta app sintoniza directamente la entrada de TV del sistema
(`com.technicolor.android.dtvinput/.DtvInputService`) con un `TvView` estandar,
igual que hace la app de pruebas de Technicolor (`DtvPlayerTest-App`).

> Estado: **sin probar en el deco**. Ver `MUSE.md` para el plan de pruebas.

## Requisitos previos en el deco

1. Antena conectada al deco.
2. Haber escaneado canales: Ajustes > Aplicaciones > "TV Channels Setup" > escanear.
3. Depuracion USB / ADB activada para instalar el APK.

## Lista de canales

Edita `app/src/main/assets/canales.txt` (una linea por canal: `nombre,id`).
El id es el numero final de la URI que muestra la app de pruebas de Technicolor,
por ejemplo `ETB1` -> `content://android.media.tv/channel/10543`, asi que la linea es:

```
ETB1,10543
```

## Compilar

- **GitHub Actions**: cada push a `main` compila el APK. Se descarga en la pestana
  *Actions* > ultima ejecucion > artefacto `DecoTDT-debug-apk`.
- **Local**: Android Studio (JDK 17) o `gradle assembleDebug` con Gradle 8.7.
  El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar y usar

```
adb connect IP_DEL_DECO:5555
adb install -r app-debug.apk
adb shell monkey -p local.decotdt -c android.intent.category.LAUNCHER 1
```

Mando: flecha arriba/abajo (o canal +/-) cambia de canal, OK abre la lista,
los numeros saltan al canal por posicion en la lista.

## Diagnostico de la primera prueba

La primera version lleva un parche de diagnostico (sin cambiar la sintonia):
cada `tune()` y cada callback de `TvView` se registra en logcat con el tag
`DecoTDT`, y en pantalla se ve el resultado (`Video OK`, el motivo de
`Video no disponible` con su codigo, o el error si `tune()` lanza una
excepcion, p. ej. `SecurityException`). Para recogerlo:

```
adb logcat -c
adb shell monkey -p local.decotdt -c android.intent.category.LAUNCHER 1
adb logcat -s DecoTDT
```

Cuando la sintonia este confirmada, este ruido se retira o se deja opt-in.

## Aviso

Este repositorio no contiene codigo ni binarios de Technicolor/Vantiva ni de Euskaltel.
Solo usa la API publica de Android TV (`TvView`, `TvContract`) para uso personal.
