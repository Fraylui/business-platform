# Loop 8: devoluciones, cambios, anulaciones y separados

## Objetivo

Corregir una venta sin editarla nunca: deshacer un error del día, devolver productos con su dinero y su stock, cambiar un producto por otro, y apartar productos con un adelanto hasta que el cliente los recoja.

Versión al cerrar este loop: `v0.8.0`.

La investigación está en `docs/notes/returns-research.md`.

## Decisiones del usuario (2026-11-19)

1. **El dinero se devuelve como se pagó.** Efectivo sale del cajón; Yape, Plin, transferencia o tarjeta se registran como devueltos por ese medio; lo fiado baja la deuda del cliente. Si el cliente lo pide, se elige otro medio.
2. **Por cada producto devuelto se elige su destino:** "vuelve al estante" (suma al stock con su costo, y el lote o la serie regresan) o "está dañado" (queda como merma y no se vuelve a vender).
3. **Anular es solo para el mismo día.** Anular deshace toda la venta, sin preguntas. Después solo se devuelve, producto por producto y con motivo. Ambos piden el permiso de anular y devolver, y respetan el monto del rol.
4. **Los separados reservan el producto.** Lo separado no se vende a otro. Se registran abonos hasta completar y entonces se entrega. Tiene fecha límite; si se cancela, el adelanto se devuelve por defecto. Del cliente se piden solo sus nombres.

## Reglas de diseño

| Tema | Regla |
|---|---|
| **Historial** | La venta original nunca cambia. Una anulación o una devolución es un registro nuevo que apunta a la venta |
| **Cantidades** | Nunca se devuelve más de lo vendido, sumando todas las devoluciones de esa venta |
| **Dinero** | Lo devuelto sale por el medio elegido. El efectivo del cajón exige caja abierta cuando la sucursal trabaja con caja, y nunca más de lo que hay |
| **Fiado** | Si la venta tuvo parte fiada, la devolución primero baja la deuda del cliente y después devuelve dinero |
| **Stock** | "Vuelve al estante" es una entrada de stock por devolución con el costo de la venta; "dañado" deja constancia sin sumar stock |
| **Productos varios** | No tocan el stock al devolverse, porque nunca lo tocaron |
| **Cambios** | Un cambio es una devolución seguida de una venta nueva. La pantalla los encadena y el ticket de la venta nueva menciona la devolución |
| **Permisos** | `SALES_VOID` para anular y devolver, dentro del límite `VOID_CENTS` del rol. El dueño no tiene tope |
| **Separados** | Cliente con sus nombres, productos reservados en la sucursal, abonos por cualquier medio que entran a la caja, fecha límite, entrega cuando está pagado y cancelación con devolución del adelanto |

## Diseño de los separados (entrega 3)

| Tema | Cómo funciona |
|---|---|
| **Reserva** | Al separar, el stock sale del estante como movimiento "separado", con los mismos lotes y series. Otro cliente no lo puede comprar. Si el negocio permite vender sin stock registrado, una venta puede pasar ese límite como cualquier otra y queda "por regularizar" |
| **Qué se separa** | Solo productos registrados. No se separan servicios, productos varios ni medicamentos con receta |
| **Precio** | Se fija al separar, con los mismos permisos de descuento que una venta |
| **Adelanto** | Obligatorio y mayor que cero. Cada abono entra a la caja por su medio, como un cobro, y nunca pasa lo que falta pagar |
| **Fecha límite** | Desde hoy y dentro de un año. Vencido, se marca en la lista; no se cancela solo |
| **Entrega** | Solo cuando está pagado completo. El stock separado vuelve y sale como venta normal, al precio acordado. La caja no se toca otra vez porque el dinero ya entró |
| **Cancelación** | Pide el permiso de anular y respeta el monto del rol. El stock vuelve al estante con su costo. Por defecto se devuelve todo lo pagado por el medio con que más se pagó; se puede devolver menos, y el efectivo nunca sale si no hay en caja |
| **Quién** | Separar, abonar y entregar: quien vende en la sucursal. Cancelar: quien puede anular |
| **Historial** | Separado, productos, abonos y cierre son registros que no se editan ni se borran |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Anulaciones y devoluciones en el servidor | Anular el mismo día, devolver por producto, dinero, deuda y stock |
| 2 | Pantalla de devoluciones | Desde Ventas: anular, devolver y cambiar |
| 3 | Separados en el servidor | Reserva de stock, abonos, entrega y cancelación |
| 4 | Pantalla de separados | Separar desde el mostrador, ver los separados, abonar y entregar |
| 5 | Cierre | Recorrido completo, revisión de seguridad y versión `v0.8.0` |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Una venta anulada devuelve todo su stock y su dinero, solo el mismo día | Prueba del servidor |
| Nunca se devuelve más de lo vendido | Prueba automática |
| El efectivo devuelto sale de la caja y nunca más de lo que hay | Prueba del servidor |
| Lo fiado devuelto baja la deuda del cliente | Prueba del servidor |
| Lo dañado no vuelve al estante | Prueba del servidor |
| Anular y devolver respetan el permiso y el monto del rol | Pruebas por rol |
| Lo separado no se puede vender a otro | Prueba del servidor y recorrido en navegador |
| Un separado cancelado libera el stock y devuelve el adelanto | Prueba del servidor |
| Nada de esto edita ni borra registros anteriores | La base de datos lo rechaza |
| Un reintento no duplica una devolución, un abono ni una entrega | Prueba automática |

## Fuera de este loop

- Saldos a favor o vales de compra.
- Devoluciones a proveedor: se evalúan con el piloto.
- Notas de crédito electrónicas: llegan con la facturación electrónica.

## Revisión de seguridad del cierre

Hecha el 2026-11-19 sobre las rutas nuevas del loop. Ninguna anulación, devolución, separado, abono ni cierre se edita o se borra; los reintentos no duplican; cada acción revisa el permiso en la sucursal de la venta o del separado; los montos y cantidades se recalculan en el servidor y nunca pasan lo vendido o lo pagado.

| Hallazgo | Corrección |
|---|---|
| Una venta con Yape o Plin "por confirmar" se podía anular devolviendo un dinero que quizá nunca llegó | El dinero se devuelve solo cuando el pago está confirmado en Caja; si se marcó como no recibido, no se devuelve dinero. Lo fiado sigue bajando la deuda |
| La caja restaba las devoluciones y los pagos a proveedores del efectivo esperado sin mostrarlos | El desglose de la caja ahora los muestra |
| Al leer una venta con devoluciones se abrían consultas una dentro de otra y se agotaban las conexiones | Se leen por pasos, una consulta a la vez |

Quedan como decisiones conscientes:

- Los abonos de un separado por Yape o Plin se registran como recibidos, sin pasar por "pagos por confirmar". Si se quiere el mismo control que en ventas y fiado, se agrega en un loop posterior.
- Si el negocio permite vender sin stock registrado, una venta puede pasar el stock que queda aunque haya productos separados; queda "por regularizar" como cualquier otra.
- Dos devoluciones en efectivo al mismo tiempo en una sucursal sin caja por persona revisan el efectivo disponible por separado. Es poco probable en una tienda pequeña; se vigila en el piloto.

## Riesgos abiertos

- Qué hacer con el adelanto de un separado que nadie recoge debe validarlo un abogado.
- El tratamiento del ticket de control interno en devoluciones se valida con el contador.
