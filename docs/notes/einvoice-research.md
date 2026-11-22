# Estudio: facturación electrónica propia

Hecho el 2026-11-22, antes del Loop 16. El dueño decidió el mismo día: **"quiero propio, ya no depender de otro"**.

## Las tres formas de emitir desde un sistema propio

| Forma | Qué hace cada uno | Costo | Dependencia |
|---|---|---|---|
| Proveedor PSE por API (Nubefact, APIsPerú) | El proveedor arma, firma y envía | [S/ 70 al mes por 500 documentos](https://www.nubefact.com/precios), [S/ 25 o un plan gratis de 200](https://apisperu.com/servicios/facturacion) | Total |
| Validador OSE | Nosotros armamos y firmamos, el OSE valida | [Reseller OSE desde S/ 40 al mes](https://www.nubefact.com/precios) | Parcial |
| **SEE del Contribuyente, directo a SUNAT** | **Nosotros armamos, firmamos y enviamos** | **S/ 0 por documento** | **Ninguna** |

Se elige la tercera.

## Lo que la hace viable

- **Sin homologación:** la [RS 287-2017/SUNAT](https://noticierocontable.com/adios-al-proceso-homologacion/) la eliminó para el SEE del Contribuyente. Un blog comercial dice lo contrario, así que se confirma al dar de alta el primer negocio real.
- **Certificado gratis:** SUNAT entrega el [Certificado Digital Tributario](https://www.gob.pe/26402-certificado-digital-tributario-cdt) sin costo a quien cumple requisitos. Vale tres años y se puede usar en el SEE del Contribuyente. La facultad de darlo rige [hasta el 31-12-2027](https://facturaperu.com.pe/certificado-digital-tributario/). Se pide en SOL, en Empresa → Comprobantes de pago → Certificado Digital Tributario.
- **Requisitos del negocio** ([SUNAT](https://cpe.sunat.gob.pe/node/116)): RUC activo, domicilio habido, rentas de tercera categoría y Clave SOL.
- **El OSE solo es obligatorio** para los principales contribuyentes con ingresos de más de 300 UIT ([fuente](https://facele.pe/operadores-de-servicios-electronicos-peru/)). Nuestros clientes no llegan a eso.

## Reglas que el sistema debe cumplir

| Regla | Valor | Fuente |
|---|---|---|
| Boletas por resumen diario | El mismo día o hasta el 7.º día calendario siguiente | [SUNAT](https://orientacion.sunat.gob.pe/04-resumen-diario-boleta-de-venta-electronica) |
| Facturas | Hasta 3 días calendario; después pierden su calidad de comprobante | [fuente no oficial](https://scrampi.com/blog/como-facturar-electronicamente-peru-sunat/) |
| Anulación de boletas | Cambio aplazado al 1-1-2027: los 7 días se cuentan desde el día siguiente | [RS 143-2026](https://www.sunat.gob.pe/legislacion/superin/2026/000143-2026.pdf), [nota](https://www.elperuano.pe/noticia/301487-sunat-amplia-plazos-para-implementar-nuevas-reglas-de-emision-electronica-conoce-las-nuevas-fechas) |
| Nuevo RUS | No están obligados al SEE y no pueden emitir facturas | [gob.pe](https://www.gob.pe/institucion/sunat/noticias/1398485-contribuyentes-seran-designados-como-emisores-electronicos-desde-que-se-inscriban-en-el-ruc) |
| Nuevos inscritos | Son emisores electrónicos desde el día en que se inscriben (RS 75-2026, desde el 1-6-2026) | [RS 75-2026](https://www.sunat.gob.pe/legislacion/superin/2026/000075-2026.pdf) |

No se pudo leer el texto de los PDF de las resoluciones. **Los plazos se configuran como datos y no se escriben en el código**, para que una norma nueva no obligue a programar.

## Formato técnico, del manual del programador de SUNAT

- XML **UBL 2.1** con las extensiones de SUNAT: factura (01), boleta (03), nota de crédito (07), resumen diario (RC) y comunicación de baja (RA).
- **Firma XMLDSig** envuelta con el certificado del negocio. Java la trae (`javax.xml.crypto`), así que no hace falta otra librería.
- El XML va en un **ZIP** llamado `RUC-TIPO-SERIE-NUMERO`.
- Se envía por **SOAP** (WS-Security, usuario `RUC + usuario SOL secundario`):
  - `sendBill` (síncrono, devuelve la constancia de recepción o CDR) para facturas y notas.
  - `sendSummary` (devuelve un número de ticket) y `getStatus` para resúmenes y bajas.
- **Ambiente de pruebas** de SUNAT (beta) con el usuario `MODDATOS` y un certificado de prueba: se puede probar de punta a punta sin un RUC real.
- **Respuesta:** código `0` es aceptado; de `4000` en adelante es aceptado con observaciones; de `2000` a `3999` es rechazado y ese número no se puede volver a usar; de `0100` a `1999` es un error de envío que se reintenta.
- **Representación impresa:** QR con `RUC|tipo|serie|número|IGV|total|fecha|tipo doc.|n.º doc.|resumen`, la frase "Representación impresa de la …" y el lugar donde consultarla.

Manual del programador: [cpe.sunat.gob.pe](https://cpe.sunat.gob.pe/sites/default/files/inline-files/manual_programador%20(1).pdf).

## Lo que queda por verificar con el primer negocio real

- Que la homologación ya no se pida, con un RUC real en producción.
- Los plazos exactos de facturas y bajas, en el texto de la norma o con un contador.
- La tasa de IGV reducida de restaurantes y hoteles MYPE en 2027. Queda configurable por producto.
