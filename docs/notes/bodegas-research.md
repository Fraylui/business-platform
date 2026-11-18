Primera investigación de requerimientos para [[project-darrev]], hecha el 2026-11-15 por encargo del usuario ("tú buscas en internet y te ordenas"). Elegí empezar por **bodegas** (sector Commerce). No puedo ver videos; leo páginas y resultados de búsqueda. Las cifras son de prensa, gremios y proveedores: tratarlas como orientación, no como censo.

**Mercado:** ~512–535 mil bodegas en el Perú (Asociación de Bodegueros; 41% Lima, 59% provincias); 75% de las compras de consumo masivo pasan por bodegas; presión de tiendas de descuento y extorsión (5–6 mil cierres estimados en 2026).

**Cómo operan:**
- Pagos: 73% de las ventas en bodegas de Lima por Yape/Plin, 25% efectivo (Logiconsult 2026); 96% dispuesto a recibir pagos digitales (Lock by Dichter & Neira, mayo 2026); en provincia el uso es menor (sin cifra).
- Abastecimiento: 60% compra por más de dos canales (distribuidores, mayoristas, apps de fabricantes como Diadía de Alicorp y Nesmitra de Nestlé); 12% usa apps como canal principal; los bodegueros mayores prefieren al promotor presencial.
- Gestión: muchas siguen con cuaderno y no saben cuánto ganan por producto; solo ~28% de bodegas en provincias usaba alguna app de gestión (Xplora 2022); 50% tiene celular pero con poca memoria o mal plan de datos (proyecto Bodega Digital, Aprenda/BID Lab).
- Fiado: reconocido como ventaja de la bodega, pero **no encontré cifras** de cuántas fían ni cómo lo controlan → preguntar en campo.
- Venta suelta por kilo, cuarto, unidad y caja.

**Tributario (verificar en sunat.gob.pe antes de usar):** Nuevo RUS con tope S/ 96 000/año y categorías de hasta S/ 5 000 y S/ 8 000 al mes; guía antigua de SUNAT dice que ventas menores a S/ 5 no exigen boleta salvo pedido del cliente, con una boleta diaria que las agrupe; R.S. 000075-2026/SUNAT cambia reglas de emisión electrónica para quienes salen del RUS. Fuentes de terceros se contradicen.

**Competidores y precios de referencia:**
- Xelera POS (Lima, 2026): desde S/ 60/mes, prueba de 15 días, sin instalación ni permanencia; fiado por cliente, caja por turno, venta por kilo/cuarto/caja, inventario con costo, boletas y facturas electrónicas ilimitadas incluidas, **modo sin internet** (guarda en el equipo y sube al volver); apunta a bodegas, minimarkets, licorerías, ferreterías, ropa, pollerías, restaurantes, talleres de celulares. Es el competidor más parecido.
- Defontana POS: ~US$20 (2 usuarios), US$30 (4), US$50 (6) al mes sin IGV, implementación aparte.
- SumUp: sin cuota mensual, 3,39% + IGV por transacción, app POS gratis con catálogo e inventario.
- Treinta: app gratuita con planes de pago (~8.99/mes, moneda sin confirmar).
- Bsale (~1 500 clientes en Perú), Siigo POS, Alegra: precios no encontrados.

**Implicancias para el diseño (propuestas, no decisiones):** el modo de contingencia sin internet para vender ya es estándar del mercado (el competidor directo lo tiene) → reconsiderar "sin offline"; registrar Yape/Plin en un toque; fiado por cliente dentro de lo esencial o como primer complemento; venta suelta por peso/medida; debe funcionar en celulares Android modestos; la facturación electrónica incluida es parte de la oferta de la competencia; el precio de entrada del mercado ronda S/ 60/mes.

**Ronda 2026-11-18 (fuentes de terceros, sin confirmar en sunat.gob.pe):** Nuevo RUS sigue con categoría 1 (hasta S/ 5 000, cuota S/ 20) y categoría 2 (hasta S/ 8 000, cuota S/ 50); desde el 1-jun-2026 los nuevos inscritos en régimen de tercera categoría emiten electrónico desde el primer día (R.S. 000075-2026/SUNAT). Alegra POS: US$ 14.99/29.99/59.99/79.99 al mes según Software Advice (no confirmado para Perú). Sin resultados: cifras de fiado, precios de Bsale y Siigo, bodegas y conectividad de Huamanga.

**Falta investigar:** fiado (solo en campo; no hay cifras públicas), datos de Ayacucho/Huamanga (revisar ENAHO y Censo 2025 del INEI, PRODUCE), precios de Bsale/Siigo (cotización directa), y después los demás tipos de tienda (minimarket, bazar, ferretería, librería, distribuidora). Las 8 preguntas de visita a negocios quedan para el trabajo de campo del usuario.

**Fuentes:** peru-retail.com (abastecimiento, mayo 2026), df.cl/ripe (Yape/Plin 73%), revistaeconomia.com/?p=143398 (Xelera), comparasoftware.com/defontana-pos-peru, sumup.com/es-pe/precios, gestion.pe/noticias/bodegas, andina.pe (billeteras y formalización), orientacion.sunat.gob.pe (carpeta Nuevo RUS).
