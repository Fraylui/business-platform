# Loop 22: Traspasos entre sucursales

## Objetivo

Que un negocio con dos o más locales:
- **mueva mercadería de un local a otro sin perderle el rastro**, conservando su costo, sus lotes con su vencimiento y sus series;
- **sepa qué está en camino** y qué llegó de menos;
- **vea el stock de cada local**, también en la cuadrícula de talla y color.

Hoy cada sucursal ya tiene su stock, su caja y sus reportes, pero trasladar exige una salida en un local y una entrada en el otro a mano: se pierden el costo, los lotes y las series, y nadie confirma lo que llegó.

Versión al cerrar: `v0.24.0`. Estudio con fuentes en `docs/notes/transfers-research.md`.

## Decisiones del dueño (2026-11-26)

- **Él eligió que yo decidiera el loop:** "hazlo lo mejor, ya sabes que nosotros damos solución al negocio". Traspasos fue el pedido pendiente del dueño desde el 2026-11-21.
- **Aprobó la propuesta** de traspaso en dos pasos, con documento interno, stock por sucursal y la GRE electrónica en un loop aparte.
- Ya estaba decidido: el traspaso usa un **documento interno de traslado para todos** (control interno) y la **GRE electrónica es un extra pagado**, apagado por defecto (`docs/notes/next-session.md`, punto 7).

## Enfoques considerados

| Enfoque | A favor | En contra |
|---|---|---|
| **1. Dos pasos: enviar y recibir** (elegido) | Lo usan Loyverse, Square y Lightspeed; muestra lo que está en camino; el que recibe confirma y lo que falta queda registrado | Un paso más para el dueño que lleva la mercadería él mismo; se resuelve con "Enviado y recibido" |
| 2. Un solo paso: sale de un local y entra en el otro | Lo más rápido | Nadie confirma lo que llegó; un robo o una pérdida en el camino no se ve |
| 3. Salida y entrada sueltas (lo que se puede hacer hoy) | Ya existe | Pierde el costo, los lotes y las series, y no une las dos partes |

## Qué entra en esta versión

### 0. Sucursales y su cupo (hallazgo al construir, 2026-11-26)

- Hoy un negocio no puede crear una segunda sucursal: nace con "Principal" y no hay pantalla ni ruta para agregar otra. Sin eso no hay traspasos.
- **Ajustes → Sucursales:** el dueño, o quien configura el negocio, ve sus sucursales, agrega una (nombre de hasta 60 letras, sin repetir) y la renombra. No se borran, porque tienen historial.
- **Cupo:**
  - Cada negocio trae **1 sucursal incluida**. Desde `/panel`, el operador fija cuántas tiene contratadas (de 1 a 50) y queda en la auditoría.
  - Al llegar al cupo, agregar otra responde con un mensaje que dice cuántas incluye su plan y que pida más a la plataforma.
  - Sigue el modelo comercial: la capacidad adicional se paga y se configura desde el panel, y el precio se fija con el piloto.
- La sucursal nueva nace con su ubicación de stock y sus ajustes de caja (eso ya lo hace la base). El dueño la ve de inmediato; al personal se le asigna en Equipo, como hoy.

### 1. Para quién aparece

- Para **todos los negocios con dos o más sucursales**. No es un extra pagado: es control interno.
- Con una sola sucursal, la pantalla y el menú no aparecen.
- Permiso nuevo **`STOCK_TRANSFER`**:
  - con alcance por sucursal, se envía desde las sucursales propias y se recibe en las sucursales propias;
  - viene con los roles de **administrador** (todas las sucursales) y **encargado** (su sucursal);
  - el dueño lo tiene siempre, y lo puede dar a un cajero en Equipo.

### 2. Enviar

- Se eligen el local de origen, el de destino (distinto del de origen) y los productos con su cantidad: variante y presentación, como en la caja.
- La nota es opcional: quién lo lleva o en qué vehículo.
- **Al enviar, la mercadería sale del stock del origen** con su costo:
  - los lotes salen primero el que vence antes, como en la venta; un lote vencido no se envía;
  - las series se eligen una por una.
- Ya **no se puede vender en ningún local**: queda **"en camino"**.
- **No se envía más de lo que hay.** A diferencia de la venta, aquí no se permite mandar stock que no está registrado.
- Número correlativo por negocio, **T-000001**, y fecha y hora de envío.

### 3. Recibir

- En el local de destino se ve **"Por recibir"** con lo que viene en camino.
- Quien recibe **cuenta y confirma**, línea por línea:
  - Lo recibido entra al stock del destino con el **mismo costo, los mismos lotes y las mismas series**.
  - **Nunca se recibe más de lo enviado.**
  - Si llega **menos**, se pide un motivo corto (por ejemplo, "se rompió", "faltó"). La diferencia queda como **pérdida del traspaso**, con su costo, y aparece en Pérdidas como las demás.
  - Con series, se marcan las que llegaron; las que no llegaron quedan como pérdida.
- Un traspaso se recibe **una sola vez** y completo.

### 4. Enviado y recibido en un paso

- Si la persona puede enviar desde el origen **y** recibir en el destino, puede elegir **"Enviado y recibido"**. Es el caso del dueño que lleva la mercadería él mismo.
- Hace lo mismo que enviar y recibir todo, en una sola operación, y deja el traspaso en estado recibido.

### 5. Cancelar

- Mientras está en camino, quien envió (o alguien con `STOCK_TRANSFER` en el origen) puede **cancelarlo**.
- La mercadería **vuelve al origen**, con su costo, lotes y series.

### 6. Estados

- **En camino:** se envió y falta recibir.
- **Recibido:** completo.
- **Recibido con diferencia:** llegó menos de lo enviado.
- **Cancelado:** volvió al origen.

### 7. Documento interno de traslado

- Para imprimir en ticket o en A4 y llevar con la mercadería.
- Lleva el número, la fecha, el origen y el destino, la lista de productos con su cantidad (sin costos), quién envió y la nota.
- Dice, exacto: **"Documento interno de traslado. No reemplaza a la guía de remisión."**
- Al recibir con diferencia, el documento muestra lo enviado y lo recibido.

### 8. Stock por sucursal

- En la ficha del producto, un **selector de sucursal** cambia lo que se muestra:
  - "Todas" (como hoy, sumando las sucursales que la persona puede ver) o una sucursal;
  - aplica a las cantidades y a la cuadrícula de talla y color.
- **"En camino"** se muestra aparte, nunca sumado al stock disponible.

### 9. Qué se guarda

- `stock_transfer`: número, origen, destino, estado, nota, quién y cuándo envió, quién y cuándo recibió o canceló.
- `stock_transfer_line`: producto, variante, presentación, cantidad enviada y recibida, y el motivo de la diferencia.
- Movimientos de stock nuevos:
  - `TRANSFER_OUT` al enviar;
  - `TRANSFER_IN` al recibir y al cancelar;
  - `TRANSFER_LOSS` por la diferencia.
- El valor en camino se calcula desde las líneas y los movimientos de salida; nunca queda como saldo de un local.
- Cada traspaso deja un evento en el historial del negocio (`transfer.sent`, `transfer.received`, `transfer.cancelled`), que usan las reglas automáticas y los avisos.

### 10. Pantallas

- **Traspasos**, en el menú Catálogo, solo con dos o más sucursales. Tiene tres partes:
  - "Por recibir" en mis sucursales;
  - "En camino" desde mis sucursales;
  - el historial, con filtro por estado y por sucursal.
- **Nuevo traspaso:** buscador de productos como en la caja, cantidades y nota. Termina en "Enviar" o en "Enviado y recibido".
- **Recibir:** la lista enviada, con la cantidad recibida ya llenada con lo enviado; se corrige solo lo que llegó de menos.
- **Ficha del producto:** el selector de sucursal y "En camino".
- Se siguen `.interface-design/system.md` y las piezas comunes. En el celular cabe sin desplazamiento lateral.

## Fuera de esta versión

- La **GRE electrónica** (extra pagado), que será el siguiente loop sobre esta base.
- La dirección de cada sucursal en el documento: hoy la sucursal solo tiene nombre. Se agrega con la GRE.
- Traspasos sin internet, recibir en partes y pedidos de reposición de un local a otro.
- Mover stock entre ubicaciones dentro de un mismo local.

## Lo que haría fallar este loop aunque funcione

- Que el stock en camino se pueda vender o se cuente dos veces.
- Que un traspaso cambie el costo total del negocio: lo enviado vale lo mismo al llegar; solo la pérdida lo baja.
- Que un lote llegue con otra fecha de vencimiento, o una serie aparezca en dos lugares.
- Que el encargado de un local reciba en un local que no es el suyo.
- Que se pueda recibir dos veces, o cancelar después de recibir.

## Cierre

- Pruebas del dominio, del servidor y del frontend para enviar, recibir, la diferencia, cancelar, lotes, series, costo y permisos.
- Recorrido en navegador `e2e/transfers-journey.mjs`, en computadora y celular.
- `quality.cmd`, revisión de código y de seguridad, y `v0.24.0`.

## Lo que decide quien lo construye

- Los nombres de las tablas, las rutas y los componentes.
- Si el traspaso vive en `inventory` o en un módulo propio. La sugerencia es `inventory`, porque todo lo que mueve es stock.
- Cómo se dibujan las pantallas, siguiendo el sistema de diseño.

## Resultado (2026-11-26)

Las tareas del plan (`docs/loops/22-transfers-plan.md`) están hechas, más una que no estaba prevista: **Sucursales y su cupo**. Hoy no se podía crear una segunda sucursal, y sin eso no hay traspasos. Recorrido `e2e/transfers-journey.mjs`: 15 de 15 pasos, en computadora (1280 px) y celular (390 px), sin errores en consola.

**Decisiones tomadas al construir** (la lista completa está en `docs/loops/22-transfers-decisions.md`):
- **Cupo de sucursales:**
  - Vive en la base de cada negocio. El panel lo cambia por la interfaz pública `team.BranchCapacity`.
  - Cada negocio trae una sucursal incluida.
  - El operador no puede fijar menos sucursales de las que el negocio ya tiene.
- **Salida de stock común:** la salida (primero vence, primero sale; series elegidas) se sacó de la venta a una pieza común, `StockMoves`. La usan la venta, los separados y los traspasos.
- **Lotes y series:** cada línea del traspaso es la operación de sus movimientos. Así, al recibir o cancelar, cada línea recupera exactamente sus lotes y sus series.
- **Lo que no llegó:** primero entra al destino y luego sale como `TRANSFER_LOSS`. Así cada movimiento tiene un local, y la pérdida conserva su lote o su serie.
- **Botones de impresión:** quedaron como una pieza común (`components/ui/print-buttons.tsx`) para la proforma y el traslado.

**Revisión de seguridad** (la hice yo; no hubo un revisor aparte):
- **Recibir en una sucursal ajena por su id:** 403. **Ver un traspaso de sucursales ajenas:** 404.
- **Recibir dos veces:** `TRANSFER_CLOSED`, gracias a `FOR UPDATE` y al estado. **Cancelar después de recibir:** también `TRANSFER_CLOSED`.
- **Enviar más de lo que hay:** `INSUFFICIENT_STOCK`. Un lote vencido no sale.
- **Costo:** el costo total del negocio no cambia al recibir completo; los costos solo se muestran a quien tiene `COST_VIEW`.
- **Cupo:** solo lo cambia un operador del panel. Dos altas de sucursal a la vez no pasan el cupo, porque se bloquea la fila del cupo.

**Pendientes menores:**
- **Costo de la pérdida:** lo que no llegó de un producto sin lote ni serie se valora al costo promedio del destino. Si el destino ya tenía stock a otro costo, no coincide con el costo con que salió del origen.
- **Lista de traspasos:** corta en 100 antes de filtrar por sucursal.
- **GRE electrónica** (extra pagado) y dirección de cada sucursal: el siguiente loop sobre esta base.
