# Loop 21 Mayoristas: plan de trabajo

> **Para quien lo ejecute:** usar superpowers:executing-plans (o subagent-driven-development). Los pasos usan casillas `- [ ]`.

**Objetivo:** precios por cantidad, tipos de cliente con su precio y proformas convertibles en venta, como función `WHOLESALE`.

**Arquitectura:**
- Las reglas de precio puras van en `wholesale/domain/WholesaleRules` (Java) y se reflejan en `frontend/src/domain/wholesale.ts`.
- La venta ya separa precio de lista y precio cobrado. El precio por mayor pasa a ser el precio de lista de la línea, y además se guardan el precio normal y su origen.
- Las proformas viven en `sales`, junto a ventas y órdenes de trabajo.

**Tecnología:** Spring Boot con JDBC y Flyway (migraciones `db/tenant`), Next.js con React y pruebas de Vitest, y recorridos con Playwright en `frontend/e2e`.

**Diseño:** `docs/loops/21-wholesale.md`, que se lee junto a este plan.

## Reglas globales

- Dinero en céntimos (`long`). Cantidades en milésimas en la venta (`ONE = 1000`). Las cantidades mínimas de las escalas se guardan en unidades enteras de la presentación.
- Ningún precio por mayor puede ser mayor que el precio normal. Se mantiene `sale_line_price_not_raised`.
- Hasta 3 escalas por presentación. Hasta 10 tipos de cliente. El % va de 0 a 50.
- La validez de las proformas es de 7 días por defecto, y se acepta de 1 a 90.
- El texto de la proforma lleva, exacto: "Proforma. No es comprobante de pago".
- `WHOLESALE` es un extra pagado (`paid() == true`) y viene apagado.
- Nombres y apellidos siempre separados (`docs/notes/rule-separate-fields.md`). Los textos visibles van en español.
- Pruebas: en cada tarea, solo las del módulo tocado. La suite completa y `quality.cmd` se corren una vez, en la tarea 9.

## Normas que se aplican en este loop

Son las del documento maestro (`docs/source/01-master-document.md`, normas y marcos), llevadas a lo concreto:

| Norma | Qué exige aquí | Dónde se cumple |
|---|---|---|
| **ISO/IEC 12207** (ciclo de vida) | Requisito → diseño → plan → pruebas → revisión → versión, con rastro en git | Diseño y plan aprobados; un commit por tarea; tarea 9 |
| **ISO/IEC 29148** (requisitos) | Requisitos verificables, cada uno con su prueba | Cada regla del diseño tiene una prueba con nombre en este plan |
| **ISO/IEC 25010** (calidad) | Exactitud funcional, usabilidad, fiabilidad sin internet y mantenibilidad | Reglas puras con pruebas; mismo resultado en Java y en el frontend; recorrido en navegador |
| **ISO/IEC 27001 y 27002** (seguridad) | Control de acceso (5.15, 8.3), registro de cambios (8.15), desarrollo seguro (8.25 a 8.29) | Permisos nuevos; historial `wholesale_price_change` que solo admite agregar; revisión de seguridad en la tarea 9 |
| **OWASP API Security Top 10** | API1 (ver datos de otro negocio por id), API3 (campos que el cliente no debe fijar), API5 (permiso por función), API6 (abuso del flujo) | El precio siempre lo calcula el servidor; proformas aisladas por negocio; `QUOTES_CREATE` y `PRICES_WHOLESALE_MANAGE`; una proforma se convierte una sola vez |
| **OWASP ASVS** | V4 control de acceso, V5 validación de entradas, V11 lógica de negocio (límites: 3 escalas, 10 tipos, 0 a 50 %, 1 a 90 días) | Validación en el servidor y CHECK en la base, no solo en pantalla |
| **Ley 29733** (datos personales) | Pedir solo lo necesario en la proforma: nombre y celular, opcionales | Sin documento obligatorio; con los mismos permisos de Clientes |
| **WCAG 2.2 AA** | Contraste, foco visible, controles de 44 px y precio tachado también dicho en texto | Tareas 7 y 8; revisión en el recorrido |

## Puntos que revisar (más probables primero)

1. **Venta sin internet con un precio por mayor que cambió después:** debe aceptarse si ese precio estuvo vigente en los días anteriores. Se prueba en la tarea 3 (`offlineSaleKeepsWholesalePriceSeenBeforeChange`).
2. **Se cambia el cliente en "¿Para quién?" con líneas ya cargadas:** todas las líneas se recalculan. Se prueba en la tarea 6 (`changingCustomerRepricesEveryLine`).
3. **Se borra un tipo de cliente que tienen clientes asignados:** esos clientes quedan sin tipo y las ventas pasadas no cambian. Se prueba en la tarea 2 (`deletingTypeLeavesCustomersWithoutType`).
4. **Se convierte una proforma vigente cuyo precio bajó hoy:** se usa el precio menor. Se prueba en la tarea 5 (`convertingUsesLowerOfQuotedAndToday`).
5. **Cantidad con decimales (kilos o metros) frente a una escala en unidades enteras:** 11,5 m no alcanza la escala "desde 12". Se prueba en la tarea 1 (`fractionalQuantityBelowTierKeepsNormal`).

---

### Tarea 1: Reglas de precio, función y tablas

**Archivos:**
- Crear: `backend/src/main/resources/db/tenant/V37__wholesale_prices.sql`
- Crear: `backend/src/main/java/com/businessplatform/wholesale/domain/WholesaleModels.java` y `WholesaleRules.java`
- Modificar: `category/domain/BusinessCapability.java` (agregar `WHOLESALE` y sumarlo a `paid()`) y `team/Permission.java` (agregar `PRICES_WHOLESALE_MANAGE` y `QUOTES_CREATE`)
- Prueba: `backend/src/test/java/com/businessplatform/wholesale/domain/WholesaleRulesTests.java`

**Interfaces que deja:**
- `record PriceTier(long minQuantity, long priceCents)`
- `record CustomerType(UUID id, String name, int percentOff, Map<UUID, Long> fixedPrices)`: las llaves de `fixedPrices` son el id de la presentación.
- `enum PriceSource { NORMAL, QUANTITY, CUSTOMER_TYPE, QUOTE }`
- `record PricedLine(long priceCents, PriceSource source, String label)`: `label` es "Desde 12 u.", "Precio Maestro de obra" o `null`.
- `static void WholesaleRules.validateTiers(long normalPriceCents, List<PriceTier> tiers)`: lanza `DomainException` UNPROCESSABLE con `TOO_MANY_TIERS`, `TIER_QUANTITY` o `TIER_PRICE`.
- `static PricedLine WholesaleRules.bestPrice(long normalPriceCents, UUID presentationId, List<PriceTier> tiers, long quantityThousandths, CustomerType type)`: `type` puede ser `null`.
- `static void WholesaleRules.validateType(String name, int percentOff, Map<UUID, Long> fixedPrices, Map<UUID, Long> normalPrices)`

**Tabla de la migración V37:**
- `presentation_price_tier (presentation_id FK CASCADE, min_quantity bigint > 1, price_cents >= 0, PK (presentation_id, min_quantity))`
- `customer_type (id, name, percent_off int 0..50)`, con índice único por `lower(name)`.
- `customer_type_price (customer_type_id FK CASCADE, presentation_id FK CASCADE, price_cents, PK)`
- `customer.customer_type_id uuid NULL REFERENCES customer_type ON DELETE SET NULL`
- `sale.customer_id uuid NULL REFERENCES customer`
- `sale_line.normal_price_cents bigint NULL` y `sale_line.price_source text NOT NULL DEFAULT 'NORMAL'`, con CHECK en los cuatro valores.
- `wholesale_price_change (id, product_id, presentation_id, customer_type_id NULL, price_cents, changed_at)`: solo admite agregar filas, con los mismos disparadores `reject_ledger_change` que `product_price_change`.

- [ ] **Paso 1: escribir las pruebas que fallan** en `WholesaleRulesTests`:
  - `tierFromTwelveAppliesAtTwelve`: normal 500, escalas [(12,450),(50,420)], cantidad 12000 → `PricedLine(450, QUANTITY, "Desde 12 u.")`.
  - `elevenKeepsNormal`: cantidad 11000 → `(500, NORMAL, null)`.
  - `fractionalQuantityBelowTierKeepsNormal`: cantidad 11500 → `NORMAL`.
  - `fiftyUsesSecondTier`: cantidad 50000 → 420.
  - `typePercentRoundsDown`: normal 333, tipo 10 % → 299. Se calcula `normal * (100 - p) / 100` con división entera.
  - `typeFixedPriceBeatsPercent`: tipo 10 % con precio fijo 400 → 400 y la etiqueta "Precio Maestro de obra".
  - `lowestWinsNoStacking`: escala 450, tipo 10 % (450) y fijo 460 → 450. En un empate gana el orden NORMAL, QUANTITY, CUSTOMER_TYPE; aquí, QUANTITY.
  - `tierEqualToNormalRejected` → `TIER_PRICE`.
  - `tiersMustRiseInQuantityAndFallInPrice`: [(12,450),(10,440)] → `TIER_QUANTITY`; [(12,450),(50,460)] → `TIER_PRICE`.
  - `fourTiersRejected` → `TOO_MANY_TIERS`.
  - `minQuantityOneRejected` → `TIER_QUANTITY`.
  - `typePercentAboveFiftyRejected` → `TYPE_PERCENT`.
  - `typeFixedAboveNormalRejected` → `TYPE_PRICE`.
- [ ] **Paso 2:** `mvnw -q test -Dtest=WholesaleRulesTests`. Esperado: no compila o falla.
- [ ] **Paso 3:** implementar los modelos, las reglas, la migración V37, la función y los permisos.
- [ ] **Paso 4:** la misma corrida en verde, más `-Dtest=FlywayMigrationTests*`, si existe, o cualquier `*ApiTests` corto para comprobar que la migración aplica.
- [ ] **Paso 5:** commit `feat(wholesale): price rules, capability and tables`.

### Tarea 2: Configurar escalas, tipos y el tipo de cada cliente

**Archivos:**
- Crear en `backend/src/main/java/com/businessplatform/wholesale/`:
  - `application/WholesaleUseCases.java`
  - `application/port/WholesaleStore.java`
  - `adapter/out/JdbcWholesaleStore.java`
  - `adapter/in/WholesaleController.java`
- Modificar: `customer/domain/CustomerModels.java` (el borrador y la vista llevan `UUID customerTypeId`), `customer/adapter/out/*` y `customer/application/CustomerUseCases.java`. El cliente valida que el tipo exista.
- Prueba: `backend/src/test/java/com/businessplatform/wholesale/WholesaleApiTests.java`

**Interfaces:**
- Usa `WholesaleRules.validateTiers` y `validateType`.
- Rutas, bajo `/api/v1/businesses/{businessId}`; todas exigen `WHOLESALE` encendido (si no, `WHOLESALE_NOT_ENABLED` 403) y `PRICES_WHOLESALE_MANAGE` para escribir:
  - `PUT /products/{productId}/presentations/{presentationId}/tiers`, cuerpo `{tiers:[{minQuantity, priceCents}]}`: reemplaza las escalas.
  - `GET /customer-types` → `[{id, name, percentOff, fixedPrices:[{presentationId, productName, presentationName, priceCents}], customers}]`
  - `POST /customer-types` y `PUT /customer-types/{id}` con `{name, percentOff, fixedPrices:[{presentationId, priceCents}]}`.
  - `DELETE /customer-types/{id}`
- Cada escritura agrega filas a `wholesale_price_change` con los precios nuevos. Para el % se guarda una fila por cada precio fijo, más una con `presentation_id NULL` y `price_cents = percentOff`. Así la tarea 3 puede reconstruir el % que estuvo vigente.
- `WholesaleStore.snapshot(UUID businessId)` → `WholesaleSnapshot(Map<UUID, List<PriceTier>> tiersByPresentation, List<CustomerType> types)`. Lo usa la tarea 3.

- [ ] **Paso 1:** pruebas en `WholesaleApiTests`:
  - `ownerSetsTiersAndReadsThemInCatalog`
  - `invalidTiersReturn422WithCode`
  - `typeNameIsUniqueIgnoringCase`
  - `cashierCannotManageTypes` (403)
  - `featureOffReturns403`
  - `customerGetsTypeAndListFiltersByType`
  - `deletingTypeLeavesCustomersWithoutType`
  - `elevenTypesRejected`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar. La lista de clientes acepta `?customerTypeId=`.
- [ ] **Paso 4:** `mvnw -q test -Dtest=WholesaleApiTests,CustomerApiTests*` en verde.
- [ ] **Paso 5:** commit `feat(wholesale): tiers, customer types and the type of each customer`.

### Tarea 3: La venta aplica el precio por mayor

**Archivos:**
- Modificar:
  - `inventory/SaleCatalog.java`: `Presentation` lleva `List<PriceTier> tiers`.
  - `inventory/adapter/out/JdbcSaleCatalog.java`: lee `presentation_price_tier`.
  - `sales/domain/SaleModels.java`: `SaleRequest` lleva `UUID customerId` al final, con un constructor que conserve la firma vieja. La vista de cada línea lleva `normalPriceCents`, `priceSource` y `priceLabel`.
  - `sales/application/SaleUseCases.java`: `listPriceFor` parte de `WholesaleRules.bestPrice`.
  - `sales/adapter/out/JdbcSaleStore.java`
- Crear: `GET /businesses/{b}/wholesale/snapshot` en `WholesaleController`, que devuelve tipos y escalas para el dispositivo. Además, el cliente en la lista y la búsqueda de clientes devuelven `customerTypeId`.
- Pruebas: `sales/SalesApiTests.java` y `sales/OfflineSaleApiTests.java`.

**Comportamiento:**
- Con `customerId`, se usa el tipo de ese cliente. La venta guarda `sale.customer_id`. Si `credit.customerId` o `receipt.customerId` vienen vacíos, toman ese cliente.
- `seenPriceCents` se compara con el precio que da `bestPrice`. Sin internet y con precio distinto, se acepta si `hadPriceSince` (precio normal) o el nuevo `WholesaleStore.hadWholesalePriceSince(businessId, productId, presentationId, customerTypeId, seenPrice, since)` lo encuentra. Ese método también acepta que el precio sea igual al normal histórico menos un % que el tipo tuvo en ese tiempo.
- Con `WHOLESALE` apagado, todo sigue igual que hoy: precio normal y origen `NORMAL`.
- El descuento manual del cajero se mide contra el precio por mayor, el `list_price_cents`.

- [ ] **Paso 1:** pruebas:
  - `twelveUnitsChargeTierPrice`: la línea guarda `normalPriceCents = 500`, `priceSource = QUANTITY` y `listPriceCents = 450`.
  - `customerTypePriceAppliesWithCustomerId`
  - `featureOffIgnoresTiers`
  - `staleSeenWholesalePriceAtCounterIsConflict` (`PRICE_CHANGED`)
  - `cashierDiscountMeasuredFromWholesalePrice`
  - `saleCustomerFillsCreditCustomer`
  - en `OfflineSaleApiTests`: `offlineSaleKeepsWholesalePriceSeenBeforeChange` y `offlineSaleWithNeverOfferedPriceIsRejected` (`PRICE_UNKNOWN`).
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar. Regenerar `backend/api/openapi.json` como en loops anteriores y luego `pnpm contract:generate` en `frontend`.
- [ ] **Paso 4:** `mvnw -q test -Dtest=SalesApiTests,OfflineSaleApiTests,SaleCatalogApiTests,WholesaleApiTests` en verde.
- [ ] **Paso 5:** commit `feat(sales): wholesale price at the counter, online and offline`.

### Tarea 4: Reportes del precio por mayor

**Archivos:**
- Modificar: `report/domain/ReportModels.java` (`ReportSummary` lleva `long wholesaleCents` y `long wholesaleGivenUpCents`) y `report/application/ReportUseCases.summary`, con su store.
- Prueba: el test de reportes existente (`report/*ApiTests.java`).

**Cálculo:**
- `wholesaleCents` = suma de `total` de las líneas con `price_source <> 'NORMAL'`.
- `wholesaleGivenUpCents` = suma de `(normal_price_cents - list_price_cents) * quantity / ONE` de esas líneas.
- Se excluyen las ventas anuladas, igual que el resto del resumen.

- [ ] **Paso 1:** prueba `summaryShowsWholesaleSoldAndGivenUp`: 12 u. a 450 con normal 500 → `wholesaleCents = 5400` y `wholesaleGivenUpCents = 600`.
- [ ] **Paso 2:** correrla. Esperado: falla.
- [ ] **Paso 3:** implementar.
- [ ] **Paso 4:** en verde.
- [ ] **Paso 5:** commit `feat(reports): how much was sold at wholesale price`.

### Tarea 5: Proformas en el servidor

**Archivos:**
- Crear: `V38__create_quotes.sql`, y en `sales/`: `domain/QuoteModels.java`, `domain/QuoteRules.java`, `application/QuoteUseCases.java`, `application/port/QuoteStore.java`, `adapter/out/JdbcQuoteStore.java` y `adapter/in/QuoteController.java`.
- Modificar: `sale_setting` (agregar `quote_valid_days int NOT NULL DEFAULT 7 CHECK 1..90`), los ajustes de venta que ya lo exponen, y `SaleRequest`/`SaleUseCases` (`UUID quoteId`).
- Pruebas: `sales/domain/QuoteRulesTests.java` y `sales/QuoteApiTests.java`.

**Tablas de V38:**
- `quote (id, number bigint UNIQUE > 0, branch_id, customer_id NULL, buyer_first_names, buyer_paternal_surname, buyer_maternal_surname, buyer_phone, valid_until date, status text CHECK IN ('OPEN','CONVERTED','VOIDED'), sale_id NULL, total_cents, created_by, created_at)`. El estado "vencida" se calcula: `OPEN` con `valid_until < hoy`.
- `quote_line (quote_id, position, product_id, variant_id, presentation_id, quantity, normal_price_cents, unit_price_cents, price_source)`.
- `sale.quote_id NULL`, con índice único parcial para que una proforma se convierta una sola vez.

**Interfaces:**
- `enum QuoteStatus { OPEN, EXPIRED, CONVERTED, VOIDED }`
- `static QuoteStatus QuoteRules.status(String stored, LocalDate validUntil, LocalDate today)`
- `static long QuoteRules.priceOnConversion(long quotedCents, long todayCents, boolean expired)`: si está vencida, el precio de hoy; si no, el menor de los dos.
- Rutas (`QUOTES_CREATE` para crear y anular; `SALES_SELL` para convertir; `WHOLESALE` encendido):
  - `POST /quotes`: cuerpo con las mismas `lines` que la venta, `branchId`, `customerId` o los datos del comprador. Los precios se calculan en el servidor con `bestPrice`.
  - `GET /quotes?status=&q=` (busca por número o cliente) y `GET /quotes/{id}`.
  - `POST /quotes/{id}/void`
  - `POST /quotes/{id}/duplicate`, que crea otra con los precios de hoy.
- La venta con `quoteId` (`QUOTE_NOT_OPEN` si no está vigente o vencida) usa `priceOnConversion` por línea con `priceSource = QUOTE`, cuando el precio de la proforma es el aplicado. Al cobrar marca la proforma `CONVERTED` con su `sale_id`, en la misma transacción.

- [ ] **Paso 1:** pruebas:
  - `QuoteRulesTests`: `openPastValidUntilIsExpired`, `convertingUsesLowerOfQuotedAndToday`, `expiredUsesToday`.
  - `QuoteApiTests`: `createQuoteNumbersFromOne`, `quoteDoesNotTouchStock`, `convertQuoteChargesQuotedPrice`, `quoteConvertsOnlyOnce` (la segunda vez es `QUOTE_NOT_OPEN`), `voidedQuoteCannotConvert`, `validDaysFromSettings` (valid_until = hoy + 7), `duplicateUsesTodayPrices` y `cashierWithoutQuotesCreateGets403`.
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar. El número se toma como en `sale.number`, con su secuencia por negocio.
- [ ] **Paso 4:** `mvnw -q test -Dtest=QuoteRulesTests,QuoteApiTests,SalesApiTests` en verde. Regenerar el contrato.
- [ ] **Paso 5:** commit `feat(sales): quotes that turn into a sale`.

### Tarea 6: Precio por mayor en el dominio del frontend

**Archivos:**
- Crear: `frontend/src/domain/wholesale.ts` y `wholesale.test.ts`.
- Modificar: `frontend/src/domain/counter.ts`:
  - `CounterLine` lleva `normalPriceCents`, `priceSource` y `priceLabel`.
  - `buildLine` y `changeQuantity` usan `bestPrice`.
  - Nueva `repriceAll(lines, snapshot, customerTypeId)`.
  - `toSaleInput` recibe `customerId` y `quoteId` opcionales.
- Modificar: `frontend/src/lib/offline-store.ts` y `offline-sync.ts`, para guardar y renovar `/wholesale/snapshot` junto al catálogo.

**Interfaces:**
- `bestPrice(normalCents: number, presentationId: string, tiers: PriceTier[], quantityThousandths: number, type: CustomerType | null): PricedLine`: el mismo resultado que en Java.
- `nextTierHint(tiers, quantityThousandths): string | null`: devuelve "Desde 12 u.: S/ 4.50" solo si faltan 3 unidades o menos.
- `validateTiers(normalCents, tiers): string | null`: el mensaje en español, o `null`.

- [ ] **Paso 1:** pruebas en `wholesale.test.ts`: los mismos casos de la tarea 1 (con los mismos números) y `nextTierHintShowsWithinThree`. En `counter.test.ts`: `changingCustomerRepricesEveryLine`, `quantityUpToTierLowersPrice` y `manualPriceStaysAtOrBelowWholesale`.
- [ ] **Paso 2:** `pnpm vitest run src/domain/wholesale.test.ts src/domain/counter.test.ts`. Esperado: fallan.
- [ ] **Paso 3:** implementar.
- [ ] **Paso 4:** en verde, más `src/domain/offline.test.ts`.
- [ ] **Paso 5:** commit `feat(counter): wholesale price in the cart, also offline`.

### Tarea 7: Pantallas de precios por mayor

**Archivos:**
- Crear:
  - `frontend/src/components/inventory/price-tiers.tsx`: la sección "Precio por cantidad" de cada presentación en la ficha.
  - `frontend/src/components/settings/wholesale-settings.tsx`: tipos de cliente, su %, sus precios fijos con buscador de productos, y los días de validez de las proformas.
  - `frontend/src/components/sale/customer-for-sale.tsx`: "¿Para quién?".
- Modificar:
  - `settings/settings-screen.tsx`: sección "Precios por mayor".
  - El formulario de clientes en `components/customers/*`: selector "Tipo de cliente" y filtro.
  - `sale/counter-screen.tsx` y `sale/sale-tape.tsx`: precio normal tachado, la etiqueta y la pista de la siguiente escala.
  - `lib/api.ts`: las llamadas nuevas.
- Todo se muestra solo con `WHOLESALE` encendido. Seguir `.interface-design/system.md`: piezas comunes, esqueletos de carga y nada de aspecto genérico.

- [ ] **Paso 1:** pruebas de componente donde el proyecto ya las tiene (`*.test.tsx` vecinos). Si no, cubrir con el recorrido de la tarea 9.
- [ ] **Paso 2:** `pnpm typecheck` y `pnpm lint` en verde.
- [ ] **Paso 3:** revisar en el navegador con el servidor local (`backend\local.cmd` y `pnpm dev`), a 390 px y a 1280 px.
- [ ] **Paso 4:** commit `feat(wholesale): price tiers, customer types and who the sale is for`.

### Tarea 8: Pantallas de proformas

**Archivos:**
- Crear:
  - `frontend/src/domain/quotes.ts` y `quotes.test.ts`: `quoteStatusLabel`, `quoteWhatsappText(quote, tradeName)` y `quotePrintModel`.
  - `frontend/src/components/sales/quotes-screen.tsx`: lista con buscador y filtro por estado.
  - `frontend/src/components/sales/quote-detail.tsx`: imprimir en ticket o A4, WhatsApp, convertir, duplicar y anular.
  - La ruta `frontend/src/app/ventas/proformas/page.tsx`, que solo muestra la pantalla, igual que `ventas/page.tsx`.
- Modificar: `sale/counter-screen.tsx` para el botón "Guardar como proforma" y para cargar una proforma en la caja. Con una proforma vencida, la caja muestra "Esta proforma venció: se usan los precios de hoy".

- [ ] **Paso 1:** pruebas en `quotes.test.ts`:
  - `whatsappTextHasNumberTotalValidityAndNotice`: incluye "Proforma. No es comprobante de pago", "P-000001" y "Válida hasta".
  - `expiredLabelWhenPastValidUntil`
  - `printModelShowsIgvIncluded`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar.
- [ ] **Paso 4:** `pnpm vitest run src/domain/quotes.test.ts`, `pnpm typecheck` y `pnpm lint` en verde.
- [ ] **Paso 5:** commit `feat(quotes): list, share, print and convert quotes`.

### Tarea 9: Recorrido, cierre y versión

**Archivos:**
- Crear: `frontend/e2e/wholesale-journey.mjs`, con el estilo de `agenda-journey.mjs`.
- Modificar:
  - `docs/loops/21-wholesale.md`: resultados.
  - `docs/notes/next-session.md`
  - `CHANGELOG.md` y las versiones, como en `v0.22.0`.

**Pasos del recorrido** (cada uno con su verificación):
1. Encender `WHOLESALE` desde el panel interno.
2. Poner las escalas 12 → 4.50 y 50 → 4.20 a un producto de 5.00.
3. Crear el tipo "Maestro de obra" con 10 %.
4. Asignar ese tipo a un cliente.
5. Vender 12 u. y ver "Desde 12 u.".
6. Elegir al cliente y ver "Precio Maestro de obra" donde gana.
7. Guardar como proforma.
8. Abrir la proforma y compartir el texto.
9. Convertirla y cobrarla.
10. Ver en Reportes el monto vendido a precio por mayor.

- [ ] **Paso 1:** escribir el recorrido y correrlo. Antes, cerrar Edge y revisar que no queden `postgres.exe` huérfanos.
- [ ] **Paso 2:** `quality.cmd` en verde: suite completa, sola.
- [ ] **Paso 3:** revisión de código y de seguridad, sobre todo: ver las proformas de otro negocio por su id, saltarse el permiso, mandar un precio menor desde el cliente y repetir una conversión.
- [ ] **Paso 4:** documentar, actualizar la memoria y unir a `main` con avance rápido, con la etiqueta `v0.23.0`. Solo git local.
