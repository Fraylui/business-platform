# Loop 15: base de plataforma

## Objetivo

Pasar de un sistema de gestión (nivel 1) a una plataforma: que el negocio **conecte, adapte, automatice e integre** sin programar y sin que una actualización rompa nada. Es la base de los niveles 2 a 5 de la visión.

Pedido por el dueño el 2026-11-20 ("moderniza todo"; "no un simple sistema web"). El estudio que lo sustenta está en `docs/notes/platform-benchmark.md`.

Versión al cerrar este loop: `v0.15.0`. Se hace después de boutiques (Loop 14), como se acordó el 2026-11-20.

## Las cuatro piezas

| # | Pieza | Qué resuelve | Referente que superamos |
|---|---|---|---|
| 1 | **Eventos del negocio** | Todo lo importante (venta, devolución, stock bajo, caja cerrada, fiado vencido…) queda como un evento confiable, guardado en la misma transacción (bandeja de salida) y procesado una sola vez | ServiceNow, eventos de Salesforce |
| 2 | **Reglas automáticas** | "Cuando pase esto, si se cumple aquello, haz esto otro", armadas por el dueño con plantillas por rubro, con historial legible de cada ejecución | Shopify Flow, Salesforce Flow |
| 3 | **Campos propios** | Cada negocio agrega datos a productos y clientes (texto, número, fecha, lista, sí o no) que aparecen en formularios, tablas, filtros e importación | Objetos y campos de Salesforce, Odoo Studio |
| 4 | **API pública y webhooks** | Llaves por negocio con permisos acotados y webhooks firmados con reintentos, para conectar contabilidad, tienda en línea o lo que el negocio use | Shopify, Stripe |

Además, en el frontend:

- **Tiempo real:** las pantallas se actualizan solas cuando ocurre un evento, por ejemplo una venta en otra caja o un aviso nuevo, sin recargar.
- **Configuración en un solo lugar:** Ajustes reúne funciones, campos propios, reglas, conexiones y apariencia.

## Reglas de diseño

- **Seguro por defecto:** una regla no puede borrar ni mover dinero. Sus acciones son avisar, crear una tarea pendiente, etiquetar o llamar a un webhook. Tiene tope de ejecuciones y se apaga sola si falla repetidamente.
- **Nunca se rompe al actualizar:** campos y reglas se guardan como configuración versionada y validada por el sistema, nunca como código del cliente.
- **Explicable:** cada ejecución dice qué evento la disparó, qué condición se cumplió y qué hizo.
- **Aislado:** eventos, reglas, campos y llaves viven en la base de cada negocio.
- **Medible:** tiempo de procesamiento de eventos, fallas de webhooks y ejecuciones por regla quedan visibles.

## Entregas

| # | Entrega | Contenido |
|---|---|---|
| 1 | Eventos | Tabla de eventos en la misma transacción, procesador con reintentos, primeros eventos (venta, devolución, stock bajo, caja) |
| 2 | Reglas | Modelo, motor, plantillas por rubro, historial, pantalla para armarlas en lenguaje simple |
| 3 | Campos propios | Definición por negocio, validación en el servidor, formularios, tablas, filtros e importación |
| 4 | API y webhooks | Llaves con alcance, webhooks firmados (HMAC) con reintentos, documentación pública |
| 5 | Tiempo real | Canal de eventos al navegador (SSE) para ventas, avisos y caja |
| 6 | Cierre | Pruebas, recorridos, `quality.cmd`, revisión de código y de seguridad |

## Fuera de este loop

- Configurar el negocio con palabras usando inteligencia artificial. Necesita las piezas 2 y 3 primero; va en el loop siguiente a esta base.
- Tienda de aplicaciones de terceros.
- Predicciones (reposición, demanda).

## Diseño de la entrega 1: eventos

Escrito el 2026-11-21, antes de programar.

- **Dónde viven:** tabla `business_event` en la base de cada negocio, nunca en la central. Columnas: `id` (uuidv7), `type` (por ejemplo `sale.completed`), `occurred_at`, `subject_type` y `subject_id`, `payload` (jsonb pequeño, sin datos personales de más), `actor_id`, `branch_id`.
- **Misma transacción:** el evento se escribe con el mismo `JdbcTemplate` y dentro de la misma transacción que el cambio. Si la venta se deshace, el evento también. Nunca se publica algo que no pasó.
- **Entrega a los consumidores:** cada consumidor (reglas, webhooks, tiempo real) guarda hasta qué evento leyó (`event_cursor`: consumidor y último id). Así una falla de webhooks no detiene las reglas, y cada uno procesa cada evento una sola vez por consumidor (al menos una vez, con id para descartar repetidos).
- **Despertar sin encuesta costosa:** al confirmar la transacción se avisa en memoria que ese negocio tiene eventos. Un barrido cada 5 minutos atiende solo a los negocios con pools abiertos, por si un aviso se perdió en un reinicio. Los negocios quietos no se despiertan.
- **Reintentos:** un consumidor que falla deja su cursor donde estaba y reintenta con espera creciente (1 min, 5, 30, 2 h). Tras 10 fallas seguidas se marca en pausa y avisa al dueño.
- **Limpieza:** los eventos se guardan 90 días; el reporte y la auditoría no dependen de ellos.
- **Primeros eventos:** `sale.completed`, `sale.voided`, `return.recorded`, `stock.low`, `cash.closed`.
- **Medible:** el atraso de cada consumidor (eventos pendientes y antigüedad del más viejo) se ve en el panel interno.
- **Pruebas:** evento escrito y deshecho con la venta, cursor que avanza una vez, reintento tras falla, aislamiento entre negocios.

## Diseño de la entrega 2: reglas automáticas

Escrito el 2026-11-21, antes de programar.

- **Forma:** "Cuando pase *esto*, si se cumple *aquello*, avísame". Una regla tiene un nombre, un disparador (un tipo de evento), hasta 3 condiciones y una acción.
- **Disparadores de la primera versión:** venta hecha, venta anulada, devolución y caja cerrada.
- **Condiciones:** sobre datos del evento que el sistema conoce y nombra en palabras simples (monto, medio de pago, diferencia de caja, venta sin internet), con comparaciones mayor, menor, igual o distinto. Lista cerrada por disparador: nada de fórmulas libres.
- **Acción de la primera versión:** avisar. El aviso queda en una bandeja dentro de Avisos y llega como notificación a los dueños con notificaciones activas. Las acciones de webhook llegan con la entrega 4.
- **Seguro por defecto:** no hay acciones que borren, cobren ni muevan dinero. Cada regla tiene un tope de 50 avisos por día; si lo pasa, deja de avisar ese día y lo anota.
- **Explicable:** cada ejecución guarda qué evento la disparó, si se cumplieron las condiciones y qué hizo. Una ejecución por regla y evento (no se repite si el evento llega dos veces).
- **Plantillas por rubro:** "Avísame si la caja cierra con diferencia", "Avísame de cada venta mayor a S/ 500", "Avísame de cada anulación" y "Avísame cuando se venda sin internet".
- **Permiso:** crear y cambiar reglas es del dueño o de quien configura el negocio (`BUSINESS_CONFIGURE`).

## Diseño de la entrega 3: campos propios

Escrito el 2026-11-21, antes de programar.

- **Qué es:** el negocio agrega datos que el sistema no trae, por ejemplo "Temporada" en una boutique, "Laboratorio" en una botica o "Cumpleaños" de un cliente.
- **Dónde:** productos y clientes. Hasta 20 campos por cada uno.
- **Tipos:** texto corto, número, fecha, lista de opciones y sí o no. Cada campo puede ser obligatorio.
- **Módulo aparte:** las definiciones y los valores viven en su propio módulo (`fields`), con sus propias tablas y rutas. Los formularios de producto y cliente no cambian por dentro: la ficha muestra y edita los datos propios en su sección.
- **Validación en el servidor:** un valor que no corresponde a su tipo, una opción que no está en la lista o un obligatorio vacío se rechazan con un mensaje claro.
- **Borrar un campo** lo archiva: los valores guardados no se pierden y vuelve si se restaura.
- **Después, en esta misma entrega o la siguiente:** mostrarlos como columnas y filtros en las tablas, y en la importación desde Excel.
- **Permiso:** definir campos es de quien configura el negocio; llenar valores, de quien puede editar el producto o el cliente.

## Diseño de la entrega 4a: webhooks

Escrito el 2026-11-21, antes de programar. Las llaves de la API pública van en la entrega 4b.

- **Qué es:** el negocio da una dirección `https://` de otro sistema y elige qué eventos le interesan. Cada vez que pasa uno, el sistema le envía un aviso con el tipo, la fecha, el registro y los montos del evento.
- **Hasta 5 direcciones por negocio.** Solo el dueño o quien configura el negocio las agrega.
- **Firmado:** cada envío lleva `Darrev-Signature: t=<segundos>,v1=<HMAC-SHA256 del secreto sobre "t.cuerpo">`, además de `Darrev-Event-Id` y `Darrev-Event-Type`. El secreto se muestra una sola vez al crear la dirección y se guarda cifrado (AES-256-GCM, atado al negocio y a la dirección).
- **Sin acceso a la red interna (SSRF):** solo `https`, puerto 443, sin usuario ni clave en la dirección, sin redirecciones y sin direcciones IP privadas, locales, de enlace local, multidifusión ni CGNAT. El nombre se resuelve y se revisa justo antes de cada envío.
- **Tiempo límite:** 3 s para conectar y 5 s para responder. Cuenta como entregado cualquier respuesta 2xx.
- **Reintentos independientes:** una dirección caída no frena a las demás ni a las reglas. Cada envío fallido se reintenta a los 1, 5, 30 minutos, 2, 6 y 12 horas; después queda como no entregado y se ve en la lista.
- **Historial:** las últimas 50 entregas con su resultado y código de respuesta. Nunca se guarda el cuerpo de la respuesta.

## Pendientes conocidos al 2026-11-21

- **Llaves de la API pública** (entrega 4b): se hacen en `v0.16.0`, ver su diseño abajo.
- **Campos propios** como columnas, filtros e importación desde Excel: aún no.
- **Armador libre de reglas:** por ahora solo plantillas.
- **Riesgo residual de webhooks:** entre la revisión del nombre y la conexión, el nombre podría cambiar de dirección (DNS rebinding). Se mitiga revisando justo antes de cada envío; fijar la IP resuelta queda para producción.
- **Tiempo real con varias instancias del servidor:** hoy cada instancia avisa solo a sus pantallas; con más de una hará falta un canal compartido.
- **Limpieza:** los eventos se borran a los 90 días; el historial de reglas y de webhooks todavía no tiene límite de antigüedad.

## Diseño de la entrega 4b: llaves de la API pública

Escrito el 2026-11-21, antes de programar. Va como `v0.16.0`.

- **Qué es:** el dueño crea una llave para que otro sistema lea datos del negocio sin usar la contraseña de nadie.
- **Formato:** `dk_<prefijo de 8>_<secreto de 43>`. Se muestra una sola vez. Se guarda solo el prefijo y el SHA-256 de la llave entera, en la base central, porque hay que saber de qué negocio es antes de abrir su base. La comparación es de tiempo constante.
- **Alcances de la primera versión, solo lectura:** `PRODUCTS_READ` (productos, precios y stock, sin costos) y `SALES_READ` (sucursales y ventas por día). Nada de escritura todavía.
- **Uso:** cabecera `Authorization: Bearer dk_…` sobre rutas propias `/api/public/v1/…`, separadas de las del navegador: sin cookies, sin CSRF, sin sesión.
- **Límites:** 120 peticiones por minuto por llave y hasta 10 llaves activas por negocio. Se anota la última vez que se usó cada llave.
- **Revocar** es inmediato y no se deshace. Una llave de un negocio suspendido o archivado no entra.
- **Permiso:** crear, ver y revocar llaves es del dueño o de quien configura el negocio.
