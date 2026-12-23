# Zonevra para Android

La app de [Zonevra](https://www.zonevra.com) para Android: tu música con controles en la notificación,
la pantalla bloqueada y los audífonos.

**Requiere Android 8.0 (Oreo) o más.**

## Descargar

Descarga **Zonevra.apk** desde la [última versión](https://github.com/HyuoxDev/zonevra-android/releases/latest)
o desde [zonevra.com/descargar](https://www.zonevra.com/descargar) y ábrelo en tu teléfono.
La primera vez Android pide permitir "instalar apps desconocidas" desde tu navegador o tu administrador de archivos.

## Qué trae

- **Música en segundo plano** con notificación (portada, anterior, play/pausa, siguiente), controles en la
  **pantalla bloqueada**, en los **audífonos Bluetooth** y en el **reloj**.
- **Avisos** de mensajes, invitaciones y lanzamientos aunque la app esté cerrada (Android los revisa cada 15 minutos o más).
- **Atrás** vuelve a la página anterior; en la primera, la app queda sonando de fondo (como Spotify).
- **Enlaces de zonevra.com** se abren directo en la app.
- **Compartir a Zonevra**: comparte un enlace de YouTube, Spotify, Apple Music, SoundCloud o Bandcamp desde otra
  app y Zonevra lo busca.
- **Pantalla de inicio** con el logo, ícono adaptable y monocromático (Android 13+).

La app abre zonevra.com: todo lo que cambia en la web aparece al instante, sin actualizar la app.

## Para desarrolladores

Hecha con [Capacitor](https://capacitorjs.com) 9 (Android 8.0+, Java 21). Se compila en GitHub Actions.

- `capacitor.config.json`: la web que abre (`server.url`).
- `android/app/src/main/java/com/zonevra/app/`: lo nativo (`MainActivity`, `PlaybackService` para la notificación
  y `ZonevraMediaPlugin`, el puente con la web: `window.Capacitor.Plugins.ZonevraMedia`).

### Primera vez: la llave de firma

Cada versión va firmada con la misma llave. Créala **una sola vez** en tu PC:

```
npm install
npm run llave
```

Se crea la carpeta `llave/` con `LEEME.txt`: ahí dice qué copiar a los secretos de GitHub
(`ANDROID_KEYSTORE_BASE64` y `ANDROID_KEYSTORE_PASSWORD`) y a Vercel (`ANDROID_CERT_SHA256`).
**Guarda esa carpeta en un lugar seguro**: si se pierde, no podrás actualizar la app (habría que desinstalarla).

### Publicar una versión

Sube el número en `package.json` (`"version"`), luego:

```
git add -A; git commit -m "Android 1.0.1"; git push; git tag v1.0.1; git push origin v1.0.1
```

GitHub Actions compila, firma y publica `Zonevra.apk` en Releases.
