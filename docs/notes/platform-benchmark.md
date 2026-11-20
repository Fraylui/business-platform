# Estudio comparativo: qué superar de las grandes plataformas

Fecha: 2026-11-20. Pedido por el dueño del proyecto: no hacer "un simple sistema web", sino estudiar a fondo lo que lograron las plataformas de referencia, sus límites y dónde DARREV puede ser mejor de forma medible.

Las fuentes son la documentación oficial cuando existe, y reseñas o blogs (marcados así) cuando no. Las cifras de precio cambian por país y fecha; se toman como orden de magnitud, no como cotización.

## Resumen

Las grandes plataformas resolvieron cuatro cosas que un sistema web común no tiene:

1. **Un registro de eventos** de todo lo que pasa en el negocio.
2. **Automatizaciones** que reaccionan a esos eventos.
3. **Datos y formularios a la medida**, sin programar.
4. **Un ecosistema** de API, webhooks y aplicaciones de terceros.

Su límite común para una MYPE peruana es el mismo: costo total alto, implementación con un socio, complejidad que solo usa una fracción, y localización peruana que llega tarde o como agregado.

**La oportunidad de DARREV** es dar esas cuatro capacidades listas desde el primer día, con un precio de MYPE, en el idioma y las reglas del Perú, y sin implementador.

## Plataforma por plataforma

| Plataforma | Qué hace muy bien (aprender) | Sus límites para nuestro cliente | Dónde DARREV puede superarla |
|---|---|---|---|
| **Shopify** | Ecosistema de aplicaciones; **Flow**: automatizaciones por eventos con más de 100 disparadores; **Functions** para extender el pago y los descuentos ([Flow](https://www.shopify.com/blog/flow-automation-updates-2025), [límites de Flow](https://help.shopify.com/en/manual/shopify-flow/reference/usage-limits), [Functions](https://help.shopify.com/en/manual/apps/extensions-and-functions)) | Pensado para tienda en línea; mostrador, fiado, caja por turno y SUNAT dependen de aplicaciones de terceros; el costo crece con cada aplicación | Mostrador físico de primera, con fiado, caja y venta sin internet incluidos; automatizaciones sin pagar aplicaciones aparte |
| **Odoo** | Módulos conectados entre áreas; código abierto; Studio para adaptar sin programar | Según reseñas: el costo real sube por la personalización y el socio; las actualizaciones rompen lo personalizado; permisos difíciles; a una pyme le sobra la mayor parte ([G2](https://www.g2.com/products/odoo/reviews), [Capterra](https://www.capterra.com/p/135618/Odoo/reviews/?rating=2), [análisis de fallas](https://ventor.tech/odoo/why-odoo-works-for-thousands-but-failed-for-you)) | Personalización como configuración versionada que **nunca se rompe al actualizar** (un solo código para todos); permisos por plantilla y monto, ya hechos |
| **Salesforce** | Objetos y campos propios, **Flow** y eventos de plataforma: el mejor modelo de "datos a la medida + automatización" | Límites por edición (objetos, campos y eventos solo en planes caros); costo por usuario alto; Flow "solo es tan seguro como quien lo construye" ([precios de plataforma](https://www.salesforce.com/ca/editions-pricing/platform/), [Professional Edition](https://www.salesforceben.com/what-is-salesforce-professional-edition/), [costos de automatización](https://www.activepieces.com/blog/salesforce-automation-tools-costs-and-options-2026)) | Campos propios y reglas en el paquete base, con plantillas probadas por rubro y límites de seguridad que impiden romper el negocio |
| **ServiceNow** | Motor de flujos de trabajo maduro, asíncrono y auditable ([Flow Designer](https://www.servicenow.com/docs/r/zurich/application-development/flow-designer.html)) | Pensado para grandes empresas; los flujos se vuelven difíciles de mantener con el tiempo ([experiencia de uso](https://www.getint.io/blog/flow-designer-challenges-servicenow)) | Reglas simples de leer ("cuando… si… entonces…"), con historial de cada ejecución y explicación en español |
| **Dynamics 365 Business Central** | Procesos empresariales integrados con finanzas | La versión base no cubre impuestos ni facturación de América Latina: depende de localizaciones de socios ([AlfaPeople](https://alfapeople.com/?p=79521)) | Nacido en el Perú: SUNAT, Nuevo RUS, Yape y Plin, boleta y ticket desde el diseño |
| **SAP Business One** | Profundidad funcional y trazabilidad | Implementación de US$ 15 000 a 150 000 o más, según reseñas y competidores; depende del socio ([Capterra](https://capterra.com/p/214667/SAP-Business-One/reviews/), [costos](https://erpresearch.com/en-gb/sap-business-one-cost)) | Trazabilidad de nivel ERP (movimientos que no se borran, auditoría) sin implementación: listo en minutos |
| **Bsale, Alegra y Xelera** (región) | Facturación electrónica SUNAT, stock y precio de pyme ([Bsale](https://www.capterra.com/p/196368/Bsale/), [Alegra](https://www.guiadesoftware.com/software/alegra), [Xelera](https://www.revistaeconomia.com/?p=143398)) | Sistemas de gestión: registran, pero no automatizan, no se adaptan ni conectan más allá de lo básico | Las cuatro capacidades de plataforma (eventos, reglas, campos propios, API) que ninguno ofrece a este precio |

## Ventajas que DARREV debe demostrar con números

| Ventaja | Medida | Cómo se comprueba |
|---|---|---|
| Empieza solo | Primera venta en menos de 15 minutos desde el registro | Recorrido cronometrado y piloto |
| Nunca se detiene | Vende sin internet y sube cada venta una sola vez | Recorrido con la red cortada (ya existe) |
| Se adapta sin romperse | Un campo o una regla nueva sin programar, en menos de 2 minutos, y sobrevive a cada actualización | Prueba de uso y pruebas automáticas |
| Avisa y actúa | Cada regla deja un historial legible de qué pasó y por qué | Pruebas del motor de reglas |
| Se conecta | API pública y webhooks firmados con reintentos | Pruebas de contrato |
| Responde rápido | 95 % de las respuestas en menos de 300 ms con un celular modesto | Medición en producción (Loop de producción) |
| Cuesta como pyme | Paquete desde S/ 59 al mes, sin implementación | Precios configurables (Loop 13) |

## Errores que evitamos

Los tres que señaló el dueño, aplicados:

1. **Muchos productos sin arquitectura común:** cada rubro es configuración sobre un núcleo único, nunca un código aparte.
2. **Querer todo SAP, Salesforce y Shopify de entrada:** solo las cuatro capacidades de plataforma, en su versión mínima útil.
3. **Innovación de vitrina:** cada pieza resuelve un problema medido; la inteligencia artificial entra donde ahorra trabajo real (configurar con palabras, explicar un faltante), no como adorno.
