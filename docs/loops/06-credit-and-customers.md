# Loop 6: fiado y clientes

## Objetivo

Que cualquier negocio fíe con orden, sin cuaderno: saber en segundos cuánto debe cada cliente, desde cuándo y qué se llevó, cobrar en partes por cualquier medio de pago y recordar la deuda por WhatsApp sin costo.

Versión al cerrar este loop: `v0.6.0`.

La investigación está en `docs/notes/credit-research.md`.

## Decisiones del usuario (2026-11-19)

1. **Al anotar un cliente solo se piden sus nombres.** Apellidos, celular, DNI o RUC y nota son opcionales. Así el mostrador no se frena y se piden los datos mínimos que exige la Ley 29733.
   - **Nombres y apellidos van por separado** (pedido del usuario el 2026-11-19, regla `docs/notes/rule-separate-fields.md`): una persona tiene nombres, apellido paterno y apellido materno; una empresa tiene razón social y nombre comercial. El nombre completo se arma solo para mostrarlo.
2. **El límite de fiado por cliente es opcional, y pasarlo pide autorización.** Lo que excede el límite del cliente solo lo puede fiar alguien con permiso de autorizar fiado y dentro del monto de su rol. Un cliente sin límite se trata como límite cero para esta regla.
3. **El fiado no cobra intereses ni recargos.** Fuera del sistema financiero la tasa máxima la fija el BCRP y cobrar de más puede ser usura.
4. **Una venta puede pagarse en parte y fiar el resto.** "Te doy 5 soles y lo demás anótalo" queda en una sola venta.
5. **Los abonos por Yape o Plin pasan por "Pagos por confirmar"** (decidido el 2026-11-19, tras la revisión de seguridad). Si quien cobra no vio el pago en el celular del negocio, el abono baja la deuda pero queda pendiente. Quien ve la caja marca si llegó; si no llegó, explica qué pasó y la deuda vuelve a subir con un movimiento nuevo, sin editar el anterior.

## Reglas de diseño

| Tema | Regla |
|---|---|
| **Función** | Código `CUSTOMER_CREDIT`. Viene activa en bodega, minimarket, ferretería, distribuidora, repuestos y taller. Cualquier negocio puede activarla. El servidor rechaza fiar si el negocio no la tiene |
| **Permiso para fiar** | `CREDIT_AUTHORIZE`, que ya existe. El cajero lo tiene por defecto con S/ 50 por encima del límite de cada cliente |
| **Cuenta del cliente** | Un libro de movimientos que no se edita ni se borra: cada fiado suma y cada abono resta. El saldo siempre es la suma |
| **Abonos** | Se aceptan en cualquier medio de pago y en partes. Nunca por más de lo que se debe. Los abonos pagan primero lo más antiguo, para saber desde cuándo se debe |
| **Caja** | Un abono entra a la caja como "cobro de fiado". El efectivo cobrado suma a lo que debe haber, igual que una venta |
| **Recordatorio** | Botón que abre WhatsApp con el saldo y el detalle listos. Solo si el cliente tiene celular. Sin mensajes automáticos |
| **Ticket** | Muestra lo pagado, lo fiado y el saldo del cliente |
| **Clientes** | Buscar por nombre, celular o documento. Quien vende puede crear un cliente al fiar. Cambiar el límite exige permiso de autorizar fiado |
| **Resumen del día** | Muestra lo fiado y lo cobrado en el día |
| **Datos personales** | Solo se usan para la cuenta del fiado. Nunca para promociones |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Clientes en el servidor | Crear, buscar, ver y editar clientes, con su límite |
| 2 | Fiado en la venta y abonos en el servidor | Venta con pago parcial y fiado, libro del cliente, abonos y cobro en la caja |
| 3 | Pantalla de clientes | Lista con saldos, ficha con movimientos, abonar y recordar por WhatsApp |
| 4 | Fiar desde el mostrador | Elegir o crear el cliente al cobrar, pagar una parte y ticket con saldo |
| 5 | Cierre | Recorrido completo, revisión de seguridad y versión `v0.6.0` |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Fiar a un cliente nuevo pide solo su nombre | Recorrido en navegador |
| Una venta se paga en parte y el resto queda fiado | Prueba del servidor y recorrido en navegador |
| Pasar el límite del cliente exige permiso y respeta el monto del rol | Pruebas por rol |
| Un negocio sin la función no puede fiar | Prueba del servidor |
| El saldo es siempre la suma del libro, y el libro no se edita ni se borra | La base de datos rechaza editar o borrar |
| Un abono nunca supera la deuda | Prueba del servidor |
| Un abono en efectivo suma al efectivo esperado de la caja | Prueba del servidor y recorrido en navegador |
| Un reintento no duplica un fiado ni un abono | Prueba automática |
| El recordatorio abre WhatsApp con el saldo correcto | Recorrido en navegador |
| Un negocio no ve los clientes de otro | Prueba de aislamiento |

## Fuera de este loop

- Plazos de pago con alertas de vencimiento: se agregan si el piloto lo pide.
- Autorización en el momento por otra persona, con su clave: se evalúa con el piloto.
- Precios especiales por cliente y gestión comercial avanzada.
- Mensajes automáticos por WhatsApp, porque tienen costo y exigen consentimiento.
- El límite de clientes con fiado según el plan se aplica con el cobro por función en el Loop 13.

## Revisión de seguridad del cierre

Hecha el 2026-11-19 sobre las rutas nuevas del loop. Cada ruta revisa el negocio, la sucursal y el permiso en el servidor; el libro del fiado no se puede editar ni borrar; los abonos y las ventas fiadas bloquean al cliente para que dos operaciones no pasen el límite juntas; un reintento no duplica un abono.

| Hallazgo | Qué se hizo |
|---|---|
| Un abono con una sucursal inexistente respondía con un error interno | Ahora responde "no encontrado" y no guarda nada |
| Un abono por Yape o Plin bajaba la deuda al instante, sin la confirmación posterior que tienen las ventas | Por decisión del usuario, pasa por "Pagos por confirmar" igual que las ventas (decisión 5) |

## Riesgos abiertos

- No hay cifras públicas de cuánto se fía ni de cuánto se pierde. Se preguntará en las 5 bodegas de Huamanga.
- El uso de datos personales debe validarse con la revisión legal de la Ley 29733.
