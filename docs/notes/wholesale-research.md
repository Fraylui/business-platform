# Mayoristas: estudio previo al Loop 21

Investigado el 2026-11-25. Decisión del dueño ese día: empezar por el **mayorista de mostrador** (ferretería, abarrotes del mercado), no por la distribuidora con reparto.

## Qué hacen hoy

- **Precio por volumen a partir de cierta cantidad.** Sodimac Perú muestra "precio por volumen" desde 10 o 36 unidades y un "Precio Pro" para maestros y constructores ([Sodimac, Precio Pro](https://www.sodimac.com.pe/sodimac-pe/category/cat1389002/precio-pro)).
- **Precio según el tipo de cliente.** Los sistemas para ferretería ofrecen listas de precios por tipo de cliente junto a cuentas por cobrar ([Alegra, sistema para ferretería](https://blog.alegra.com/republica-dominicana/sistema-para-ferreteria/)).
- **Abarrotes por bulto.** El mayorista de abarrotes surte a bodegas y puestos de mercado. Cotiza por bulto (caja de 24, pack de 6) y muestra el costo por unidad ([tesis UDEP](https://pirhua.udep.edu.pe/backend/api/core/bitstreams/c91b569f-4e25-4fda-9369-95ab734f1c77/content), [kom.pe](https://kom.pe/catalogo-virtual-distribuidoras-mayoristas-peru/)). DARREV ya tiene presentaciones con precio propio.
- **Odoo** resuelve ambas cosas con listas de precios. Cada regla lleva una cantidad mínima y se asigna al cliente. Los usuarios se quejan de que es difícil de configurar y de que no se aplica igual en todos lados ([foro de Odoo](https://www.odoo.com/forum/help-1/how-to-set-up-price-breakpoints-62007)).

## Proformas

- No son comprobante de pago. Lo son la boleta o la factura que se emiten al vender ([Reglamento de Comprobantes, SUNAT](https://www.sunat.gob.pe/legislacion/comprob/regla/capituloI.pdf)).
- Son una oferta comercial. Por costumbre llevan los días de validez que fija el vendedor, por ejemplo 20 días calendario ([modelo.pe](https://modelo.pe/modelos/formato-de-cotizacion-o-proforma-comercial.md)). No encontré ninguna norma que fije ese plazo, así que debe ser un ajuste del negocio.
- Deben decir "No es comprobante de pago" y mostrar el IGV.

## Qué ya tiene DARREV

- Presentaciones con su propio precio (`product_presentation`).
- Precio de lista y precio cobrado en cada línea de venta. La base de datos impide cobrar más que el precio de lista (`sale_line_price_not_raised`), así que un precio por mayor tiene que ser menor o igual al normal.
- Fiado, clientes, factura a crédito con cuotas y presupuestos dentro de las órdenes de trabajo (solo para servicios).

## Falta validar en campo

- Cuántas escalas usa de verdad una ferretería de Huamanga y si los maestros piden comisión o descuento.
- Si el mayorista de abarrotes cambia sus precios cada semana y cómo los actualiza.
