# Loop 9: servicios, comisiones y órdenes de trabajo

## Objetivo

Que cada negocio de servicios sepa cuánto le corresponde a cada persona por lo que atendió, y que un taller reciba un vehículo o equipo, presupueste, obtenga la aprobación del cliente y cobre solo lo aprobado.

Versión al cerrar este loop: `v0.9.0`.

La investigación está en `docs/notes/services-research.md`.

## Decisión del usuario (2026-11-19)

**Cada negocio decide sus reglas.** La forma de calcular comisiones, el precio que se usa, si se registra el pago y cómo se aprueba un presupuesto cambian de un negocio a otro. El sistema ofrece todas las variantes comunes como ajustes del negocio, con un valor inicial razonable.

## Ajustes que elige cada negocio

| Ajuste | Opciones | Valor inicial |
|---|---|---|
| **Tipo de comisión por servicio o producto** | Porcentaje o monto fijo | Sin comisión hasta que el negocio la ponga |
| **Comisión distinta para una persona** | Sí, por persona y por servicio | No |
| **Precio que se usa** | Lo cobrado (con descuento) o el precio normal | Lo cobrado |
| **A quién va la comisión de un producto** | A quien atendió o a quien vendió | A quien atendió; si nadie, a quien vendió |
| **Registrar el pago de comisiones** | Sí (se marca pagado y el efectivo sale de la caja) o solo ver el cálculo | Sí |
| **Período para revisar y pagar** | Día, semana, quincena o mes | Semana |
| **Cómo aprueba el cliente un presupuesto** | En persona, por WhatsApp, por llamada o con firma en la orden impresa; se puede exigir firma | Cualquiera, anotando cómo |

## Cómo se debe sentir

Somos un SaaS intuitivo, profesional y moderno. Que todo sea configurable no debe volverlo complicado:

- Funciona desde el primer día sin configurar nada, con los valores iniciales de la tabla anterior.
- La comisión se pone dentro de la ficha del servicio o producto, donde ya se pone el precio, no en una pantalla de ajustes aparte.
- Cada persona abre "Mis comisiones" y ve en una línea cuánto lleva ganado en el período.
- La orden de trabajo sigue el orden real del taller: recibir, presupuestar, aprobar, trabajar, entregar y cobrar, con un paso a la vez.
- Todo en lenguaje del negocio, revisado con capturas en celular y computadora.

## Reglas de diseño

| Tema | Regla |
|---|---|
| **Historial** | La comisión se calcula al vender y queda guardada. Cambiar una regla después no cambia las ventas pasadas |
| **Devoluciones** | Si se devuelve o anula lo vendido, su comisión baja en la misma proporción. Si ya se pagó, queda como saldo en contra para el siguiente pago |
| **Privacidad** | Cada persona ve solo sus comisiones; ver las de todos y pagarlas piden permiso |
| **Planilla** | El sistema calcula y registra; no hace planilla ni boletas de pago. El detalle sirve al contador |
| **Orden de trabajo** | Guarda cliente (solo nombres y celular opcional), lo recibido (placa, marca, modelo, kilometraje o datos del equipo, estado y accesorios), diagnóstico y presupuesto |
| **Aprobación** | Nada se trabaja ni se cobra sin aprobación registrada. Lo adicional se aprueba aparte |
| **Cobro** | Al entregar se cobra como una venta normal solo lo aprobado: los repuestos salen del stock y cada línea guarda quién hizo el trabajo, para su comisión |
| **Funciones** | Comisiones usa la función `STAFF_COMMISSIONS`; órdenes de trabajo una función nueva `WORK_ORDERS`, activa por defecto en talleres y servicio técnico |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Comisiones en el servidor | Reglas por servicio, producto y persona; cálculo al vender; ajuste por devoluciones; pagos |
| 2 | Pantalla de comisiones | Reglas en la ficha del producto, resumen por persona y período, pagar |
| 3 | Órdenes de trabajo en el servidor | Recepción, presupuesto, aprobación, adicionales, estados y cobro |
| 4 | Pantalla de órdenes de trabajo | Recibir, presupuestar, aprobar, avanzar, imprimir y cobrar |
| 5 | Cierre | Recorridos, revisión de seguridad y versión `v0.9.0` |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| La comisión respeta el tipo, el precio y la persona elegidos por el negocio | Prueba del servidor |
| Cambiar una regla no altera comisiones pasadas | Prueba del servidor |
| Una devolución baja la comisión | Prueba del servidor |
| Cada persona ve solo lo suyo | Pruebas por rol |
| Nada se cobra en una orden sin aprobación | Prueba del servidor y recorrido en navegador |
| Ningún registro se edita ni se borra | La base de datos lo rechaza |

## Fuera de este loop

- Planilla, boletas de pago, CTS y gratificaciones.
- Agenda y citas: entran según lo que pida el piloto.
- Aprobación del cliente por enlace propio: se evalúa con el piloto.

## Revisión de seguridad del cierre

Hecha el 2026-11-19 sobre las rutas nuevas del loop. Reglas, comisiones, pagos, órdenes, presupuestos, respuestas y pasos no se editan ni se borran; los reintentos no duplican; cada acción revisa el permiso en la sucursal de la orden o del pago; los precios del presupuesto respetan el límite de descuento del rol; nada se cobra sin aprobación.

| Hallazgo | Corrección |
|---|---|
| El tipo del pago de comisiones se llamaba igual que el de clientes y lo borraba del contrato de la API (ya había pasado en el Loop 7) | Nombres propios para cada módulo y una prueba que falla si dos tipos de la API se llaman igual |
| Un encargado de sucursal veía lo que se le debe a una persona sumando todas las sucursales cuando no tenía movimientos en el período | Solo ve lo de sus sucursales |
| Al cobrar una orden o entregar un separado no se revisaba si el producto pasó a ser un medicamento controlado | Se rechaza como en el mostrador |
| "Empezar trabajo" y "Marcar como listo" compartían la clave anti-duplicados y el segundo paso fallaba | Cada paso tiene su clave |
| Comisiones no se podía activar desde Productos | Comisiones y órdenes de trabajo aparecen en las funciones del negocio |

Quedan como decisiones conscientes:

- Quien vende puede anotar qué persona del equipo hizo un servicio, y con eso a quién va la comisión (regla del Loop 5). Queda registrado quién lo anotó.
- Quien vende puede registrar la respuesta del cliente. Para más control, cada taller puede exigir la firma en la orden impresa.
- Una orden aprobada se puede cobrar sin pasar por "en trabajo" y "listo", para trabajos rápidos.

## Riesgos abiertos

- El trato de las comisiones en planilla lo define el contador de cada negocio.
- El texto exacto del artículo 57 de la Ley 29571 se verifica con el abogado.
