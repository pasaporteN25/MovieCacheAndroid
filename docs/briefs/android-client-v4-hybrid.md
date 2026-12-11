# Cliente Android v4 — híbrido: la web adentro, piezas nativas de a una

**Fecha:** 2026-12-10. **No reemplaza** `android-client-v3.md`: lo **reordena**. v3 describía
una app nativa y sync-first construida entera antes de servir para algo; v4 arranca con algo
instalable hoy y usa v3 como el **destino** de cada pieza nativa que se vaya sacando.

Las rutas `src/...`, `docs/...` del servidor y su `tareas.md` son del repositorio del
servidor; lo demás, de este.

## La decisión

**Del owner, 2026-12-10:** la app móvil se unifica con lo que ya existe.

1. **Ahora**: una app Android que envuelve la web de la instancia en un `WebView`. La web
   móvil acaba de pasar una auditoría y arreglos de celular ([MW1] del servidor), así que lo
   que se ve en el teléfono ya está pensado para el teléfono.
2. **Después**: se sacan componentes nativos en Kotlin **de a uno**, cada uno reemplazando
   una ruta de la web, empezando por lo que la web no puede hacer.
3. **El plan v3 no se tira**: sus decisiones —Room, WorkManager, ZXing, fusión a tres
   bandas, la matriz de [A5.1], los portes con vectores— son cómo se construye cada pieza
   nativa cuando le toca.

### Por qué así

- **Algo en la mano ya.** v3 ponía la primera pantalla útil después de la sincronización
  probada, el apareamiento y la réplica completa (M1 + M2). Con el shell, el teléfono abre tu
  catálogo el primer día, con todo lo que la web sabe hacer.
- **Una sola interfaz que mantener mientras tanto.** Cada pantalla nativa es una segunda
  implementación de algo que la web ya tiene. Sólo vale la pena cuando la nativa hace algo
  que la web no puede: funcionar sin red, usar la cámara, el sistema de compartir, la háptica.
- **El orden lo sigue mandando el mismo caso**: *guardar una película sin estar frente a la
  computadora ni en casa*. La web no lo resuelve sin red; por eso es la primera pieza nativa.

### Qué cambia respecto de v3

| | v3 (2026-09-07) | v4 (esta) |
| --- | --- | --- |
| Primer entregable | Aparear y ver el catálogo sin conexión (M2) | Shell instalable que abre la web (H0) |
| Interfaz | Toda nativa, Compose | La web; Compose para lo nativo |
| Sesión | Token de dispositivo, nada de cookies | Cookie de la web en el shell; token de dispositivo para lo nativo; unificarlas es tarea del servidor |
| Sin conexión | Todo | Por pieza: primero el alta, después charadas, después el catálogo |
| Sincronización | Antes de cualquier pantalla | Antes de la pieza que la necesita (H4); [A5.2] y [A5.3] siguen, sin apuro |
| Lo que se reusa | — | Todo v3, como destino de cada pieza |

---

## Arquitectura

```
┌──────────────────────── MainActivity (Compose) ────────────────────────┐
│                                                                        │
│  Setup nativo ── dirección + pin ──► preferencias (no son secretos)    │
│                                                                        │
│  Shell                                                                 │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ aviso «Conexión sin cifrar» (sólo http)                          │  │
│  ├──────────────────────────────────────────────────────────────────┤  │
│  │ WebView ── origen de la instancia, y nada más                    │  │
│  │   ShellWebViewClient: otros orígenes → navegador; TLS → SpkiPin  │  │
│  │   Puente (H1): addWebMessageListener, sólo para ese origen       │  │
│  └──────────────────────────────────────────────────────────────────┘  │
│  Pantalla nativa de error / sin conexión, encima del WebView           │
│                                                                        │
│  Pantallas nativas (H2+) ── reemplazan rutas de la web, de a una       │
│      └─ repositorio ── Room + WorkManager ── /api/v1 con token en      │
│                                              Keystore (v3)             │
└────────────────────────────────────────────────────────────────────────┘
```

### 1. El shell (H0, construido)

- **Un solo origen.** El `WebView` sólo navega la instancia (esquema, host y puerto, igual
  que normaliza el servidor su `--public-origin`). Cualquier otro origen —IMDb, Wikipedia,
  FilmAffinity— se abre en el navegador con un `Intent`; `intent:`, `javascript:`, `file:`
  y compañía se descartan. Ninguna otra web ve la sesión.
- **TLS (invariante 5).** Un certificado válido pasa solo. Ante un error, el shell continúa
  **sólo** si el único problema es un emisor no confiable —lo que es un autofirmado—, en el
  origen de la instancia, y la huella SPKI SHA-256 del certificado presentado coincide con
  el pin guardado (`SpkiPin.decide`). Nombre de host equivocado, vencido, fecha inválida, sin
  pin o pin distinto: se cancela y se explica en una pantalla nativa. La derivación del pin
  se prueba contra los vectores del servidor ([X1.1], `contract/`).
- **Sesión.** La de la web, por cookie, en el `CookieManager` del `WebView`: persistente
  (la cookie trae `Max-Age` de 14 días), sin cookies de terceros, y fuera de los backups
  (`allowBackup="false"` hasta Android 11; `dataExtractionRules` desde el 12, que también
  cubre la transferencia entre teléfonos).
- **User-Agent** con el sufijo `MovieInboxAndroid/<versionName>`, para que el servidor sepa
  que es la app (ver "Lo que le falta al servidor").
- **Bordes**: edge-to-edge con el `WebView` dentro de los insets del sistema y del teclado,
  así la barra inferior de la web nunca queda debajo de la de navegación. Como el
  padding es nativo, `env(safe-area-inset-*)` vale 0 en la web y no suma doble.
- **Atrás** recorre el historial del `WebView` (la web usa `pushState`, así que cada vista y
  cada ficha son una entrada); en la raíz, un diálogo ofrece salir o cambiar de instancia.
- **Rotación** sin recrear la actividad (`configChanges`), así no se pierde ni la página ni
  un formulario a medio escribir; tras una muerte del proceso se restaura el historial.
- **Archivos**: el `<input type="file">` de Importaciones abre el selector del sistema.

### 2. El puente (H1)

Un canal web ↔ nativo para lo que la web no puede hacer sola dentro de un `WebView`.

- **Con `WebViewCompat.addWebMessageListener`** (`androidx.webkit`), no con
  `addJavascriptInterface`: el primero se registra con la lista de orígenes permitidos y el
  objeto **sólo existe** en páginas de la instancia; el segundo queda expuesto a cualquier
  página que el `WebView` cargue.
- **La web lo detecta, no lo supone**: `window.movieInboxAndroid` existe sólo dentro de la
  app y declara sus capacidades. En un navegador no existe y la web sigue igual que hoy.
- **Mensajes, no poderes**: `haptic(kind)`, `share({title, url})`, `copy(text)`,
  `save({filename, mime, bytes})`, `openNative(route, params)`. Ninguno devuelve un token
  ni datos de la réplica a la página.
- **La CSP no estorba**: el listener inyecta un objeto, no un `<script>`; con
  `script-src 'self'` y `connect-src 'self'` no hay que tocar nada.

### 3. Pantallas nativas que reemplazan rutas

La web es una SPA: cambiar de vista es `pushState`, no una navegación, así que el shell no
puede interceptarla en `shouldOverrideUrlLoading`. Hay tres puertas, en orden de preferencia:

1. **La web pide la pieza nativa** por el puente (`openNative("add", {q})`) cuando
   `movieInboxAndroid.capabilities` la anuncia. Es lo limpio: la web decide qué ofrece.
2. **Entrada nativa**: atajo del lanzador, compartir hacia la app, una notificación. Abre la
   pantalla nativa directamente.
3. **Último recurso**: `doUpdateVisitedHistory` ve la URL después del `pushState` y puede
   tapar la vista web con la nativa. Sirve para probar, no para quedarse.

Cada pieza nativa habla con `/api/v1` con **token de dispositivo en Android Keystore**, como
dice v3. Nunca con la cookie de la web.

---

## Sesión: cookie de la web y token de dispositivo

**Hoy hay dos credenciales:**

| | Web | API `/api/v1` |
| --- | --- | --- |
| Cómo se obtiene | Usuario y contraseña en `/login` | QR (`POST /api/v1/pair`) o `POST /api/v1/auth/login` |
| Qué es | Cookie `movie_inbox_auth`: `HttpOnly`, `SameSite=strict`, 14 días, `Secure` sólo si el origen es https | Token opaco en `Authorization`, revocable por dispositivo; vence al mes sin sincronizar ([X4]) |
| Dónde vive en el teléfono | `CookieManager` del `WebView` | Android Keystore (invariante 4) |
| Se revoca desde | Cerrar sesión, cambiar la contraseña | "Mis dispositivos" en la web, o al cambiar la contraseña |

**El riesgo:** el mismo teléfono con dos sesiones que viven y mueren por separado. Revocar el
teléfono en "Mis dispositivos" corta las piezas nativas pero deja la web abierta en el shell;
cerrar sesión en la web deja vivas las piezas nativas. Y la persona se loguea dos veces.

**Propuesta, tarea de servidor ([S1] abajo): traspaso de la sesión de dispositivo a la web.**

1. Con el token de dispositivo, el shell pide `POST /api/v1/auth/web-handoff` y recibe un
   **código de un solo uso**, de vida muy corta (un minuto), atado a esa sesión de
   dispositivo.
2. El shell lo canjea **navegando con un POST** (`WebView.postUrl("/auth/device-handoff",
   "code=…")`): el código va en el cuerpo, nunca en la URL ni en un log (invariante 4).
3. El servidor responde con la cookie web y la registra **como hija de la sesión de
   dispositivo**: revocar el teléfono corta las dos; cerrar sesión en la web corta sólo la
   cookie.

Descartadas: mandar `Authorization` desde el `WebView` (`loadUrl` con cabeceras sólo cubre
la navegación principal, no los `fetch` ni los recursos), y pasarle el token a la página por
el puente (lo dejaría al alcance de cualquier script de la web, que es justo lo que el
invariante 4 prohíbe).

**Hasta que exista**, en H0 y en lo que no use la API: la persona se loguea en la web dentro
del shell, como en el navegador.

---

## Roadmap por fases

| Fase | Qué podés hacer con el teléfono | Estado |
| --- | --- | --- |
| **H0 — Shell instalable** | Abrir tu instancia como app, con sesión persistente, pin para tu certificado y aviso en http | Construida el 2026-12-10 |
| **H1 — Integración** | Aparear por QR, una sola sesión, compartir hacia y desde la app, háptica, descargas y copiar | Próxima |
| **H2 — Alta rápida sin conexión** | Guardar una película en el colectivo, sin red | Primera pieza nativa |
| **H3 — Charadas sin conexión** | Jugar con el mismo mazo en varios teléfonos, sin red | |
| **H4 — Catálogo sin conexión** | Explorar, buscar y editar tu estado personal sin red, y sincronizar | |
| **H5 — Lo que viaja** | Imágenes locales, colecciones seguidas, disponibilidad y puntajes; búsqueda con ranking medido | |

**Lo que nunca sale de la web:** Scanner, Curaduría, Importaciones, administración y todo lo
operativo. Un teléfono no tiene tus discos (invariante 2): esas superficies siguen siendo la
web, dentro del shell, y ninguna pieza nativa las guarda.

### H0 — Shell instalable

Hecho; detalle en "Arquitectura", 1. Lo que **no** hace, a propósito:

- **No aparea** ni guarda tokens: no hay ningún token que guardar todavía.
- **No comprueba el pin si el certificado es de una CA pública**: con un certificado válido
  el `WebView` nunca llama a `onReceivedSslError`. El refuerzo es de H1.
- **Descargas y copiar**: la exportación del catálogo arma un `blob:` y lo descarga con
  `<a download>`, que el `WebView` no sabe guardar; y `navigator.clipboard` no existe en un
  contexto no seguro (http), así que "copiar" de Administrar no anda sobre http. Los dos van
  por el puente en H1.

### H1 — Integración

| Tarea | Qué | Del lado del servidor |
| --- | --- | --- |
| [H1.1] Apareamiento por QR | Escanear con ZXing embebido el QR de "Mis dispositivos"; el payload v1 completa dirección y pin solo (reemplaza la carga manual de H0, que queda como alternativa), y `POST /api/v1/pair` deja el token en Keystore. Es [A3.1] más la parte de apareamiento de [A2.1] | Hecho (`334f4fe`, `e9bcaab`, `11dbe0b`) y la pantalla del QR existe. **Exige https**: el servidor se niega a emitir un QR con origen http (`normalize_pairing_origin`), así que la instancia tiene que servirse con `movie-inbox tls init` |
| [H1.2] Una sola sesión | Canjear el token de dispositivo por la cookie web | **Falta**: [S1] |
| [H1.3] Puente | `addWebMessageListener` restringido al origen; capacidades declaradas | La web tiene que usarlo: [S3] |
| [H1.4] Compartir | **Hacia la app**: un enlace o texto compartido desde IMDb, Letterboxd o el navegador abre "Agregar" con esa consulta (la web ya tiene `goToCollectionAddWithQuery`). **Desde la app**: `share()` por el puente | Una entrada estable para "Agregar con consulta": [S4] |
| [H1.5] Háptica | `haptic(kind)` por el puente: confirmar, error, marcar vista | La web la llama: [S3] |
| [H1.6] Descargas y copiar | `save()` con el selector de documentos del sistema; `copy()` al portapapeles | La web usa el puente cuando existe: [S3] |
| [H1.7] Refuerzo del pin con CA pública | Con pin guardado y certificado válido, comparar también `WebView.getCertificate()` al terminar la carga y cortar si no coincide | — |
| [H1.8] Aviso por User-Agent | Hecho en H0 (`MovieInboxAndroid/<versionName>`) | Que el servidor lo use: [S2] |

Se cierra con **v0.1.0** del cliente: la primera que se instala en un teléfono ajeno. Para
eso hacen falta también [A4.1] (CI) y [A4.4] (firma y distribución).

### H2 — Alta rápida sin conexión (primera pieza nativa)

**Por qué primero:** es *el caso que manda* del README, y es lo único de la lista que la web
**no puede** hacer: sin red, la web no carga. Además es la pieza nativa más chica —un
formulario y una cola— y su contrato ya existe.

- **Reemplaza**: "Agregar" de Colección (`/?view=catalog&mode=add`), y se abre también desde
  compartir ([H1.4]) y desde un atajo del lanzador.
- **Contrato**: `POST /api/v1/catalog/drafts` (`f6e36e1`): idempotente por el id del cliente,
  no enriquece al recibir, y una obra que ya tenés vuelve como `review`. Recibos de cada alta
  con [X6] (hecho).
- **Construcción** (v3, [A2.3]): borrador local en Room con id de cliente, que no vence;
  WorkManager lo sube cuando hay red; la lista de pendientes se ve en la app.
- **El aviso de parecido** ("esto se parece a algo que ya tenés") necesita la réplica: sin
  red no hay contra qué comparar hasta H4. En H2, con red, se pregunta a `GET /api/v1/search`;
  sin red, el alta se guarda sin aviso. El aviso sin red llega con H4 y [A3.2].
- **Al servidor le falta**: nada indispensable. Conviene volver a copiar el contrato: la
  copia de `contract/` es de `5cbc34b` y el servidor ya sumó [X2], [X5], [X6], [X7] y [X10]
  ([A4.2]).
- **Invariante 1**: el teléfono avisa, no decide. Igual que en v3.

### H3 — Charadas sin conexión

**Por qué segunda:** se juega lejos de casa —una reunión sin wifi— y es autocontenida: lee el
mazo, no escribe nada, así que no necesita sincronización. Los vectores ya están.

- **Reemplaza**: el diálogo de Charadas de la web (`index.dialogs.html`, `/api/charades/*`).
- **Contrato**: `GET /api/v1/charades` (`5cbc34b`) y `contract/charades-v1-vectors.json`
  ([A3.3], con la trampa del orden por punto de código).
- **Construcción** (v3, [A2.4]): el insumo del mazo se guarda en Room al tener red; el
  generador portado arma el mismo mazo en cada teléfono; temporizador local.
- **Al servidor le falta**: nada.

### H4 — Catálogo sin conexión, edición y sincronización

**Por qué tercera:** es la pieza más grande y la única que escribe sobre obras que ya existen,
así que es la que necesita la fusión de la matriz. Va después de que las dos anteriores
prueben el token, Room y WorkManager en piezas chicas.

- **Reemplaza**: Colección (`/?view=catalog`) y la ficha (`movie=<id>`) para lectura y estado
  personal. Inicio y lo demás siguen web hasta que haga falta.
- **Contrato**: `GET /api/v1/catalog/items` (paginado por clave, [X10]; cursor firmado, [X9]),
  `GET /api/v1/catalog/items/{id}`, `PATCH …/personal` con precondición ([X2]), bajas que
  viajan ([X5]), `GET /api/v1/search`.
- **Construcción** (v3): [A2.1] lectura sin conexión, [A2.2] edición con fusión a tres bandas,
  [A5.2] reglas de fusión como código puro, [A5.3] arnés contra un servidor real, con los 18
  casos de `docs/analisis/matriz-de-sincronizacion-2026-09-14.md` y las respuestas del owner.
  [A3.2] trae el aviso de parecido sin red a H2.
- **Al servidor le falta**: lo de la matriz ya está hecho ([X2]–[X10], [X11]), y los vectores
  de normalización también ([X1.2], `docs/briefs/title-normalization-v1-vectors.json`, falta
  copiarlos a `contract/`). Pendiente: [S5].
- **La convivencia con la web** es lo nuevo respecto de v3: mientras H4 no exista, la persona
  edita en la web dentro del shell, que ya escribe sólo lo que tocó ([X8]). Cuando exista,
  la ficha nativa y la web del mismo teléfono son dos clientes de la misma cuenta, el caso 14
  de la matriz.

### H5 — Lo que viaja

[A2.5] imágenes (miniatura local, portada en segundo plano), [A2.6] colecciones seguidas,
disponibilidad (con su `expires_at` y la atribución a JustWatch) y puntajes públicos, y [A3.4]
búsqueda sin conexión con el ranking medido contra el corpus dorado. Todo con contrato del
servidor ya hecho (`9ff3ccd`, `7f24895`, `417f6d3`).

---

## Lo que le falta al servidor

Numeración provisoria **de este brief**; al pasarlas al tablero del servidor reciben su
número de allá (la serie [X] va por [X14]) y acá se citan con ese.

| | Pedido | Para | Tamaño |
| --- | --- | --- | --- |
| [S1] | **Traspaso de sesión de dispositivo a la web**: `POST /api/v1/auth/web-handoff` (Bearer) emite un código de un solo uso de vida muy corta; `POST /auth/device-handoff` lo canjea por la cookie web, registrada como hija de la sesión de dispositivo (revocar el teléfono corta las dos). Código en el cuerpo, nunca en la URL | [H1.2] | Grande: es seguridad y toca el contrato |
| [S2] | **Reconocer la app por User-Agent** (`MovieInboxAndroid/<versión>`): mostrar la versión en "Mis dispositivos", ocultar lo que no anda dentro de la app hasta que exista el puente, no ofrecer "instalá la app" dentro de la app. **Nunca** para decidir algo de seguridad: el User-Agent se falsifica | [H1.8] | Chico |
| [S3] | **La web usa el puente cuando existe**: detectar `window.movieInboxAndroid` y sus capacidades; háptica en confirmaciones; `share()`; `copy()` en vez de `navigator.clipboard` (que en http no existe); `save()` en vez del `blob:` de la exportación; `openNative()` para las piezas nativas. En el navegador, todo sigue igual | [H1.3], [H1.5], [H1.6], H2+ | Medio; del frente visual |
| [S4] | **Entradas estables de la web**: declarar como contrato las URLs que la app abre —"Agregar con consulta" (`/?view=catalog&mode=add&q=…`), la ficha (`movie=<id>`)— para que un cambio del router no rompa el compartir | [H1.4] | Chico |
| [S5] | **La web sabe que una pieza es nativa**: que la ficha y "Agregar" dejen de ofrecerse dentro de la app cuando la nativa la reemplaza, por [S3] | H2, H4 | Chico, por pieza |
| [S6] | **`<meta name="theme-color">`** con el fondo de la web, para la barra de tareas recientes y los navegadores | H0, cosmético | Chico |

Y una operativa, que no es código: **para aparear ([H1.1]) la instancia tiene que servir
https** (`movie-inbox tls init --ip <ip>`). La instancia de prueba de hoy es http.

---

## Riesgos

| Riesgo | Qué se hace |
| --- | --- |
| **Dos sesiones** (cookie y token) que se revocan por separado | [S1]. Mientras tanto, "Mis dispositivos" no corta la web del shell: documentarlo en la ayuda |
| **http en la red de casa**: la contraseña y la cookie viajan en claro | Aviso permanente en el shell; recomendar `tls init`; para aparear, https obligatorio. Decisión por confirmar, abajo |
| **El `WebView` del sistema** cambia con las actualizaciones de Chrome y difiere entre fabricantes | `minSdk` 26 y Compose ya lo asumen; probar en al menos un teléfono real por versión |
| **El puente como superficie de ataque** | `addWebMessageListener` con origen exacto; mensajes que no devuelven secretos; nada de `addJavascriptInterface` |
| **Dos interfaces para lo mismo** cuando una pieza nativa reemplaza una ruta | Cada pieza nativa se justifica por algo que la web no puede; [S5] saca la versión web dentro de la app |
| **El pin con CA pública** no se comprueba en H0 | [H1.7] |
| **Invariantes 2 y 4 escritos para una app nativa** | Ver "Decisiones por confirmar" |

## Decisiones por confirmar

1. **Texto plano en la red de casa (H0).** El shell permite http en toda la app (la dirección
   la escribe la persona, casi siempre una IP de la red local, y no se puede acotar por
   dominio) y muestra «Conexión sin cifrar: usala sólo en tu red» mientras la instancia sea
   http. La alternativa estricta es exigir https desde H0, que hoy deja afuera la instancia de
   prueba. **Recomendación**: mantener http con el aviso en H0, y exigir https para aparear
   (ya lo exige el servidor).
2. **Invariante 2 dentro del shell.** "Rutas, archivos, bibliotecas, Scanner y curaduría no
   se guardan ni se muestran." Dentro del shell, la web muestra esas superficies a quien
   tenga permiso, igual que en el navegador del teléfono; la app no guarda nada de ellas
   (`Cache-Control: no-store` en todo lo que no es estático). **Redacción aceptada por el owner (2026-12-10)**: *las
   piezas nativas nunca guardan ni muestran la capa operativa; el shell muestra la web tal
   cual, como un navegador, sin guardar nada de ella.*
3. **Invariante 4 y la cookie.** "Tokens sólo en Android Keystore." La cookie de la web es una
   credencial y vive en el almacén de cookies del `WebView`, privado de la app y fuera de los
   backups, pero no en Keystore: el `WebView` no deja elegir dónde guarda sus cookies.
   **Redacción aceptada por el owner (2026-12-10)**: *los tokens de dispositivo, sólo en Android Keystore; la cookie
   de la web, sólo en el almacén del `WebView`, sin copiarla nunca a otro lado.* Con [S1], la
   cookie además muere con el token.
