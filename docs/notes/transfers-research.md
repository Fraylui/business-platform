# Traspasos entre sucursales: estudio (2026-11-26)

## Qué exige SUNAT

- El traslado de bienes entre locales de la misma empresa es un motivo propio de traslado: **código 04, "Traslado entre establecimientos de la misma empresa"**, en el catálogo de motivos ([anexo de la R.S. 000240-2024](https://www.sunat.gob.pe/legislacion/superin/2024/anexo1-000240-2024.pdf)).
- Se sustenta con la **Guía de Remisión – Remitente** ([Informe N.° 012-2017-SUNAT/5D0000](https://www.sunat.gob.pe/legislacion/oficios/2017/informe-oficios/i012-2017.pdf); [orientación SUNAT](https://orientacion.sunat.gob.pe/02-guia-de-remision-remitente)).
- Una versión antigua del reglamento pedía que los puntos de partida y de llegada estuvieran declarados como establecimientos en el RUC ([R.S. 064-2006](https://www.sunat.gob.pe/legislacion/superin/2006/064.htm)). **Falta confirmarlo con el reglamento vigente y con un contador** antes del loop de la GRE electrónica.

Conclusión: el sistema da a todos un **documento interno de traslado**, que es control interno y no reemplaza a la guía. La GRE electrónica será un extra pagado, emitido desde el mismo traspaso, en un loop aparte (decisión anterior en `docs/notes/next-session.md`, punto 7).

## Cómo lo resuelven otros sistemas

- **Loyverse:** la orden de traspaso pasa por borrador, en tránsito y transferida, y el local de destino confirma lo recibido ([ayuda](https://help.loyverse.com/help/how-work-transfer-orders)).
- **Square:** las órdenes de traspaso se envían y se reciben; lo no recibido de una orden cancelada vuelve al origen ([Transfer Orders API](https://developer.squareup.com/docs/transfer-orders-api)).
- **Lightspeed, Dux y Wix:** también usan dos pasos. El stock sale al enviar, entra al recibir y en el medio queda en tránsito ([Dux](https://intercom.help/duxsoftware/es/articles/10165414-transferir-stock-entre-depositos), [Wix](https://support.wix.com/es/article/wix-stores-transferring-inventory-between-locations)).

Patrón común: **enviar → en camino → recibir**, con lo recibido de menos registrado como diferencia. Nuestra ventaja: el traspaso conserva el costo, los lotes con su vencimiento y las series, y el dueño ve en un solo lugar el stock de cada local.
