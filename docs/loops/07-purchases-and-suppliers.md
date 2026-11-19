# Loop 7: compras y proveedores

## Objetivo

Que cualquier negocio registre lo que compra con orden: a quién, qué llegó, cuánto costó, con qué comprobante y cuánto se le debe al proveedor. Cada compra suma stock y costo, propone el precio de venta y, si se paga del cajón, sale de la caja.

Versión al cerrar este loop: `v0.7.0`.

La investigación está en `docs/notes/purchases-research.md`.

## Decisiones del usuario (2026-11-19)

1. **El comprobante es opcional.** Tipo (factura, boleta, guía o nota de venta), serie y número van por separado. Una compra sin comprobante se puede registrar y queda marcada como "sin comprobante".
2. **Se lleva la deuda con el proveedor.** Una compra puede quedar por pagar con fecha de vencimiento, se paga en partes por cualquier medio y, si se paga con efectivo del cajón, sale de la caja. Se avisa lo que vence pronto.
3. **El precio de venta se sugiere y la persona decide.** Al registrar la compra se ve el margen con el costo nuevo y un precio sugerido. Quien puede cambiar precios lo acepta, lo cambia o lo deja igual. Nunca cambia solo.
4. **El IGV en el costo depende del negocio.** Si el negocio usa crédito fiscal del IGV, el costo va sin IGV; si no, como en el Nuevo RUS, el costo es el total pagado. Viene como "no usa crédito fiscal". Se valida con el contador.

## Reglas de diseño

| Tema | Regla |
|---|---|
| **Proveedor** | Persona (nombres, apellido paterno y materno) o empresa (razón social y nombre comercial), cada dato por separado. Celular, RUC o DNI, días de crédito habituales y nota son opcionales |
| **Compra** | Proveedor, sucursal, fecha, comprobante opcional y líneas con producto, presentación, cantidad y costo. Lotes, vencimientos y series según el producto, igual que la entrada de stock del Loop 4 |
| **Stock** | Cada línea entra al libro de stock como "compra" y suma al costo promedio por lote |
| **Pago** | Al contado (medio de pago) o al crédito (vencimiento). Los pagos posteriores bajan la deuda y nunca la superan |
| **Caja** | Un pago en efectivo marcado "del cajón" sale de la caja: en solo ingresos como gasto, y con caja abierta como retiro |
| **Precio** | Se muestra el margen actual y el nuevo. El precio sugerido mantiene el margen que tenía el producto |
| **Permisos** | Registrar compras: `PURCHASE_REGISTER`. Verlas y ver deudas: `PURCHASE_VIEW`. Cambiar el precio desde la compra: `PRICE_CHANGE`. Los costos solo los ve quien tiene `COST_VIEW` |
| **Historial** | Una compra registrada no se edita ni se borra. Una corrección llega con las devoluciones a proveedor |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Proveedores en el servidor | Crear, buscar, ver y editar proveedores |
| 2 | Compras en el servidor | Compra con comprobante, líneas, stock, costo, pago al contado o al crédito y salida de caja |
| 3 | Deudas con proveedores | Pagos en partes, vencimientos y lo que vence pronto |
| 4 | Pantallas | Proveedores, registrar compra con precio sugerido, y deudas |
| 5 | Cierre | Recorrido completo, revisión de seguridad y versión `v0.7.0` |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Una compra suma stock y costo en el mismo paso | Prueba del servidor y recorrido en navegador |
| Una compra sin comprobante se registra y queda marcada | Prueba del servidor |
| Una compra al crédito queda por pagar con su vencimiento | Prueba del servidor |
| Un pago nunca supera la deuda y un reintento no lo duplica | Prueba automática |
| Pagar del cajón saca el efectivo de la caja | Prueba del servidor y recorrido en navegador |
| El precio solo cambia si alguien con permiso lo acepta | Pruebas por rol |
| El costo respeta el ajuste de crédito fiscal | Prueba automática |
| Las compras y pagos no se editan ni se borran | La base de datos lo rechaza |
| Un negocio no ve los proveedores ni las compras de otro | Prueba de aislamiento |

## Fuera de este loop

- Pedidos al proveedor antes de recibir la mercadería y entregas parciales.
- Devoluciones a proveedor y productos dañados: con las devoluciones del Loop 8.
- Registro de Compras para SUNAT y libros electrónicos.
- Precios negociados y contratos con proveedores.

## Revisión de seguridad del cierre

Hecha el 2026-11-19 sobre las rutas nuevas del loop. Compras y pagos no se editan ni se borran; los reintentos no duplican; sacar efectivo del cajón exige permiso de caja; un precio solo cambia si sigue siendo el que la persona vio.

| Hallazgo | Corrección |
|---|---|
| Un pago revisaba el permiso en la sucursal desde donde se pagaba, no en la de la compra | Ahora también se exige permiso en la sucursal de la compra; si no lo tiene, la compra "no existe" para esa persona |
| El detalle y la lista de deudas no filtraban por sucursal | Un rol limitado a su sucursal solo ve las compras y deudas de esa sucursal |
| Dos tipos de la API de compras se llamaban igual que los de clientes y uno pisaba al otro en el contrato | Se renombraron los de compras |

Queda como decisión consciente: quien puede ver compras ve sus montos, aunque no tenga permiso de ver costos.

## Riesgos abiertos

- El tratamiento del IGV en las compras debe validarlo un contador.
- Los plazos reales de cada distribuidor se preguntarán en las bodegas de Huamanga.
