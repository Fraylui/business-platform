# Loop 23 Comida: plan de trabajo

> **Para quien lo ejecute:** usar superpowers:executing-plans (o subagent-driven-development). Los pasos usan casillas `- [ ]`.

**Objetivo:** que pollerías, menús, juguerías y cafeterías atiendan por mesa o para llevar, manden a cocina, cobren toda la cuenta o por platos, vendan el menú del día y conozcan el costo de cada plato. Cada pieza se enciende por separado y cada regla es un ajuste.

**Arquitectura:**
- **La cuenta** (`table_order`) vive en `sales`, como las proformas. Al cobrarla, cada parte pasa por `SaleUseCases.sell` con un campo nuevo `tableOrder`, de modo que caja, comprobantes y comisiones no cambian.
- **La receta** vive en `inventory`. `SaleStockUseCases.withdraw` descuenta sus insumos cuando el producto tiene receta, y el costo de la venta pasa a ser la suma de los insumos. Así Márgenes funciona sin cambios.
- **La cocina** se entera por el canal en vivo del Loop 15 (`LiveChannel`), que solo manda el tipo de evento y la sucursal.

**Tecnología:** Spring Boot con JDBC y Flyway (migraciones `db/tenant`), Next.js con React y pruebas de Vitest, y recorridos con Playwright en `frontend/e2e`.

**Diseño:** `docs/loops/23-food.md`, que se lee junto a este plan. Estudio: `docs/notes/food-research.md`.

## Reglas globales

- **Unidades:** dinero en céntimos (`long`). Cantidades en milésimas (`ONE = 1000`), como en la venta.
- **Capacidades nuevas** en `BusinessCapability`, todas gratis (`paid()` no cambia): `TABLE_SERVICE`, `TAKEAWAY_ORDERS`, `KITCHEN_SCREEN`, `KITCHEN_TICKET` y `RECIPES`. El menú del día usa `COMBOS`, que ya existe.
- **Permisos nuevos:**
  - `TABLES_SERVE`: administrador `ALL`, encargado `BRANCH`, vendedor `BRANCH`.
  - `KITCHEN_VIEW`: administrador `ALL`, encargado `BRANCH`.
  - Roles sugeridos nuevos: "Mozo" (`TABLES_SERVE` `BRANCH`) y "Cocina" (`KITCHEN_VIEW` `BRANCH`).
- **Ajustes de comida (`food_settings`, una fila por negocio):**
  - `stock_moment`: `ON_CHARGE` | `ON_KITCHEN`. Por defecto `ON_CHARGE`.
  - `split_bill`: por defecto `true`.
  - `open_orders_at_close`: `WARN` | `BLOCK`. Por defecto `WARN`.
  - `takeaway_name`: `NEVER` | `OPTIONAL` | `ALWAYS`. Por defecto `OPTIONAL`.
- **Números:**
  - Cuenta: `C-000001` (`"C-%06d"`), con contador por negocio.
  - Para llevar: número del día por sucursal (1, 2, 3…), que vuelve a 1 cada día (zona `America/Lima`).
- **Límites:**
  - Hasta 60 mesas por sucursal, con nombre de hasta 30 letras, único en la sucursal.
  - Nota por plato de hasta 120 letras.
  - Hasta 150 líneas por cuenta.
  - Hasta 30 insumos por receta.
  - Hasta 6 grupos por menú y 12 opciones por grupo.
- **Recetas:**
  - Un producto con receta no tiene stock propio, ni lotes, ni series.
  - Un insumo no puede ser otro producto con receta.
  - Un servicio no lleva receta.
- **Textos y pruebas:**
  - Textos visibles en español, con el sistema de `.interface-design/system.md`.
  - Pruebas: solo las del módulo tocado en cada tarea. La suite completa y `quality.cmd`, una vez, en la tarea 10.
- **Maven:** con `JAVA_HOME=/c/Program Files/Java/jdk-25.0.2`.

## Normas que se aplican en este loop

| Norma | Qué exige aquí | Dónde se cumple |
|---|---|---|
| **ISO/IEC 25010** | Exactitud: el costo de un plato es la suma de sus insumos; dividir la cuenta no pierde ni duplica platos | `dishCostIsSumOfIngredients` (tarea 3), `splitChargesEachLineOnce` (tarea 6) |
| **ISO/IEC 27001 y 27002** | Acceso por sucursal (5.15, 8.3) y registro (8.15) | `TABLES_SERVE` y `KITCHEN_VIEW` por sucursal; eventos `order.*` |
| **OWASP API Security Top 10** | API1 (cuenta de otra sucursal por id), API5 (mozo que cobra sin permiso), API6 (cobrar dos veces) | Pruebas de la tarea 6 |
| **OWASP ASVS** | V5 validación de límites y V11 lógica (no cobrar líneas anuladas ni ya cobradas) | Validación en servidor y CHECK en la base |
| **WCAG 2.2 AA** | Controles de 44 px, foco visible y estados dichos en texto y no solo con color | Tareas 8 y 9 |

## Puntos que revisar (más probables primero)

1. **Dos mozos suman a la misma cuenta a la vez:** `SELECT … FOR UPDATE` sobre `table_order` en cada cambio. Se prueba en la tarea 5 (`concurrentRoundsKeepAllLines`).
2. **Cobrar la misma línea dos veces al dividir:** la línea pasa de `OPEN` a `CHARGED` con `UPDATE … WHERE status = 'OPEN'`. Si cambia menos filas de las pedidas, `CONFLICT`. Se prueba en la tarea 6 (`chargingTwiceIsConflict`).
3. **Insumo sin stock:** respeta "vender sin stock" de la venta. Si no está permitido, el plato no se cobra y el mensaje nombra el insumo. Se prueba en la tarea 3 (`missingIngredientNamesIt`).
4. **Descontar al mandar a cocina y otra vez al cobrar:** con `ON_KITCHEN`, la venta no vuelve a descontar las líneas ya descontadas. Se prueba en la tarea 6 (`kitchenMomentTakesStockOnce`).
5. **Mesa ocupada:** abrir una segunda cuenta en una mesa con una cuenta abierta da `CONFLICT` y devuelve la cuenta existente. Se prueba en la tarea 5 (`tableHoldsOneOpenOrder`).

---

### Tarea 1: Rubros, capacidades, permisos y ajustes

**Archivos:**
- Crear:
  - `backend/src/main/resources/db/tenant/V41__create_food.sql`, solo con `food_settings` y su fila por defecto. Las demás tablas van en las tareas que las usan, en V42 en adelante.
  - Rubros en `business-categories/restaurant.json`, `chicken-shop.json` y `juice-bar.json`. Grupo "Comida". Capacidades:
    - Restaurante: `TABLE_SERVICE`, `TAKEAWAY_ORDERS`, `KITCHEN_TICKET`, `COMBOS`, `EXPIRY_TRACKING` y `WEIGHT_AND_MEASURE`.
    - Pollería: las mismas, sin `COMBOS`.
    - Juguería: `TAKEAWAY_ORDERS`, `EXPIRY_TRACKING` y `WEIGHT_AND_MEASURE`.
    - `RECIPES` y `KITCHEN_SCREEN` vienen apagadas.
  - `sales/domain/FoodModels.java`, con `FoodSettings(StockMoment stockMoment, boolean splitBill, OpenOrdersAtClose openOrdersAtClose, TakeawayName takeawayName)` y sus enums.
- Modificar:
  - `category/domain/BusinessCapability.java`.
  - `team/Permission.java`.
  - `team/domain/RoleTemplate.java`, con los roles "Mozo" y "Cocina".
- Endpoints: `GET` y `PUT /api/food/settings`. Cambiarlos exige `BUSINESS_CONFIGURE`.
- Pruebas:
  - `category/BusinessCategoriesTests` (los tres rubros cargan).
  - `team/AccessRulesTests` (permisos y roles).
  - `sales/FoodSettingsTests`: `defaultsServeWithoutTouching`, `onlyConfiguratorChangesSettings`.

- [ ] Escribir las pruebas y verlas fallar.
- [ ] Implementar hasta que pasen: `./maven.cmd test -Dtest='BusinessCategoriesTests,AccessRulesTests,FoodSettingsTests'`.
- [ ] Commit `feat(food): food categories, abilities, roles and settings`.

### Tarea 2: Mesas por sucursal

**Archivos:**
- Crear:
  - `V42__create_dining_tables.sql`, con `dining_table (id, branch_id, name ≤ 30, position int, active, UNIQUE(branch_id, lower(name)))`.
  - `sales/application/DiningTableUseCases.java`.
  - `sales/adapter/in/DiningTableController.java`.
  - `sales/adapter/out/JdbcDiningTableStore.java`.
- Endpoints:
  - `GET /api/branches/{branchId}/tables`: lista con estado `FREE` | `OPEN` | `TO_CHARGE`, minutos ocupada y nombre del mozo. El estado sale de la cuenta abierta de la tarea 5; hasta entonces, todas `FREE`.
  - `PUT /api/branches/{branchId}/tables`: reemplaza nombres y orden y desactiva las quitadas. Una mesa con cuenta abierta no se quita (`CONFLICT TABLE_IN_USE`). Exige `BUSINESS_CONFIGURE`.
- Al encender `TABLE_SERVICE`, cada sucursal sin mesas recibe "Mesa 1" a "Mesa 6".
- Sin `TABLE_SERVICE`: `FORBIDDEN TABLES_NOT_ENABLED`, como `APPOINTMENTS_NOT_ENABLED`.

**Pruebas** (`DiningTableTests`): `sixTablesByDefault`, `namesAreUniquePerBranch`, `atMostSixtyTables`, `otherBranchTablesAreNotFound`, `notEnabledIsForbidden`.

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): dining tables per branch`.

### Tarea 3: Recetas y costo por plato

**Archivos:**
- Crear:
  - `V43__create_recipes.sql`, con `recipe_line (product_id, ingredient_id, variant_id NULL, quantity bigint > 0, position)`, PK `(product_id, ingredient_id, variant_id)`.
  - `inventory/domain/RecipeRules.java`.
  - `inventory/application/RecipeUseCases.java`.
- Modificar:
  - `inventory/application/SaleStockUseCases.withdraw`: si el producto tiene receta, por cada insumo llama a `StockMoves` con cantidad `quantity × línea / ONE`. Usa la misma operación y `allowShortage`, y devuelve `Withdrawn(sum of costs, max shortage)`.
  - `takeBack`: hace lo inverso para devoluciones y anulaciones.
  - `SaleStock.Sellable`: suma `boolean recipe`.
- Endpoints:
  - `GET /api/products/{id}/recipe`: insumos, cantidad, costo de cada uno y costo total; los costos solo con `COST_VIEW`.
  - `PUT /api/products/{id}/recipe`: exige `PRODUCT_MANAGE` y `RECIPES`.
- Errores:
  - `RECIPE_WITH_STOCK` si el producto tiene stock.
  - `RECIPE_NESTED`.
  - `RECIPE_ON_SERVICE`.

**Pruebas:**
- `RecipeRulesTests`: `nestedRecipeIsRejected`, `atMostThirtyIngredients`.
- `RecipeStockTests`:
  - `sellingDishTakesIngredients`.
  - `dishCostIsSumOfIngredients`: 0,25 pollo a S/ 20,00 y 0,15 kg de papa a S/ 3,00 dan S/ 5,45.
  - `missingIngredientNamesIt`: el mensaje incluye el nombre del insumo.
  - `returnPutsIngredientsBack`.
  - `marginsShowDishProfit`.

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): recipes take their ingredients and give the dish cost`.

### Tarea 4: Menú del día y "Agotado hoy"

**Archivos:**
- Crear:
  - `V44__create_combos.sql`:
    - `combo_group (id, product_id, name ≤ 40, position, required boolean)`.
    - `combo_option (id, group_id, product_id, position)`.
    - `sold_out_today (branch_id, product_id, day date, PK(branch_id, product_id, day))`.
  - `inventory/application/ComboUseCases.java`.
- Reglas:
  - **Combo:** es un producto con grupos. Se vende al precio del combo y cada opción elegida descuenta su propio stock o su receta, sin precio propio. El costo es la suma de las opciones.
  - **Línea de venta:** `LineRequest` suma `List<UUID> comboChoices`, una opción por grupo requerido (`COMBO_CHOICE_MISSING`).
  - **Agotado hoy:**
    - `PUT` o `DELETE /api/branches/{b}/sold-out/{productId}`, con `TABLES_SERVE` o `SALES_SELL` en la sucursal.
    - El catálogo de venta y el de mesas ocultan el producto y la opción ese día.
    - Vender algo agotado da `SOLD_OUT_TODAY`.

**Pruebas** (`ComboTests`): `menuTakesEachChoice`, `requiredGroupNeedsChoice`, `comboCostIsSumOfChoices`, `soldOutHidesOnlyToday`, `soldOutBlocksSale`.

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): daily menu with choices and sold out today`.

### Tarea 5: La cuenta (pedido abierto) y la cocina

**Archivos:**
- Crear:
  - `V45__create_table_orders.sql`:
    - `order_counter`.
    - `table_order (id, number, branch_id, table_id NULL, takeaway_number int NULL, customer_name ≤ 60 NULL, waiter_id, status OPEN|CLOSED|VOID, opened_at, closed_at)`, con índice único parcial `(table_id) WHERE status='OPEN'`.
    - `table_order_line (id, order_id, round int, product_id, variant_id, presentation_id, quantity, unit_price_cents, combo_choices uuid[], note ≤ 120, status OPEN|CHARGED|VOID, kitchen_status PENDING|READY|SERVED, stock_taken boolean, sale_id NULL, void_reason ≤ 120)`.
  - `sales/domain/TableOrderModels.java` y `TableOrderRules.java`.
  - `sales/application/TableOrderUseCases.java`.
  - `sales/adapter/in/TableOrderController.java`.
  - `sales/adapter/out/JdbcTableOrderStore.java`.
- Endpoints (todo con `TABLES_SERVE` en la sucursal, salvo la cocina):
  - `POST /api/orders`: `{branchId, tableId | takeaway: true, customerName}`. Si la mesa ya está ocupada, `CONFLICT TABLE_TAKEN` con el id de la cuenta abierta.
  - `POST /api/orders/{id}/rounds`: `{lines:[{productId, variantId, presentationId, quantity, comboChoices, note}]}`. Crea una ronda nueva y publica `order.round` en el canal en vivo.
    - Con `ON_KITCHEN`, descuenta el stock aquí (`stock_taken = true`, operación = id de la línea).
    - Con `KITCHEN_TICKET`, devuelve la comanda para imprimir.
  - `POST /api/orders/{id}/lines/{lineId}/void`: `{reason, cooked}`. Si `stock_taken` y `!cooked`, devuelve el stock; si `cooked`, lo registra como pérdida con `MovementType.LOSS` y el motivo.
  - `POST /api/orders/{id}/move`: `{tableId}`, para cambiar de mesa.
  - `GET /api/orders/{id}` y `GET /api/branches/{b}/orders?status=OPEN`.
  - Cocina:
    - `GET /api/branches/{b}/kitchen`: rondas con líneas `PENDING`, la más antigua primero. Exige `KITCHEN_VIEW`.
    - `POST /api/orders/{id}/rounds/{round}/ready`: publica `order.ready`.
- Precios: los mismos de la venta (`SaleRules`), también el precio por tipo de cliente si `WHOLESALE` está activo.

**Pruebas** (`TableOrderTests`):
- `tableHoldsOneOpenOrder`.
- `concurrentRoundsKeepAllLines`: 2 hilos con 3 líneas cada uno dan 6 líneas.
- `takeawayNumberRestartsEachDay`.
- `kitchenSeesOldestFirst`.
- `kitchenMomentTakesStockAtSend`.
- `voidCookedIsLoss`.
- `voidUncookedReturnsStock`.
- `otherBranchOrderIsNotFound`.
- `waiterWithoutPermissionIsForbidden`.
- `takeawayNameRequiredWhenAlways`.

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): open orders by table or takeaway, rounds and kitchen`.

### Tarea 6: Precuenta y cobro, toda o por platos

**Archivos:**
- Modificar:
  - `sales/domain/SaleModels.SaleRequest`: suma `TableOrderCharge tableOrder` (`record TableOrderCharge(UUID orderId, List<UUID> lineIds)`). Mantener los constructores cortos que ya existen.
  - `SaleUseCases.sell`: si `tableOrder != null`:
    - Bloquea la cuenta y arma las líneas de venta desde las de la cuenta, ignorando `lines` del pedido.
    - Salta el retiro de stock en las líneas con `stock_taken`.
    - Marca las líneas `CHARGED` con `sale_id`, todo en la misma transacción.
    - Cuando no quedan líneas `OPEN`, cierra la cuenta.
    - Con `split_bill = false`, exige todas las líneas abiertas (`SPLIT_NOT_ALLOWED`).
  - `attendedBy` de cada línea = mozo de la cuenta, para que las comisiones del Loop 9 lo cuenten.
  - Cierre de caja (`cash`): cuenta las cuentas abiertas de la sucursal. Con `WARN` lo devuelve en la respuesta; con `BLOCK` da `CONFLICT OPEN_ORDERS`.
- Endpoint: `GET /api/orders/{id}/bill`, la precuenta con líneas abiertas, subtotal y el texto **"Precuenta. No es comprobante de pago."**

**Pruebas** (`TableOrderChargeTests`):
- `chargeWholeOrderClosesIt`.
- `splitChargesEachLineOnce`: dos cobros, cada línea en una sola venta, y la suma de las ventas igual al total.
- `chargingTwiceIsConflict`.
- `voidLineCannotBeCharged`.
- `kitchenMomentTakesStockOnce`.
- `waiterWithoutSalesSellCannotCharge`.
- `splitNotAllowedNeedsAllLines`.
- `closingCashWithOpenOrdersWarnsOrBlocks`.

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): pre-bill and charging whole or by dish`.

### Tarea 7: Ventas por mozo e IGV de restaurantes

**Archivos:**
- Modificar `report`: nueva sección "Por mozo", con mozo, cuentas, platos y total del período, solo si `TABLE_SERVICE` está activo. Con `REPORT_VIEW` `OWN` se ve solo a sí mismo.
- Modificar la guía de Ajustes (`frontend/src/components/settings/`): si el rubro es de comida y el plan de IGV es `GENERAL`, mostrar el aviso **"Tu negocio podría pagar IGV reducido (8 % + 2,5 % de IPM en 2026; 12 % desde 2027) si es MYPE de restaurantes. Confírmalo con tu contador."**, con el botón "Usar tasa reducida", que fija `MYPE_REDUCED`.

**Pruebas:**
- `ReportWaiterTests`: `salesByWaiter`, `ownScopeSeesOnlyOwn`.
- En el frontend, la prueba del aviso: aparece solo en rubros de comida con plan `GENERAL`.

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): sales by waiter and reduced VAT hint`.

### Tarea 8: Pantallas de mesas, cuenta y cocina

**Archivos:**
- Crear:
  - `frontend/src/app/mesas/page.tsx`.
  - `frontend/src/app/cocina/page.tsx`.
  - `frontend/src/components/food/`:
    - `table-grid.tsx`: tarjetas grandes con estado en texto y minutos.
    - `order-sheet.tsx`: buscar plato, cantidad, nota, opciones del menú, ronda y "Mandar a cocina".
    - `kitchen-board.tsx`: alto contraste, tarjetas por ronda y botón "Listo" de 44 px o más.
    - `takeaway-list.tsx`.
  - `frontend/src/domain/food.ts`, con las cuentas de precios y totales y sus pruebas.
- Modificar:
  - El menú lateral (`components/shell`): "Mesas" con `TABLE_SERVICE` o `TAKEAWAY_ORDERS`, y "Cocina" con `KITCHEN_SCREEN` y `KITCHEN_VIEW`.
  - `lib/api-contract.ts`.
- Comportamiento:
  - **Tiempo real:** al recibir `order.round` u `order.ready` del canal en vivo, se recarga la lista.
  - **"Listo":** el mozo ve una marca en su mesa.
  - **Meta de velocidad:** un pedido de 4 platos en menos de 20 s en un celular modesto. Búsqueda con los platos frecuentes arriba.

**Pruebas:** Vitest para `food.ts`, `table-grid` (estado dicho en texto) y `order-sheet` (opción requerida del menú).

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): tables, order and kitchen screens`.

### Tarea 9: Cobro dividido, impresos y ajustes en pantalla

**Archivos:**
- Crear:
  - `components/food/charge-split.tsx`: marcar platos y cobrar con la caja de siempre (`components/sale`), mandando `tableOrder`.
  - `components/food/kitchen-ticket.tsx` y `pre-bill.tsx`, con los botones de `components/ui/print-buttons.tsx` en 80 mm.
  - `components/settings/food-settings.tsx`: las funciones y los ajustes de la tabla del diseño, más los nombres de las mesas.
  - `components/inventory/recipe-editor.tsx`, en la ficha del producto, con el costo por plato.
  - `components/inventory/combo-editor.tsx`, para el menú del día.
- Modificar: el aviso de cuentas abiertas al cerrar la caja (`components/cash`).

**Pruebas:** Vitest para `charge-split` (no deja cobrar líneas ya cobradas), `recipe-editor` (total) y `food-settings` (valores por defecto).

- [ ] Pruebas en rojo, implementar y pruebas en verde. Commit `feat(food): split charge, kitchen ticket, pre-bill and food settings`.

### Tarea 10: Recorrido, calidad y cierre

- [ ] Escribir `frontend/e2e/food-journey.mjs`, que recorre:
  1. Registro con el rubro Pollería.
  2. Encender `RECIPES` y `KITCHEN_SCREEN`.
  3. Insumos con stock y un plato con receta.
  4. Un menú del día.
  5. Abrir la Mesa 1 y mandar 2 rondas.
  6. La cocina marca "Listo".
  7. Precuenta.
  8. Cobro dividido en 2 ventas.
  9. Stock de insumos descontado.
  10. "Agotado hoy" oculta el plato.
  11. Un "para llevar" con número 1.
  12. Ventas por mozo en Reportes.
- [ ] Cerrar Java, Postgres y Next sobrantes. Correr la suite completa y `quality.cmd` solos.
- [ ] Revisión de código y de seguridad de la rama. Arreglar lo importante.
- [ ] Escribir los resultados:
  - Cifras en `docs/notes/next-session.md`.
  - Decisiones en `docs/loops/23-food-decisions.md`.
  - Entrada en `CHANGELOG.md`.
- [ ] Unir a `main` con avance rápido y poner la etiqueta `v0.25.0`.
