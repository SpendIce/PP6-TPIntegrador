# Complementos del acortador — Chrome y Firefox

Entrega del issue #8: un complemento para Chrome y otro para Firefox que, con
una acción (clic sobre el ícono), toman la URL de la pestaña activa, la envían
al mismo `POST /api/links` que usa la web y muestran el enlace acortado, su
vencimiento, el aviso de reutilización y un QR descargable como PNG.

No se publican en tiendas: la instalación es manual y la dirección de la API
es configurable para la demo en red local.

## Estructura

```text
extensiones/
├── compartido/            Fuente de verdad del código propio y la UI.
│   ├── api.js             Cliente del contrato POST /api/links (UMD, testeable).
│   └── popup.html/.css/.js UI del popup y pegado con las APIs del navegador.
├── chrome/                Paquete listo para cargar (Manifest V3).
├── firefox/               Paquete listo para cargar (Manifest V2).
├── tests/                 Pruebas con `node --test`, sin dependencias npm.
├── sincronizar.sh         Genera chrome/ y firefox/ desde sus fuentes.
└── package.json           Solo declara el script de test; no hay dependencias.
```

Cada paquete además recibe el stack QR de la web (`src/main/resources/static/`):
`qr-code.js` (encoder PNG propio, `QrPng.encode`), `vendor/qrcode.js`
(qrcode-generator 1.4.4, Kazuhiko Arase, MIT) y su archivo de licencia. Hay
un solo vendor y un solo encoder QR→PNG para todo el proyecto.

También recibe el tema de la web: `tema.css` (tokens del kit neutral de
Rune, de Anomaly: colores OKLCH, elevación, botones y campos; sigue el modo
claro u oscuro del sistema) y `fonts/` con Inter e IBM Plex Mono en WOFF2,
ambas bajo la SIL Open Font License, cuyos textos viajan junto a las
fuentes. El popup solo agrega su composición en `popup.css`.

`./sincronizar.sh` copia desde `compartido/` y desde `static/` hacia
`chrome/` y `firefox/`, que solo agregan su `manifest.json`. Los tests
verifican que las copias sean idénticas a las fuentes, byte a byte.

## Instalación manual

### Chrome (Manifest V3)

1. Abrí `chrome://extensions`.
2. Activá el **Modo de desarrollador** (interruptor arriba a la derecha).
3. Clic en **Cargar extensión sin empaquetar** (Load unpacked) y elegí el
   directorio `extensiones/chrome/`.
4. Debe aparecer la tarjeta «Acortador de enlaces (demo LAN)». Opcional:
   fijá el ícono con la chincheta del menú de extensiones.
5. Verificación rápida: con el servicio levantado, abrí cualquier página
   `http://` o `https://` y hacé clic en el ícono del complemento.

### Firefox (Manifest V2)

1. Abrí `about:debugging`.
2. En el menú lateral elegí **Este Firefox** (This Firefox).
3. Clic en **Cargar complemento temporal** (Load Temporary Add-on) y elegí
   el archivo `extensiones/firefox/manifest.json`.
4. El complemento aparece en la barra de herramientas; el recorrido de uso
   es el mismo que en Chrome.

> **Consecuencia honesta:** la instalación manual en Firefox es temporal y el
> complemento se desinstala al reiniciar el navegador. Para una instalación
> permanente haría falta firmar el complemento (AMO) o usar una edición que
> admita desactivar la firma (Developer Edition/Nightly con
> `xpinstall.signatures.required=false`), ambas fuera del alcance acordado:
> la demo usa carga temporal.

#### ¿Por qué MV2 en Firefox y MV3 en Chrome?

Los dos manifiestos son lo único que cambia entre paquetes. En Firefox MV3,
los `host_permissions` se tratan como permisos de **otorgamiento en tiempo
de ejecución**: el navegador puede dejar la solicitud a la API bloqueada
hasta que el usuario la habilite, un fallo silencioso justo en el camino de
la demo. En MV2 los patrones de host dentro de `permissions` se otorgan al
instalar, que es el comportamiento necesario para una instalación manual
confiable. Mozilla mantiene el soporte de MV2 para carga manual; si en una
etapa posterior se retira, migrar el manifiesto a MV3 no toca el resto del
código (el popup ya usa la API de promesas compartida `browser`/`chrome`).

## Configuración de la dirección de la API

- En el popup, sección **Dirección de la API**: escribir el origen del
  servicio y **Guardar**. Se persiste en `storage.local` del navegador.
- Valor por defecto: `http://localhost:8080` (dejar el campo vacío lo
  restaura).
- Se acepta `192.168.1.50:8080` sin esquema (se asume `http://`). Se
  rechazan esquemas que no sean `http`/`https` y direcciones con
  credenciales.
- Para la demo con celular: levantar el servicio con la IP de red local
  (`PUBLIC_BASE_URL=http://192.168.x.y:8080`, ver README raíz) y configurar
  esa misma dirección en cada complemento. El `shortUrl` y el QR siempre
  salen de la respuesta de la API, no de esta configuración.

## Uso

1. En una pestaña `http(s)://` cualquiera, clic en el ícono del complemento.
2. El popup solicita la creación inmediatamente (esa es la acción única) y
   muestra: destino, enlace acortado clicable, hora local de vencimiento,
   aviso de reutilización y el QR.
3. **Descargar QR como PNG** guarda `qr-<alias>.png` en Descargas. El QR
   codifica el `shortUrl` de la respuesta.
4. **Acortar de nuevo** / **Reintentar** repiten la solicitud. Coherente con
   el contrato, cada reintento puede crear una asignación nueva; el popup no
   promete idempotencia ni conserva el resultado anterior al cerrarse.

### Sesión y enlaces personales (issue #27)

El popup reutiliza la sesión web del mismo navegador: consulta
`GET /api/sesion` con `credentials: 'include'` y manda el token de
`GET /api/csrf` en `X-XSRF-TOKEN` en cada POST (decisión del ADR 0007,
medida en [`docs/evidencia-cookies-extensiones.md`](../docs/evidencia-cookies-extensiones.md)).

- **Sin sesión** (o si `/api/sesion` falla): flujo de la etapa 1, con acorte
  inmediato, más el botón **Iniciar sesión con Google**, que abre
  `/oauth2/authorization/google` en una pestaña. Al volver, reabrí el popup.
- **Con sesión**: muestra el email y el namespace, y no acorta al abrir.
  El campo **Alias personalizado** es opcional: vacío crea un enlace acortado
  como en la etapa 1; con alias envía `aliasPersonalizado` y crea el enlace
  personal `/{namespace}/{alias}`.
- **Sin namespace elegido**: el popup avisa que se elige en la web y
  deshabilita el alias. Elegir o cambiar el namespace solo se hace en la web.
- **Cerrar sesión**: `POST /api/logout` con CSRF; el popup queda sin sesión
  y vuelve al flujo de la etapa 1.

Errores del contrato que muestra el popup con código y mensaje:
`ALIAS_TAKEN` y `NAMESPACE_NOT_CHOSEN` (409), `ALIAS_INVALID` (400),
`NOT_AUTHENTICATED` (401, sesión vencida) y `CSRF_TOKEN_INVALID` (403).

### Errores visibles

Un fallo nunca se muestra como éxito. La sección de error muestra el código
y el mensaje:

- `NETWORK_ERROR`: no se pudo conectar con la API configurada.
- `REQUEST_TIMEOUT`: la API no respondió en 10 segundos.
- `TAB_NOT_SHORTENABLE`: la pestaña activa no es `http(s)://`
  (`chrome://`, `about:`, `file://`, etc.); no se llama a la API.
- `CONFIG_INVALID`: la dirección configurada no es válida.
- `INVALID_RESPONSE`: la API respondió algo fuera del contrato.
- `HTTP_<estado>`: respuesta inesperada sin cuerpo de error.
- Los rechazos `400` muestran `error` y `message` del contrato
  (`MALFORMED_DESTINATION`, `OWN_ORIGIN`, etc.).

## Decisiones técnicas

- **Sin cambios en el backend (CORS).** Con permiso de host, las páginas de
  la extensión (popup) hacen `fetch` cross-origin sin exigir CORS al
  servidor; se verificó que el backend no tiene configuración CORS porque no
  la necesita para estos clientes. Si se quitaran los permisos de host haría
  falta agregar CORS en el backend, y ni siquiera eso alcanzaría de forma
  limpia: el origen `moz-extension://<uuid>` es aleatorio por instalación.
- **Permisos mínimos justificados:** `activeTab` para leer la URL de la
  pestaña al invocar la acción (no `tabs`), `storage` para persistir la
  configuración, `downloads` para guardar el PNG, y host `http(s)://*/*`
  porque la dirección de la API la define el usuario y no es enumerable.
- **QR sin red ni canvas, un solo stack con la web:** los complementos
  reutilizan `static/vendor/qrcode.js` (qrcode-generator 1.4.4, MIT; la
  licencia viaja dentro de cada paquete) y `static/qr-code.js`
  (`QrPng.encode`, PNG propio en escala de grises con zlib de bloques
  almacenados). La demo es LAN: no hay CDN ni dependencia de la web. Un
  `blob:` URL alimenta el `<img>` del popup y `downloads.download` (camino
  más probado que `data:` para descargas).
- **Módulos UMD sin build:** `api.js` y los archivos QR se cargan con
  `<script>` en el popup (globales `LinkApi`, `qrcode`, `QrPng`) y con
  `require` en los tests. `popup.js` usa `browser`/`chrome` con promesas,
  API común a ambos navegadores.
- **Sin íconos propios:** los paquetes usan el ícono genérico del navegador;
  no afecta el recorrido de la demo.

## Pruebas automatizadas

```bash
cd extensiones
node --test          # también: npm test
```

Cero dependencias (Node >= 20, verificado con Node 26); la última ejecución
dio 61 pruebas aprobadas:

- `tests/api.test.js`: normalización de la dirección de API, construcción
  del `GET /api/csrf` y del POST con cookie y encabezado `X-XSRF-TOKEN`,
  parseo de 201/400/estados inesperados, `CSRF_UNAVAILABLE` cuando la API
  no entrega token, errores de red y timeout con `fetch` inyectado, formato
  de vencimiento.
- `tests/contrato.test.js`: integración con un servidor `node:http` que
  responde como la API y `fetch` real: valida método, ruta, headers y body.
- `tests/qr.test.mjs`: carga las copias de `vendor/qrcode.js` y
  `qr-code.js` tal como quedan dentro de cada paquete y decodifica el PNG
  generado con las bibliotecas independientes vendorizadas para pruebas
  (`src/test/js/vendor/`: UPNG + jsQR), verificando que codifica el
  `shortUrl` exacto. Además, `zbarimg` decodificó el PNG durante el
  desarrollo. La corrección detallada del encoder queda en
  `src/test/js/qr-code.test.mjs` (issue #7).
- `tests/manifiestos.test.js` y `tests/sincronizacion.test.js`: permisos y
  archivos referenciados de cada paquete (incluida la licencia del vendor
  QR), e igualdad byte a byte entre los paquetes y sus fuentes
  (`compartido/` para el código propio, `static/` para el stack QR).
- `tests/popup-estatico.test.js`: cableado estático popup.html ↔ popup.js
  (ids, orden de scripts, APIs del navegador usadas).

- `tests/popup-sesion.test.js`: ejecuta `popup.js` con `node:vm` y un DOM,
  `storage` y `LinkApi` simulados (sin navegador): cambio de API (con y sin
  sesión, con acorte anónimo inmediato), cierre de sesión en vuelo,
  creación pendiente al cambiar de API y creaciones concurrentes (solo la
  última renderiza).

El pegado real con `tabs`/`storage`/`downloads` y la interacción visual se
verifican con el procedimiento manual siguiente.

El tramo que `node --test` no puede cubrir —que el navegador guarde la cookie
`XSRF-TOKEN` de un `fetch` cross-origin y la reenvíe en el POST— se verifica a
mano en Chrome y Firefox con [`docs/verificacion-cookies-extensiones.md`](../docs/verificacion-cookies-extensiones.md)
(issue #26), antes de dar por cerrado el login de las extensiones.

## Verificación manual (procedimiento, ambos navegadores)

1. Levantar el servicio: `docker compose up -d` y `./gradlew bootRun`
   (sin Docker: `./gradlew hsqldbServer` y `./gradlew bootRun -Phsqldb`).
2. Instalar el complemento según las instrucciones de arriba.
3. Configurar la dirección de la API si el servicio no está en el default.
4. En una pestaña `https://` abierta, clic en el ícono: deben verse el
   enlace corto, el vencimiento, el aviso de reutilización y el QR.
5. Visitar el `shortUrl` en otra pestaña: debe redirigir (HTTP 302) al
   destino original.
6. Clic en **Descargar QR como PNG**: abrir el archivo de Descargas y
   decodificarlo con un celular o `zbarimg`: contiene el `shortUrl`.
7. Errores esperados: sobre `chrome://`/`about:` aparece
   `TAB_NOT_SHORTENABLE`; con el servicio apagado, `NETWORK_ERROR`;
   intentando acortar el propio servicio, `OWN_ORIGIN` desde la API.
8. Repetir la acción crea otra asignación independiente (comportamiento del
   contrato, no un defecto del cliente).

## Limitaciones conocidas

- La instalación en Firefox es temporal (se pierde al reiniciar el
  navegador); la persistencia de la configuración dura lo que dure la sesión
  del complemento temporal.
- Sin sesión, abrir el popup solicita una creación (la «acción única» de la
  especificación); con sesión espera el alias y la acción explícita; no hay resultado persistente entre aperturas.
- Los permisos de host son amplios (`http(s)://*/*`) a propósito, porque la
  API es configurable; no hay acceso a contenido de páginas más allá de la
  lectura de la URL de la pestaña invocada.
- El timeout de 10 segundos de las solicitudes usa `AbortSignal.timeout`,
  disponible desde Chrome 103 y Firefox 100. En navegadores anteriores la
  solicitud simplemente no tiene timeout: degrada sin romperse (la
  `REQUEST_TIMEOUT` no se produciría y una API colgada dejaría el popup
  esperando).

## Sesión de la web en el popup (issues #26 y #27)

La comprobación de #26 (cookie de sesión y CSRF desde el popup en Chrome y
Firefox) está en
[`docs/evidencia-cookies-extensiones.md`](../docs/evidencia-cookies-extensiones.md);
el recorrido manual, en
[`docs/verificacion-cookies-extensiones.md`](../docs/verificacion-cookies-extensiones.md).
La evidencia de #27 está en
[`docs/evidencia-extensiones-login.md`](../docs/evidencia-extensiones-login.md).
