# Estudio: lo que pide SUNAT al vender, comprar y pagar

Hecho el 2026-11-22 a pedido del dueño ("yo no sé qué cosas existen en la SUNAT cuando pagas, compras o vendes"). Es orientación para diseñar el producto, no asesoría tributaria: cada punto marcado **por confirmar** se valida con un contador antes de construirlo.

## Cifras de 2026

| Dato | Valor | Fuente | Confianza |
|---|---|---|---|
| UIT 2026 | S/ 5 500 (DS 301-2025-EF) | [El Peruano](https://elperuano.pe/noticia/285208-mef-establece-en-s-5-500-la-unidad-impositiva-tributaria-para-2026) | Alta |
| IGV general | 18 % (16 % IGV + 2 % IPM) | [SUNAT Emprender](https://emprender.sunat.gob.pe/principales-impuestos/imp-general-las-ventas-igv) | Alta |
| IGV de restaurantes y hoteles MYPE | 10.5 % en 2026 y 15 % en 2027; termina el 31-12-2027 | [cpesunat](https://cpesunat.com/igv-reducido-restaurantes-hoteles-mype-2026/), [invyperu](https://www.invyperu.com/blog/igv-restaurantes-10-5-ley-31556) | Media: algunas calculadoras dicen 10 % |
| Bancarización | Desde S/ 2 000 o US$ 500, aunque se pague en partes | [Ley 28194](https://www.sunat.gob.pe/legislacion/itf/l28194.htm), [B&B](https://bybconsultores.pe/bancarizacion/no-acreditar-medios-de-pago-sunat/) | Alta |
| Impuesto a las bolsas (ICBPER) | S/ 0.50 por bolsa desde 2023; va en la boleta o factura con su cantidad | [LP Derecho](https://lpderecho.pe/impuesto-consumo-bolsas-plastico/), [La República](https://larepublica.pe/economia/2019/07/29/impuesto-por-bolsas-plasticas-se-incluiran-en-las-boletas-de-venta-y-facturas-electronicas) | Alta |
| Detracciones | Servicios por más de S/ 700, con tasas de 4 % a 12 % según el servicio | [MISHA](https://misha.pe/tributario/tasas-detracciones-sunat/), [modelo.pe](https://modelo.pe/blog/detracciones-sunat-como-funcionan-2026/) | Media: los códigos varían entre fuentes |
| Percepciones (al comprar) | 2 % en general, 1 % en combustibles y 0.5 % entre agentes | [SUNAT Emprender](https://emprender.sunat.gob.pe/principales-impuestos/impuesto-general-las-ventas-igv/regimen-percepciones-igv) | Alta |
| Retenciones de IGV | 3 %, solo si el comprador fue designado agente; no aplica al Nuevo RUS | [SUNAT](https://www.sunat.gob.pe/orientacion/regimenEspIGV/agentesRetencion/funcionamientoRegimen.htm) | Alta en la tasa; el monto mínimo está por confirmar |
| Pago a cuenta RMT | 1 % de los ingresos del mes hasta 300 UIT; después 1.5 % o el coeficiente | [modelo.pe](https://modelo.pe/blog/regimen-mype-tributario-rmt-2026-tasas-limites/) | Media |
| Cuota RER | 1.5 % mensual y definitiva, sin declaración anual | [tramitesperu](https://tramitesperu.com/sunat/regimen-rer/) | Media |

## Al vender

- **Comprobantes:** boleta (consumidor), factura (empresa con RUC, que la usa para descontar IGV), nota de crédito, nota de débito y ticket. → **Loop 16.**
- **Nuevo RUS:** emite boletas y tickets, nunca facturas. Bajo S/ 5 no está obligado a dar boleta, pero al cierre del día emite una por el total de esas ventas ([cartilla de SUNAT](https://orientacion.sunat.gob.pe/sites/default/files/inline-files/cartilla_formalizacion_2020_PORTAL.pdf)). Puede emitir boletas electrónicas ([SUNAT CPE](https://cpe.sunat.gob.pe/tipos_de_comprobantes/boleta)), y eso confirma lo que se hizo en el Loop 16.
- **Bolsas:** el ICBPER no forma parte de la base del IGV y debe aparecer en el comprobante con la cantidad de bolsas.
- **Detracción:** quien vende servicios con factura por más de S/ 700 recibe parte del pago en su cuenta del Banco de la Nación. La factura lleva la leyenda y el código. Afecta a talleres, mantenimiento y transporte.
- **Retención:** si el cliente es agente de retención, paga el 97 % y deposita el 3 % a SUNAT.

## Al comprar

- **Pedir comprobante:** sin factura el negocio no descuenta el IGV de la compra. El Nuevo RUS archiva sus comprobantes de compra.
- **Validar la factura del proveedor:** SUNAT tiene un servicio de consulta ([manual](https://cpe.sunat.gob.pe/sites/default/files/inline-files/Manual-de-Consulta-Integrada-de-Comprobante-de-Pago-por-ServicioWEB_v2_0.pdf)). Cada negocio crea su `client_id` en SOL. También existe una consulta pública sin clave.
- **Percepción:** algunos proveedores cobran un adelanto de IGV encima del precio. El negocio lo descuenta después en su declaración.
- **Liquidación de compra:** se usa cuando se compra a alguien sin RUC, como un agricultor. **Se emite en el SEE-SOL de SUNAT, no desde un sistema propio** ([manual LCE](https://cpe.sunat.gob.pe/sites/default/files/inline-files/Manual_LCE_0.pdf)). Desde julio de 2026 cambia el tratamiento del IGV ([RS 047-2026](https://www.sunat.gob.pe/legislacion/superin/2026/000047-2026.pdf)).
- **Honorarios:** al contador o a un técnico independiente se le paga con recibo por honorarios. La retención del 8 % depende de montos que están por confirmar.

## Al pagar y mover dinero

- **Bancarización:** desde S/ 2 000 hay que pagar por banco (transferencia, depósito, tarjeta o cheque), aunque se pague en partes. Si se paga en efectivo, ese gasto y su IGV no se reconocen.
- **Traslado de mercadería:** la guía de remisión. Queda para el loop de traspasos, como extra.

## Cada mes y cada año

| Obligación | Nuevo RUS | RER | RMT | General |
|---|---|---|---|---|
| Pago mensual | Cuota fija (S/ 20 o S/ 50) | IGV + 1.5 % | IGV + pago a cuenta | IGV + pago a cuenta |
| Formulario | Pago simplificado | 621 | 621 | 621 |
| Declaración anual | No | No | Sí | Sí |
| Registros de ventas y compras | No lleva | Sí, en SIRE | Sí, en SIRE | Sí, en SIRE |
| Declarar aunque no haya ventas | — | Sí | Sí | Sí |

Fuentes: [SUNAT, libros](https://emprender.sunat.gob.pe/comprobantes-libros/registros-libros-electronicos/libros-registros-contables-obligatorios), [SIRE](https://cpesunat.com/sire-sunat/), [cronograma](https://cpesunat.com/cronograma-de-vencimientos-sunat-2026/).

- **SIRE:** RER y RMT lo usan desde 2023. Quien se inscribe desde junio de 2026 lo usa desde el primer día (RS 075-2026). SUNAT publica APIs del SIRE para ventas y compras ([manual de ventas](https://cpe.sunat.gob.pe/sites/default/files/2026-10/Manual%20de%20servicios%20Web%20Api%20-%20SIRE_Ventas%20v32.pdf)).
- **Las fechas** dependen del último dígito del RUC. No declarar cuesta una multa aunque no haya ventas.
- **Trabajadores:** PLAME, ESSALUD y ONP o AFP. Es otro mundo; queda fuera por ahora.

## Qué conviene construir

Regla del dueño: el control interno va para todos y lo que se envía a SUNAT es un extra pagado ([[project-internal-control-first]]).

| # | Función | Para todos (control interno) | Extra pagado | Esfuerzo | Por qué |
|---|---|---|---|---|---|
| 1 | **Tasa de IGV por comprobante** | — | Dentro de la facturación | Bajo | Los restaurantes pagan 10.5 % en 2026 y el resumen hoy dice 18 %. Hay que corregirlo dentro del Loop 16 |
| 2 | **Bolsas (ICBPER)** | Contar las bolsas en la venta | En la boleta o factura | Bajo | Toda bodega lo necesita |
| 3 | **"Tu mes con SUNAT"** | IGV cobrado y pagado, ventas y compras del mes, aviso de la fecha de declaración según el RUC | Archivo para el SIRE o envío por la API del SIRE | Medio | Es el informe que el contador pide cada mes. Ahorra horas y es un ingreso nuevo |
| 4 | **Aviso de bancarización** | En Compras: "este pago de S/ 2 000 o más debe ir por banco" | — | Bajo | Evita perder gasto e IGV |
| 5 | **Validar facturas de proveedores** | — | Consulta a SUNAT al registrar una compra | Medio | Evita facturas falsas o de baja |
| 6 | **Detracciones** | — | Leyenda y aviso en facturas de servicios por más de S/ 700 | Bajo | Talleres y servicios técnicos |
| 7 | **Percepciones y retenciones** | Registrar lo percibido o retenido en compras y cobros | — | Bajo | Para que el resumen del mes cuadre |
| 8 | **Liquidación de compra** | Registrar la compra a quien no tiene RUC | No: se emite en el SEE-SOL de SUNAT | Bajo | Solo control interno |
| 9 | **Guía de remisión** | Documento interno de traslado | Guía electrónica | Alto | Va en el loop de traspasos |
| 10 | **Planilla** | — | — | Muy alto | Fuera por ahora |

**Orden recomendado:**
1. Los puntos 1 y 2 dentro del Loop 16, porque son pequeños y evitan rechazos.
2. Después un loop propio, "Tu mes con SUNAT", con los puntos 3, 4, 6 y 7.
3. El punto 5 como extra cuando se pida.

## Tipos de RUC

Pregunta del dueño del 2026-11-22. Lo dicen los 2 primeros números:

- **10:** persona natural con negocio; después suele venir su DNI. Es el caso más común en las bodegas.
- **15:** persona natural sin DNI peruano.
- **16 y 17:** casos especiales o antiguos de personas naturales.
- **20:** empresa (EIRL, SAC, SRL, SA, asociación).

El sistema valida esos 5 prefijos y el dígito de control (`EInvoiceRules.isValidRuc` y `domain/einvoice.ts`). Tanto un RUC 10 como un RUC 20 pueden emitir y recibir facturas.

## Por confirmar con un contador

- Si una EIRL (RUC 20) puede acogerse al Nuevo RUS.

- La tasa exacta de restaurantes en 2026 (10.5 % o 10 %) y cómo se informa el IPM.
- Los montos mínimos de la retención de IGV y del 8 % de honorarios en 2026.
- Los libros por tramo de ingresos en el RMT.
- Los códigos de detracción vigentes (RS 183-2004 y sus cambios).
- Si el Nuevo RUS debe enviar resumen diario de sus boletas electrónicas.
