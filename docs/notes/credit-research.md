# Investigación: fiado y clientes

Hecha el 2026-11-19 para el Loop 6. Combina fuentes públicas con lo ya escrito en el proyecto.

## Lo que dicen las fuentes

| Tema | Hallazgo | Fuente |
|---|---|---|
| **Por qué se compra en bodega** | Precios accesibles, variedad, fiado y confianza con la casera | [Revista Desde el Sur, Científica del Sur](https://revistas.cientifica.edu.pe/index.php/desdeelsur/article/download/933/801) |
| **Peso del canal** | Bodegas y mercados mueven más del 90 % de las ventas en el interior y cerca del 70 % en Lima | Misma fuente |
| **Crédito formal** | Solo el 12 % de las bodegas accede a crédito bancario; cerca del 20 % usa crédito de proveedores a 1 o 2 semanas | [PQS](https://pqs.pe/actualidad/economia/solo-el-12-de-las-bodegas-accede-a-credito-formal-en-el-peru-por-que-ocurre-esto/), [Infobae](https://www.infobae.com/peru/2026/08/12/mas-de-440-mil-bodegas-no-acceden-a-creditos-bancos-las-consideran-de-alto-riesgo-por-extorsiones/) |
| **La bodega como crédito** | La bodega cumple el papel que en otros mercados tiene la tarjeta de crédito; Yape y Plin refuerzan el crédito informal | [Mercado Negro](https://www.mercadonegro.pe/actualidad/uso-de-yape-y-plin-empuja-formalizacion-de-bodegas/), [DF](https://www.df.cl/ripe/billeteras-yape-y-plin-dominan-pagos-en-bodegas-de-lima-73-de-ventas) |
| **Cómo se controla** | Cuaderno, hoja de cálculo o sistema. Se recomienda monto máximo por cliente, plazo, anotar cada venta con fecha y recordar el pago | [Casamarket](https://blog.casamarket.pe/como-controlar-los-fiados-en-tu-tienda-bodega-minimarket/) |
| **El problema del cuaderno** | Se llena, se vuelve confuso y cuesta saber cuánto debe cada uno | [Publicación de un desarrollador peruano](https://pe.linkedin.com/in/raulfloresq) |
| **Competencia** | Xelera y Casamarket llevan fiado por cliente con historial de pagos. Treinta controla deudas. La app Fiado cobra por WhatsApp | `bodegas-research.md`, [Casamarket](https://blog.casamarket.pe/como-controlar-los-fiados-en-tu-tienda-bodega-minimarket/), [Product Hunt](https://www.producthunt.com/products/fiado/launches) |
| **Recordatorios por WhatsApp** | Abrir WhatsApp con un mensaje listo es gratis. Enviar mensajes automáticos exige la API de WhatsApp, con costo de Meta y del proveedor | [Wati](https://www.wati.io/geo-chile-es/recordatorios-de-pago-por-whatsapp-que-impulsan-la-respuesta) |
| **Intereses** | Fuera del sistema financiero, la tasa máxima la fija el BCRP. El exceso se devuelve y puede ser usura | [Código Civil, art. 1243](https://lpderecho.pe/articulo-1243-del-codigo-civil-tasa-maxima-de-interes-convencional/), [Circular BCRP 0008-2021](https://www.bcrp.gob.pe/docs/Transparencia/Normas-Legales/Circulares/2021/circular-0008-2021-bcrp.pdf) |
| **Datos personales** | La Ley 29733 alcanza a cualquier bodega. No hace falta consentimiento para lo necesario de una relación contractual, como anotar una deuda. Para promociones sí hace falta | [Kom](https://kom.pe/ley-29733-proteccion-datos-personales/), [Casos de la ANPD](https://cdn.www.gob.pe/uploads/document/file/7886738/93001-casos-practicos-sobre-la-aplicacion-de-los-principios-y-obligaciones-de-proteccion-de-datos-personales.pdf) |

## Lo que ya estaba decidido en el proyecto

- El fiado conecta cliente, venta, producto, inventario, trabajador, saldo, pagos posteriores, caja, historial y alertas (`docs/source/03-configuration-and-customer-experience.md`).
- La ficha de cliente es básica: nombre, DNI o RUC, teléfono. La gestión comercial avanzada es otra cosa (`docs/source/01-master-document.md`, sección 11).
- Ya existen el permiso `CREDIT_AUTHORIZE` y el límite por rol `CREDIT_CENTS`.
- El fiado es un módulo con código propio. El plan más bajo lo trae con un límite de clientes; el número se fija en el piloto (`docs/notes/pricing-strategy.md`, `docs/decisions/0009-paid-functions.md`).

## Lo que no se encontró

- No hay cifras públicas de cuánto se vende al fiado ni de cuánto se pierde. Hay que preguntarlo en las 5 bodegas de Huamanga.
- No se revisó la tasa máxima vigente del BCRP de noviembre de 2026.

## Otros negocios

Hipótesis sin fuente, para confirmar en campo:

- **Distribuidoras:** fían a bodegas con plazo de 7 a 15 días y límite por cliente.
- **Ferreterías:** llevan cuenta corriente a maestros de obra que pagan al cobrar la obra.
- **Talleres y boticas:** fían a clientes conocidos, con montos más altos y menos frecuencia.

Un mismo diseño sirve a todos si el plazo y el límite son opcionales por cliente.
