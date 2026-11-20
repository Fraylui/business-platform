# Loop 10: reportes y avisos

## Objetivo

Que el dueño entienda su negocio en un vistazo (cuánto vende, cuánto gana, qué se mueve y qué no) y que el sistema le avise a tiempo lo que necesita atención, sin tener que buscarlo.

Versión al cerrar este loop: `v0.10.0`.

La investigación está en `docs/notes/reports-research.md`.

## Decisión del usuario (2026-11-19)

**Los avisos llegan al celular y dentro del sistema, gratis.** Notificación en el celular (web push) y una campana dentro del sistema. En iPhone el negocio agrega la aplicación a su pantalla de inicio para recibirlas. El WhatsApp automático queda como extra pagado para más adelante.

## Cómo se debe sentir

- Sirve desde el primer día: los avisos vienen activados con valores sensatos y cada negocio los cambia si quiere.
- El reporte responde preguntas del dueño, no muestra tablas por mostrar: "¿cuánto vendí?", "¿cuánto gané?", "¿qué se vende más?", "¿qué no se mueve?", "¿quién me debe?".
- Cada aviso dice qué pasa y lleva directo a resolverlo.
- Pocas cifras grandes, gráficos simples, todo legible en celular.

## Reportes

| Reporte | Qué responde | Permiso |
|---|---|---|
| **Resumen del período** | Vendido, ventas, ticket promedio, devoluciones, ganancia estimada y por medio de pago, comparado con el período anterior | Ver reportes; la ganancia pide ver costos |
| **Ventas por día y por hora** | Qué días y horas se vende más | Ver reportes |
| **Lo más vendido** | Los productos que más dejan, por cantidad y por monto | Ver reportes |
| **Lo que no se mueve** | Productos con stock que no se venden hace tiempo y cuánto dinero tienen parado | Ver reportes y costos |
| **Por persona** | Cuánto vendió cada persona del equipo | Ver reportes |
| **Exportar** | Cada reporte se descarga en un archivo que abre Excel, para el contador | Exportar datos |

Los períodos son hoy, semana, mes o fechas elegidas, en hora de Lima. Respetan la sucursal del rol.

## Avisos

| Aviso | Cuándo | Ajuste del negocio | Valor inicial |
|---|---|---|---|
| **Poco stock** | Un producto llegó a su mínimo | Activado o no | Activado |
| **Por vencer** | Un lote vence pronto | Días de anticipación (ya existe en Productos) | 30 días |
| **Fiado atrasado** | Un cliente debe hace más de N días | Días | 30 días |
| **Pagos por confirmar** | Hay Yape o Plin sin confirmar del día | Activado o no | Activado |
| **Deudas con proveedores** | Una compra vence pronto | Días de anticipación | 3 días |
| **Separados vencidos** | Pasó la fecha límite sin recoger | Activado o no | Activado |
| **Órdenes atrasadas** | Pasó la fecha de entrega prometida | Activado o no | Activado |
| **Límite del Nuevo RUS** | Las ventas o compras del mes se acercan al tope de la categoría | Activado o no y categoría | Desactivado hasta que el negocio elija su categoría |
| **Resumen del día** | Al cierre, cuánto se vendió, ganó y qué quedó pendiente | Hora | 21:00 |

Cada persona recibe solo los avisos de lo que su rol puede ver y de sus sucursales, y puede silenciar los que no quiera.

## Reglas de diseño

| Tema | Regla |
|---|---|
| **Cálculo** | Los reportes leen los registros que ya existen; no se guarda una segunda verdad. Si un reporte se vuelve lento, se agregan tablas resumen |
| **Avisos** | Se calculan al momento para la campana. Las notificaciones al celular salen una vez por aviso nuevo y nunca se repiten el mismo día |
| **Nuevo RUS** | Los topes se guardan como datos actualizables y el aviso dice "según lo registrado en el sistema" |
| **Privacidad** | Un aviso al celular no muestra montos ni nombres de clientes: solo invita a abrir el sistema |
| **Suscripción** | Cada celular se suscribe con permiso de la persona y se puede quitar; si el servicio de notificaciones la rechaza, se borra |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Reportes en el servidor | Resumen, por día y hora, lo más vendido, lo que no se mueve, por persona y archivo para Excel |
| 2 | Pantalla de reportes | Cifras grandes, comparación con el período anterior y gráficos simples |
| 3 | Avisos en el servidor | Cálculo de avisos, ajustes del negocio, silencios por persona, notificaciones al celular y resumen del día |
| 4 | Pantalla de avisos | Campana, lista que lleva a resolver, ajustes y activar avisos en este celular |
| 5 | Cierre | Recorridos, revisión de seguridad y versión `v0.10.0` |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Los reportes cuadran con las ventas, devoluciones y la caja | Prueba del servidor |
| La ganancia solo la ve quien puede ver costos | Pruebas por rol |
| Cada persona ve reportes y avisos solo de sus sucursales | Pruebas por rol |
| Un aviso no se envía dos veces el mismo día | Prueba del servidor |
| El archivo exportado abre en Excel con tildes y montos correctos | Prueba automática |

## Fuera de este loop

- WhatsApp automático: extra pagado cuando haya demanda.
- Correo diario.
- Reportes avanzados por plan: se definen con el panel interno y las suscripciones (Loop 13).

## Riesgos abiertos

- Los montos del Nuevo RUS los confirma el contador de cada negocio.
- En iPhone, las notificaciones dependen de que el negocio agregue la aplicación a su pantalla de inicio: el arranque rápido (Loop 12) debe enseñarlo.

## Estado al 2026-11-20

- Pantalla de avisos terminada en `/avisos`, dentro del rediseño: lista que lleva a resolver, notificaciones en este celular (service worker en `frontend/public/sw.js` y manifiesto para agregarlo a la pantalla de inicio), silencios por persona y reglas del negocio.
- La campana enlaza a la pantalla, y "Avisos" está en el menú, dentro de Análisis.
- Recorrido `alerts-journey.mjs`: 9 comprobaciones.
- Falta probar las notificaciones en un celular real con las llaves VAPID configuradas.
