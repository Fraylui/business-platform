# Loop 11: venta sin internet

## Objetivo

Que un corte de internet, o una caída del servidor, no detenga la venta. El mostrador sigue cobrando, guarda cada venta en el equipo y la sube sola cuando vuelve la conexión, sin perderla ni duplicarla.

Versión al cerrar este loop: `v0.11.0`.

La investigación está en `docs/notes/offline-research.md`. Lo pidió la decisión de arquitectura `docs/decisions/0005-architecture-combination.md` ("venta sin internet"), y el Loop 5 lo dejó para este loop.

## Propuesta (2026-11-20)

El usuario no respondió todavía sobre el modo de contingencia. Se construye así, porque ya figura en la arquitectura aprobada y el competidor directo lo tiene; cada regla que cambia por negocio queda como ajuste.

## Cómo se debe sentir

- El cajero casi no nota el corte: busca, agrega y cobra igual. Una franja tranquila arriba dice "Sin internet: tus ventas se guardan en este equipo".
- Al volver la conexión, un contador baja hasta cero: "Subiendo 3 ventas…" y luego "Todo subido".
- Nunca se pierde una venta y nunca se cobra dos veces.

## Qué funciona sin internet

| Funciona | No funciona, y la pantalla lo dice |
|---|---|
| Buscar y escanear productos del último catálogo guardado | Crear o editar productos |
| Cobrar en efectivo, Yape o Plin (quedan por confirmar), tarjeta en el POS del banco | Fiado (el límite necesita el saldo actual) |
| Imprimir o compartir el ticket con número provisional | Devoluciones, anulaciones, separados y órdenes |
| Ver las ventas guardadas en el equipo y su estado | Caja, reportes, compras y ajustes |

## Reglas

| Tema | Regla |
|---|---|
| **Hora** | La venta guarda la hora real del equipo. El servidor la acepta si no es futura ni tiene más de 7 días; si no, la marca para revisar |
| **Una sola vez** | Cada venta lleva su clave única desde el equipo; reintentar nunca duplica |
| **Precio** | Vale el precio que el cajero vio. Si cambió en el servidor, la venta se registra igual y queda marcada |
| **Stock** | Se descuenta al subir. Si no alcanzaba, se registra igual (la mercadería ya salió) y salta el aviso de poco stock |
| **Medicamentos controlados** | Siguen bloqueados: el catálogo guardado trae la marca |
| **Caja** | La venta va a la caja que estaba abierta en ese equipo; si ya se cerró, entra a la lista por regularizar |
| **Número de ticket** | Provisional en el equipo (por ejemplo `SN-4F2A-0003`); el definitivo se asigna al subir y se muestra en Ventas |
| **Tope** | Lo que no se sube en 72 horas se muestra en rojo con un aviso; nunca se borra solo |
| **Seguridad** | Solo vende sin internet quien ya ingresó en ese equipo y tiene permiso de vender; al salir de la cuenta, se exige subir antes o confirmar que se pierden |
| **Ajuste del negocio** | Vender sin internet: activado por defecto; el dueño puede apagarlo |

## Entregas

| # | Entrega | Contenido |
|---|---|---|
| 1 | Servidor | La venta acepta su hora de origen, registra el precio visto y marca lo que hay que revisar; pruebas de hora, duplicado, stock y caja cerrada |
| 2 | Aplicación guardada | El service worker guarda las pantallas del mostrador para abrirlas sin conexión |
| 3 | Catálogo y cola en el equipo | Catálogo para vender en IndexedDB, cola de ventas, almacenamiento persistente |
| 4 | Mostrador sin internet | Franja de estado, cobro sin conexión, ticket provisional, lista de ventas guardadas y subida automática |
| 5 | Ajuste y cierre | Ajuste del negocio, recorrido en navegador sin red, `quality.cmd`, revisión de código y de seguridad |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Se vende con la red cortada y la venta llega una sola vez al volver | Recorrido en navegador con la red apagada |
| Reintentar la subida no duplica ventas | Prueba del servidor |
| La hora registrada es la de la venta, no la de la subida | Prueba del servidor |
| Un medicamento controlado no se vende ni sin internet | Recorrido |
| `quality.cmd` en verde y revisiones hechas | `quality.cmd` |

## Fuera de este loop

- Sincronizar en segundo plano con el sistema cerrado (iPhone no lo permite).
- Fiado, devoluciones y caja sin internet.
- Varias cajas sin internet al mismo tiempo con stock compartido en vivo.

## Riesgos abiertos

- En iPhone los datos guardados pueden borrarse si no se abre el sistema por días: por eso se sube apenas vuelve la conexión y se avisa lo pendiente.
- Probar con una conexión real inestable en Huamanga.

## Estado al 2026-11-20

Hecho, en la rama `loop-11-offline-sale`:

- **Servidor:** la venta acepta su origen sin internet (referencia del ticket y hora real). Se registra una sola vez, por su clave o por su referencia. No se acepta una fecha futura ni una venta con más de 7 días.
- **Precio:** se acepta el que vio el cajero solo si el producto lo tuvo de verdad, dentro de una ventana limitada por la hora del servidor. La venta queda marcada "precio anterior".
- **Stock:** la venta entra aunque falte; la mercadería ya salió.
- **Pagos:** Yape y Plin quedan por confirmar; el fiado necesita internet.
- **Caja:** el dinero de otro día, o sin caja abierta, queda por regularizar.
- **Catálogo:** hay una ruta que entrega el catálogo completo de la sucursal (hasta 5 000 productos) para guardarlo en el equipo.
- **Mostrador:** guarda el catálogo por persona y busca en él sin conexión. Cobra con un ticket provisional (`SN-XXXXXXXX-0001`) que se imprime y comparte, y sube solo al volver la conexión, únicamente con la sesión de quien vendió. La franja arriba dice el estado; "Ver" lista lo guardado y lo rechazado.
- **Service worker:** guarda las pantallas y los archivos del sitio (no las respuestas de la API), así que el mostrador abre sin conexión.
- **Ajuste en Caja:** "Seguir vendiendo si se va el internet", activado por defecto.
- **Ventas:** marca las ventas que llegaron sin internet y las de precio anterior.
- **Pruebas:** 13 del servidor y un recorrido que corta la red de verdad (8 comprobaciones).

Revisión de código hecha y corregida. En la revisión de seguridad quedó un riesgo aceptado: un cajero puede declarar "sin internet" para vender a un precio de la semana pasada o sin caja abierta. No se puede impedir del todo, porque el servidor no puede comprobar la conexión del equipo; queda acotado a 7 días y siempre visible para el dueño en Ventas.

Pendiente menor:

- El stock que muestra el mostrador sin internet no descuenta lo vendido hasta que vuelve la conexión.
- Un catálogo de más de 5 000 productos se guarda incompleto sin avisar.
- Las ventas rechazadas quedan en el equipo con su motivo; falta un botón para quitarlas cuando el dueño ya las registró a mano.
