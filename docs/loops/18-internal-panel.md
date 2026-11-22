# Loop 18: Panel interno

## Objetivo

Que el dueño de la plataforma administre a sus clientes sin programar:
- ver todos los negocios y en qué estado está cada uno;
- registrar lo que pagan;
- activar o quitar extras pagados, como la facturación electrónica;
- suspender a quien no paga y reactivarlo, sin borrar sus datos.

Hoy los extras solo se activan con una herramienta de prueba, así que sin este panel no se le puede cobrar a nadie. Versión al cerrar: `v0.20.0`.

## Cómo se cobra (investigado el 2026-11-22)

- Los negocios MYPE pagan sobre todo por **Yape, Plin o transferencia**.
- El cobro automático con tarjeta existe (Culqi tiene suscripciones por API, con una comisión de alrededor de 3.99 % más IGV por cobro). [Yape recurrente](https://www.canva.com/es_es/help/pay-yape/) recién se está habilitando y solo para algunos comercios.
- **Decisión:** en esta versión los pagos **se registran a mano** desde el panel. El cobro automático será un loop aparte, cuando haya clientes que lo pidan.

Fuentes: [manual de suscripciones de Culqi](https://culqi.com/static/files/manuals/manual-suscripciones.pdf), [guía de pagos recurrentes de kom.pe](https://kom.pe/como-configurar-suscripciones-y-pagos-recurrentes-en-woocommerce/).

## Reglas

- **Estado de cada negocio,** calculado y no guardado:

  | Estado | Cuándo |
  |---|---|
  | **Prueba** | Aún no paga y está dentro de los días de prueba |
  | **Al día** | Pagado hasta hoy o después |
  | **Por vencer** | Vence en 5 días o menos |
  | **En gracia** | Venció hace menos de los días de gracia |
  | **Vencido** | Pasaron los días de gracia |
  | **Suspendido** | El operador lo suspendió |

- **Ajustes de la plataforma** (datos, no código): días de prueba (15), días de gracia (7), precio mensual por defecto e instrucciones de pago ("Yape al …"). Cada negocio puede tener su propio precio acordado.
- **Un pago** registra el monto, el medio (Yape, Plin, transferencia o efectivo), la fecha, la operación y hasta qué día cubre. Los pagos no se editan ni se borran: un error se corrige con otro registro.
- **Suspender no borra nada:** el negocio queda retenido, su equipo ve "Tu suscripción está suspendida" con las instrucciones de pago, y al reactivarlo todo sigue igual. **Nunca se suspende solo:** lo decide el operador.
- **El dueño del negocio ve un aviso** cuando su prueba termina pronto, cuando vence pronto, o si está en gracia o vencido. El aviso trae las instrucciones de pago.

## Seguridad

- **Operadores:** una tabla central `platform_operator`. El primero se da de alta con la propiedad `platform.operators` (celulares de cuentas ya registradas), al arrancar. No hay forma de hacerse operador desde la web.
- **Para entrar al panel:** sesión válida, ser operador y tener la **verificación en dos pasos activa**. Si falta algo, la respuesta es 404, como si el panel no existiera.
- **Cada acción queda auditada** en `audit_event`, con quién la hizo: pagos, precios, extras, suspensiones y ajustes.
- El panel nunca muestra secretos del negocio (certificados, clave SOL) ni sus ventas: solo datos de la cuenta.

## Arquitectura

- **`tenancy`:** retención (`hold` y `release`), en una columna nueva de `tenant`, separada del estado técnico. Así las migraciones siguen llegando a los negocios suspendidos.
- **`team`:** al entrar a un negocio retenido responde `BUSINESS_ON_HOLD`, con las instrucciones de pago.
- **Módulo nuevo `backoffice`:**
  - `domain/`: el estado de la suscripción, como regla pura con sus pruebas.
  - `application/`: operadores, negocios, pagos, extras (usa `PaidExtras`), suspensión y ajustes.
  - `adapter/`: rutas `/api/v1/backoffice/...` y consultas a la base central.
  - Las tablas viven en la base central (`control`, V11).
- **Frontend:** ruta `/panel`, con su propio marco (no el del negocio), y tres pantallas: **Resumen**, **Negocios** y **Detalle**.

## Entregas

| # | Entrega |
|---|---|
| 1 | Base central, estado de la suscripción, operadores y retención, con pruebas |
| 2 | Rutas del panel: resumen, negocios, detalle, pagos, extras, suspensión y ajustes; seguridad y auditoría probadas |
| 3 | Pantallas del panel y aviso de cobro para el dueño del negocio |
| 4 | Cierre: recorrido en navegador, `quality.cmd`, revisión de código y de seguridad, `v0.20.0` |

## Fuera de este loop

- Cobro automático (Culqi, Yape recurrente).
- Comprobante electrónico por la suscripción. Cuando haya RUC de la plataforma, se emitirá con nuestra propia facturación.
- Planes por familia con módulos incluidos: por ahora, precio por negocio más extras.
- Métricas de uso dentro de cada negocio.
