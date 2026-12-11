# CLAUDE.md

Cliente Android de Movie Inbox: Kotlin + Jetpack Compose, un solo módulo `:app` por ahora.
El servidor es otro repositorio, al lado: `../tengo-una-lista-de-peliculas-en`.

Antes de trabajar, leé `tareas.md`, `docs/roadmap.md` y el plan vigente,
`docs/briefs/android-client-v4-hybrid.md` (shell `WebView` y piezas nativas de a una, desde
el 2026-12-10), con `docs/briefs/android-client-v3.md` como destino de cada pieza nativa. No
son documentación decorativa.

## Comandos

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug
```

`JAVA_HOME` hace falta porque el `java` del `PATH` de la máquina de trabajo es 1.8. Si una
descarga de dependencias falla con un error de SSL, es la inspección de HTTPS del antivirus:
ver `docs/briefs/android-setup.md`.

## Invariantes

Si una tarea parece exigir romper alguna, parar y preguntar en vez de decidir solo.

1. **El teléfono nunca decide identidad.** Puede avisar que un alta se parece a algo que ya
   está; la decisión la toma el servidor, con revisión humana.
2. **Nunca la capa operativa.** Las pantallas nativas nunca guardan ni muestran rutas,
   archivos, bibliotecas, Scanner ni curaduría: un teléfono no tiene tus discos.
   `en_catalogo` se lee, no se afirma. La web dentro del shell se muestra tal cual, como en
   un navegador, y la app no guarda nada de ella. Redacción del owner del 2026-12-10.
3. **La sincronización la inicia una persona, y un borrado viaja sólo como registro
   explícito.** Que una obra falte de un lado nunca borra nada del otro. Conflictos por
   campo, con fusión a tres bandas contra la base. La base de un campo sólo avanza con un
   valor que confirmó el servidor, en la misma transacción que la réplica local, y nunca con
   un valor supuesto. Redacción del owner del 2026-09-14; la anterior perdía datos (caso 8 de
   `docs/analisis/matriz-de-sincronizacion-2026-09-14.md`).
4. **Secretos.** Tokens de dispositivo sólo en Android Keystore; la cookie de la web sólo en
   el almacén del `WebView`, sin copiarla nunca a otro lado. Ninguna credencial en
   preferencias sin cifrar, logs, URI, portapapeles ni backups (`allowBackup` sigue en
   `false`). Redacción del owner del 2026-12-10; con [S1] la cookie muere con el token.
5. **TLS.** Certificado válido, o un trust anchor construido desde la huella SPKI que trae el
   QR. Nunca un trust manager permisivo ni sin verificación de hostname.
6. **El contrato manda.** `contract/` es la copia fijada de lo que el servidor promete: no se
   edita a mano. Si el servidor cambia, se vuelve a copiar a propósito y se anota el commit
   de origen.
7. **Lo que tiene que coincidir con el servidor se prueba contra sus vectores**, no contra
   una reinterpretación propia.

## Tablero

`tareas.md` sigue las reglas del tablero del servidor: al cerrar una tarea se mueve a
`Hecho` con fecha y commit, no se borra. Lo que este cliente le pide al servidor se anota en
el tablero del servidor y acá se cita con su número de allá.

El cliente lo escribe Claude, por decisión del owner del 2026-09-07.
