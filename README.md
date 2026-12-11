# movieIndexAndroid

Cliente Android de **Movie Inbox**, el gestor self-hosted de catálogo audiovisual. Kotlin y
Jetpack Compose.

**Estado, 2026-12-10:** la app es un **shell que abre la web de tu instancia** (fase H0):
cargás la dirección —y, si usás un certificado propio, su pin SPKI— y la web queda como
app, con la sesión guardada. Por decisión del owner de ese día, primero se unifica con la web
que ya existe —que acaba de pasar una auditoría de celular— y después se sacan pantallas
nativas de a una, empezando por el alta sin conexión. Plan en
[`docs/briefs/android-client-v4-hybrid.md`](docs/briefs/android-client-v4-hybrid.md); lo que
viene, en [`tareas.md`](tareas.md), y el orden, en [`docs/roadmap.md`](docs/roadmap.md).

## Qué hace hoy

- Abre tu instancia de Movie Inbox a pantalla completa, con la sesión de la web guardada.
- Si la instancia usa HTTPS con certificado autofirmado, la acepta **sólo** si su huella SPKI
  coincide con el pin que cargaste (lo imprime `movie-inbox tls init`). Si es http, muestra
  «Conexión sin cifrar: usala sólo en tu red».
- Los enlaces a otros sitios (IMDb, Wikipedia…) se abren en el navegador.
- Sin red, una pantalla propia con Reintentar.

## Adónde va

Pieza por pieza, una aplicación que **funciona sola** y se **sincroniza con tu instancia** de
Movie Inbox cuando vos lo pedís (el plan v3, que ahora es el destino de cada pieza nativa):

- Se **aparea una vez**, escaneando un QR desde la web, con una cuenta que ya existe en la
  instancia.
- Desde ahí tenés **tu catálogo en el teléfono**: explorarlo, buscar, marcar vistas,
  puntuar y escribir reviews, sin red.
- Podés **dar de alta películas** en cualquier lado. Es el caso que manda: *guardar una
  película sin estar frente a la computadora ni en casa*. Viajan al servidor en la próxima
  sincronización y pasan por la misma revisión que cualquier importación.
- **Charadas** con el mismo mazo en varios teléfonos, sin red.

La sincronización la inicia una persona. Lo que borrás en un lado se borra en el otro, pero
una obra que simplemente falta **nunca borra nada**. Cuando los dos lados cambiaron lo mismo
de forma distinta, se resuelve solo: gana el puntaje más alto, se conservan las dos reviews y
"vista" gana con la fecha más reciente. Sólo un borrado contra una edición **lo decide la
persona**.

## Cómo se relaciona con el servidor

Son dos repositorios a propósito, por una decisión del 2026-08-17: toolchain, CI y ciclo de
versiones distintos para dos cosas que sólo se hablan por HTTP.

- **El servidor** vive al lado, en `../tengo-una-lista-de-peliculas-en` (GitHub:
  `pasaporteN25/MovieCache`). Ahí están la API de dispositivo `/api/v1/`, el apareamiento y
  las decisiones de arquitectura que rigen este cliente (ADR-0003 y ADR-0005).
- **Este repositorio** consume esa API. Lo que necesita saber de ella —el contrato OpenAPI y
  los vectores del generador de charadas— está copiado en [`contract/`](contract/), con el
  commit del servidor del que salió. Por qué una copia y no una referencia, en
  [`contract/README.md`](contract/README.md).

## Compilar

Requiere Android Studio, que trae el JDK y el SDK. Para abrirlo: *File → Open* y elegir esta
carpeta.

Desde una terminal, con el JDK de Android Studio:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

En Linux (`gradlew` puede no tener el bit de ejecución):

```bash
export JAVA_HOME=/ruta/a/android-studio/jbr
bash ./gradlew --no-daemon assembleDebug testDebugUnitTest lintDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. Para instalarlo:
`adb install -r app-debug.apk` con el teléfono conectado por cable (o por Wi-Fi con
`adb pair` y `adb connect`), o pasando el archivo al teléfono y abriéndolo, con "instalar
apps desconocidas" permitido para la app con que lo abras. Qué hacer si falla la descarga
de dependencias, en [`docs/briefs/android-setup.md`](docs/briefs/android-setup.md).

## Documentación

| Archivo | Qué es |
| --- | --- |
| [`tareas.md`](tareas.md) | Tablero: backlog, en curso y hecho |
| [`docs/roadmap.md`](docs/roadmap.md) | Hitos, orden y decisiones que rigen |
| [`docs/analisis/lo-que-viene-del-servidor-2026-09-13.md`](docs/analisis/lo-que-viene-del-servidor-2026-09-13.md) | Qué se reimplementa del servidor, qué se consume y qué no se trae |
| [`docs/analisis/matriz-de-sincronizacion-2026-09-14.md`](docs/analisis/matriz-de-sincronizacion-2026-09-14.md) | Qué pasa en cada caso de sincronización, qué hace hoy el servidor y qué hay que cambiar |
| [`docs/briefs/android-client-v4-hybrid.md`](docs/briefs/android-client-v4-hybrid.md) | Plan vigente: shell `WebView` y piezas nativas de a una |
| [`docs/briefs/android-client-v3.md`](docs/briefs/android-client-v3.md) | Plan nativo y sync-first: destino de cada pieza nativa |
| [`contract/`](contract/) | Contrato de la API y vectores, copiados del servidor |
| [`CLAUDE.md`](CLAUDE.md) | Reglas del repositorio para agentes |

## Licencia

GPL-3.0, la misma que el servidor. Ver [`LICENSE`](LICENSE).
