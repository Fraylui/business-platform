# Loop 21: Mayoristas de mostrador

## Objetivo

Que una ferretería, un abarrotes mayorista del mercado o cualquier negocio que vende por volumen:
- **cobre menos desde cierta cantidad** sin hacer cuentas;
- **tenga precios especiales por tipo de cliente** (maestro de obra, bodeguero, revendedor);
- **haga proformas** y las convierta en venta con un toque.

Versión al cerrar: `v0.23.0`.

## Decisiones del dueño (2026-11-25)

- Primero el **mayorista de mostrador**. La distribuidora con reparto y cobranza en ruta queda para después.
- Precios **por cantidad en la ficha y por tipo de cliente** (opción 1). Se descartaron las listas con reglas al estilo Odoo, por confusas, y el solo descuento por tipo de cliente, porque no cubre el precio por cantidad.

Estudio con fuentes en `docs/notes/wholesale-research.md`.

## Enfoques considerados

| Enfoque | A favor | En contra |
|---|---|---|
| **1. Escalas en la ficha y tipos de cliente** (elegido) | Fácil de entender, cubre a la ferretería y al abarrotes y usa las presentaciones | No permite reglas por fecha o por categoría |
| 2. Listas con reglas, como Odoo | Muy flexible | Difícil de configurar, justo lo que se quiere evitar |
| 3. Solo % por tipo de cliente | Lo más rápido | No da el precio por cantidad, que es lo más usado |

## Qué entra en esta versión

### 1. Función activable

- Función nueva `WHOLESALE`, apagada por defecto. Se vende como el extra "Proformas y listas de precios" y se enciende desde `/panel`, como las demás (ADR 0009).
- Permisos nuevos: `PRICES_WHOLESALE_MANAGE` para crear escalas y tipos de cliente, y `QUOTES_CREATE` para hacer proformas. La caja no necesita permiso nuevo, porque el precio por mayor se aplica solo.

### 2. Precio por cantidad

- Va **por presentación**, porque cada presentación ya tiene su precio. Ejemplo: Unidad a S/ 5.00, desde 12 a S/ 4.50 y desde 50 a S/ 4.20. Caja de 24 a S/ 100, desde 5 cajas a S/ 95.
- **Hasta 3 escalas** por presentación.
- Cada escala tiene una cantidad mínima mayor que 1 y menor que la siguiente, y un precio menor que el de la escala anterior. Ninguna puede igualar ni superar el precio normal.
- Se cuenta la cantidad **de esa línea**. Dos líneas del mismo producto no se suman (decisión mía, por simplicidad; la caja ya junta las líneas iguales).

### 3. Tipos de cliente

- El negocio crea hasta 10 tipos, con nombre libre: "Maestro de obra", "Bodeguero", "Revendedor".
- Cada tipo tiene:
  - un **% menos sobre el precio normal**, de 0 a 50 %, para todo;
  - **precios fijos** opcionales en las presentaciones que elija, siempre menores o iguales al normal.
- En la ficha del cliente se elige su tipo, o ninguno.

### 4. En la caja

- Arriba de la venta aparece **"¿Para quién?"**: se busca al cliente en la lista. Es opcional. Si se elige, su tipo se aplica a todas las líneas y el mismo cliente se usa al fiar o al facturar, sin volver a buscarlo.
- Cada línea usa **el precio más bajo** entre:
  - el normal;
  - la escala por cantidad;
  - el precio del tipo de cliente.
  
  **No se suman descuentos** (decisión mía, para que el precio sea fácil de explicar).
- La línea muestra el precio normal tachado y por qué baja: "Desde 12 u." o "Precio Maestro de obra".
- Al subir la cantidad hasta una escala, el precio cambia en el momento.
- Mientras falten pocas unidades para la siguiente escala, la línea avisa: "Desde 12 u.: S/ 4.50". Así el cajero puede ofrecerla.
- El descuento manual del cajero se calcula sobre ese precio y sigue respetando su límite de descuento.

### 5. Qué se guarda

- El precio por mayor queda como `list_price_cents` de la línea. El precio cobrado nunca lo supera, así que se mantiene la regla `sale_line_price_not_raised`.
- Se agregan a la línea:
  - `normal_price_cents`;
  - `price_source`: `NORMAL`, `QUANTITY`, `CUSTOMER_TYPE` o `QUOTE`.
  
  Con eso Reportes muestra **cuánto se vendió a precio por mayor y cuánto menos se cobró frente al precio normal**.
- Los cambios de escalas y de tipos se guardan en un historial que no se borra, igual que `product_price_change`.

### 6. Sin internet

- Las escalas, los tipos de cliente y el tipo de cada cliente viajan en el catálogo del dispositivo.
- Al sincronizar, el servidor valida el precio visto con el historial del punto 5, igual que hoy valida el precio normal.

### 7. Proformas

- **Se arman como una venta**: los mismos productos y los mismos precios por mayor, con cliente opcional (de la lista, o nombre y celular).
- Tienen un **número correlativo por negocio** (P-000001) y **días de validez**. El valor por defecto es 7 y se cambia en Ajustes. Elegí 7 días porque los precios de la MYPE cambian seguido.
- **Estados:**
  - vigente;
  - vencida, que se calcula por la fecha;
  - convertida en venta;
  - anulada.
- **Compartir:**
  - Ticket o A4 para imprimir o guardar como PDF.
  - Botón de WhatsApp con el resumen listo.
  - El documento dice **"Proforma. No es comprobante de pago"**, el IGV incluido, la validez y los datos del negocio.
- **Convertir en venta:** se carga en la caja con un toque.
  - Si está vigente, se respetan los precios de la proforma. Si hoy algún precio es menor, se usa el menor.
  - Si está vencida, se usan los precios de hoy y la caja lo avisa.
  - La venta guarda de qué proforma viene.
- **No se aparta stock** (decisión mía). La caja avisa si falta stock al convertir, como ya lo hace.
- **Lista de proformas:** buscar por cliente o número, filtrar por estado y duplicar una para hacer otra.

### 8. Pantallas

- **Ficha del producto:** sección "Precio por cantidad" dentro de cada presentación. Solo aparece con `WHOLESALE` encendido.
- **Ajustes → Precios por mayor:** tipos de cliente, su % y sus precios fijos, y los días de validez de las proformas.
- **Clientes:** el tipo de cliente en la ficha y como filtro de la lista.
- **Caja:** "¿Para quién?", la etiqueta de precio en cada línea y el botón "Guardar como proforma".
- **Proformas:** su lista y su detalle, dentro de Ventas.

## Fuera de esta versión

- Reparto, pedidos de bodegas y cobranza en ruta (la distribuidora).
- Reglas por fecha, por categoría o por marca.
- Comisión para el maestro que trae clientes.
- Catálogo público con precios por mayor.
- Apartar stock con una proforma.

## Lo que haría fallar este loop aunque funcione

- Que configurar precios por mayor sea tan confuso como en Odoo.
- Que el cajero vea cambiar un precio y no sepa por qué.
- Que algún precio quede por encima del precio normal.
- Que una venta sin internet con precio por mayor se rechace al sincronizar.

## Cierre

- Pruebas del dominio, del servidor y del frontend para escalas, tipos, la elección del precio y las proformas.
- Recorrido en navegador `e2e/wholesale-journey.mjs`.
- `quality.cmd`, revisión de código y de seguridad, y `v0.23.0`.

## Lo que decide quien lo construye

- Los nombres de las tablas y de las rutas.
- Cómo se dibuja la sección de escalas, siguiendo `.interface-design/system.md`.
- En qué orden se entregan las partes. La sugerencia: escalas y caja; luego tipos de cliente; luego proformas.

## Resultado (2026-11-26)

Las 9 tareas del plan (`docs/loops/21-wholesale-plan.md`) están hechas. Recorrido `e2e/wholesale-journey.mjs`: 19 de 19 pasos, en computadora (1280 px) y celular (390 px), sin errores en consola.

**Decisiones tomadas al construir** (la lista completa está en el registro del plan):
- **Historial de precios por mayor:** guarda el precio que deja de valer, igual que el del precio normal. Así, una venta sin internet puede probar que vio un precio vigente en los 7 días anteriores.
- **Sin internet:**
  - Se acepta el precio de una escala o de un tipo de cliente que el negocio ofreció en esa semana.
  - También se acepta el precio normal de hoy, por si el equipo aún no tenía los precios por mayor.
  - Si al cliente le quitaron el tipo mientras el equipo estaba sin conexión, la venta queda `PRICE_UNKNOWN` y el dueño la registra a mano.
- **Separados y órdenes de trabajo** siguen a precio normal. El precio por mayor aplica en la caja y en las proformas.
- **El fiado y el comprobante** toman al cliente de la venta ("¿Para quién?") cuando no se elige otro.
- **Proformas:**
  - Guardan los nombres de producto y presentación tal como se ofrecieron.
  - Una proforma vencida se puede vender a precios de hoy. Solo una convertida o anulada da `QUOTE_NOT_OPEN`.
  - El precio de la proforma se busca por presentación y variante. Los productos que se agregan en la caja van a su precio de hoy.
  - Las ve quien puede vender o hacer proformas en esa sucursal. Anularlas pide `QUOTES_CREATE`.
  - La búsqueda toma "12", "000012" o "P-000012" como número; cualquier otro texto busca en el nombre y el celular.
  - No admiten productos varios ni descuentos a mano: el descuento se da al cobrar.
- **Reportes** dice cuánto se vendió a precio por mayor y cuánto se dejó de cobrar frente al precio normal.

**Revisión de seguridad** (la hice yo; no hubo un revisor aparte):
- **Proformas de otro negocio por su id:** cada negocio tiene su propia base y `BusinessAccess.enter` exige pertenecer al negocio.
- **Permisos:**
  - Crear y anular una proforma piden `QUOTES_CREATE` en la sucursal. Probado: un cajero sin ese permiso recibe 403.
  - Ver una proforma pide poder vender o hacer proformas en esa sucursal.
  - Convertirla pide `SALES_SELL`.
- **Un precio menor mandado desde el navegador:** el servidor calcula la escala, el tipo y la proforma. `seenPriceCents` solo se compara, y el descuento a mano sigue el límite del rol.
- **Convertir dos veces:** lo impiden tres cosas a la vez: `FOR UPDATE` sobre la proforma, `UPDATE … WHERE status = 'OPEN'` y el índice único `sale_quote_once`. Probado: la segunda conversión da `QUOTE_NOT_OPEN`.

**Pendientes menores:**
- Convertir una proforma no exige poder vender en la sucursal donde se hizo.
- La lista de proformas recorta a 100 antes de filtrar por sucursal.
- "Guardar como proforma" pierde en silencio un descuento hecho a mano.
