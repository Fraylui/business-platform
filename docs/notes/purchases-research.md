# Investigación: compras y proveedores

Hecha el 2026-11-19 para el Loop 7. Combina fuentes públicas con lo ya escrito en el proyecto.

## Lo que dicen las fuentes

| Tema | Hallazgo | Fuente |
|---|---|---|
| **Por dónde compran las bodegas** | La compra sigue dominada por distribuidores y mayoristas; las apps de fabricantes, como Diadía de Alicorp, aún tienen poca penetración. El 60 % compra por más de dos canales | [Gestión](https://gestion.pe/economia/empresas/bodegas-miran-estos-canales-para-surtirse-de-mercaderia-por-que-los-prefieren-noticia/), [E-commerce News](https://www.ecommercenews.pe/transformacion-digital/2022/plataforma-digital-de-alicorp-es-usada-por-2-300-bodegueros-en-lima.html/), `bodegas-research.md` |
| **Crédito del proveedor** | Cerca del 20 % de las bodegas recibe crédito de proveedores, normalmente a 1 o 2 semanas; el 68 % no tiene ningún crédito | [PQS](https://pqs.pe/actualidad/economia/solo-el-12-de-las-bodegas-accede-a-credito-formal-en-el-peru-por-que-ocurre-esto/), [Infobae](https://www.infobae.com/peru/2026/08/12/mas-de-440-mil-bodegas-no-acceden-a-creditos-bancos-las-consideran-de-alto-riesgo-por-extorsiones/) |
| **Puntualidad** | Las bodegas se atrasan menos con sus proveedores que con los bancos | [Gestión](https://gestion.pe/economia/empresas/bodegas-autoservicios-atrasan-proveedores-entidades-bancarias-48853-noticia/) |
| **Comprobantes en Nuevo RUS** | Quien está en el Nuevo RUS emite boletas y tickets sin derecho a crédito fiscal, y al comprar exige boletas, tickets, facturas y guías | [SUNAT, charla para MYPE](https://charlas.sunat.gob.pe/sites/default/files/2024-06/Tributaci%C3%B3n%20y%20Herramientas%20para%20las%20MYPES.pdf) |
| **Crédito fiscal** | Quien usa crédito fiscal del IGV debe anotar el comprobante en el Registro de Compras a tiempo; además SUNAT pide pruebas de que la compra ocurrió, como la recepción y el medio de pago | [LP Derecho](https://lpderecho.pe/aspectos-a-considerar-en-la-deduccion-del-credito-fiscal/), [El Peruano](https://elperuano.pe/noticia/272209-sunat-exige-mas-pruebas-para-sustentar-el-credito-fiscal-la-factura-no-basta) |
| **Lo que hacen otros sistemas** | Compra recibida que entra al inventario y a una cuenta por pagar, con costo promedio | [Ofima](https://www.ofima.com/?p=5351), [publicación de ERP Perú](https://pe.linkedin.com/in/andercode) |

## Lo que ya existe en el proyecto

- Una entrada de stock tipo "compra" con costo, lote y vencimiento (Loop 4), sin proveedor, comprobante ni deuda.
- Costo promedio por lote: cada salida se lleva su parte del valor.
- Los permisos `PURCHASE_REGISTER` y `PURCHASE_VIEW` ya existen en los roles.
- El documento maestro pide proveedores habituales y ocasionales, compras al contado y al crédito, entregas parciales, productos dañados, devoluciones y retrasos (sección 12.5).
- Una persona o empresa puede ser cliente y proveedor a la vez (sección 11).

## Lo que no se encontró

- Los plazos de pago vigentes de cada distribuidor. Hay que preguntarlo en las bodegas de Huamanga.
- El texto normativo vigente del Nuevo RUS sobre el IGV de las compras. Se valida con el contador.
