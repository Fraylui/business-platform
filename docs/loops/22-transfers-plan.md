# Loop 22 Traspasos entre sucursales: plan de trabajo

> **Para quien lo ejecute:** usar superpowers:executing-plans (o subagent-driven-development). Los pasos usan casillas `- [ ]`.

**Objetivo:** mover mercadería entre sucursales en dos pasos (enviar y recibir), conservando costo, lotes y series, con documento interno de traslado y stock por sucursal en la ficha.

**Arquitectura:**
- El traspaso vive en el módulo `inventory`, porque todo lo que mueve es stock.
- Salir del stock usa la misma lógica que la venta (primero vence, primero sale; series elegidas). Esa lógica se extrae de `SaleStockUseCases` a una pieza común para no copiarla.
- Al recibir, todo lo enviado entra al destino y lo que no llegó sale como `TRANSFER_LOSS` del destino. Así cada movimiento tiene un local y un saldo, y la pérdida conserva su lote o su serie.

**Tecnología:** Spring Boot con JDBC y Flyway (migraciones `db/tenant`), Next.js con React y pruebas de Vitest, y recorridos con Playwright en `frontend/e2e`.

**Diseño:** `docs/loops/22-transfers.md`, que se lee junto a este plan.

## Reglas globales

- Dinero en céntimos (`long`). Cantidades en milésimas de la presentación, como en la venta (`ONE = 1000`); la base se calcula con `SaleRules.baseQuantity`.
- Número `T-000001` (`"T-%06d"`), con su contador por negocio.
- Texto exacto del documento: **"Documento interno de traslado. No reemplaza a la guía de remisión."**
- Hasta 200 líneas por traspaso. Nota de hasta 200 letras. Motivo de diferencia de hasta 120 letras, obligatorio si llega menos.
- Nunca se envía más de lo que hay. Nunca se recibe más de lo enviado. Un traspaso se recibe o cancela una sola vez.
- Los servicios no se trasladan. Un lote vencido no se envía.
- El traspaso no es un extra: aparece para negocios con dos o más sucursales. Permiso nuevo `STOCK_TRANSFER`: administrador `ALL`, encargado `BRANCH`.
- Textos visibles en español. Pruebas: en cada tarea, solo las del módulo tocado; la suite completa y `quality.cmd` una vez, en la tarea 8.
- Maven con `JAVA_HOME=/c/Program Files/Java/jdk-25.0.2`.

## Normas que se aplican en este loop

| Norma | Qué exige aquí | Dónde se cumple |
|---|---|---|
| **ISO/IEC 12207 y 29148** | Requisito → diseño → plan → pruebas, cada regla con su prueba | Pruebas con nombre en cada tarea |
| **ISO/IEC 25010** | Exactitud funcional: el costo total no cambia al trasladar | `transferKeepsTotalValue` (tarea 3) |
| **ISO/IEC 27001 y 27002** | Control de acceso por sucursal (5.15, 8.3) y registro (8.15) | `STOCK_TRANSFER` por sucursal; movimientos que solo se agregan; eventos `transfer.*` |
| **OWASP API Security Top 10** | API1 (otra sucursal por id), API5 (permiso por función), API6 (recibir dos veces) | Pruebas de permiso por sucursal y de doble recepción |
| **OWASP ASVS** | V4 acceso, V5 validación (límites de cantidad, motivo), V11 lógica (no recibir más de lo enviado) | Validación en servidor y CHECK en la base |
| **WCAG 2.2 AA** | Controles de 44 px, foco visible, diferencias dichas en texto y no solo con color | Tareas 6 y 7 |

## Puntos que revisar (más probables primero)

1. **Vender lo que está en camino:** al enviar, el stock del origen baja en la misma transacción; en el destino no sube hasta recibir. Se prueba en la tarea 2 (`sentStockCannotBeSoldAtOrigin`) y en la 3 (`destinationStockRisesOnlyWhenReceived`).
2. **Dos personas reciben a la vez:** `SELECT … FOR UPDATE` sobre el traspaso y `UPDATE … WHERE status = 'IN_TRANSIT'`. Se prueba en la tarea 3 (`receivingTwiceIsConflict`).
3. **Encargado de otra sucursal recibe por id:** se prueba en la tarea 3 (`managerOfAnotherBranchCannotReceive`, 403).
4. **Lote o serie que cambia en el camino:** los lotes llegan con su mismo id y vencimiento, y la serie queda en el destino. Se prueba en la tarea 3 (`lotsArriveWithTheirExpiry`, `serialMovesToDestination`).
5. **Cancelar después de recibir:** se prueba en la tarea 2 (`cancellingReceivedIsConflict`).

---

### Tarea 1: Reglas, permiso y tablas

**Archivos:**
- Crear:
  - `backend/src/main/resources/db/tenant/V39__create_stock_transfers.sql`
  - `inventory/domain/TransferModels.java` y `inventory/domain/TransferRules.java`
- Modificar: `team/Permission.java` (`STOCK_TRANSFER`), `team/domain/RoleTemplate.java` (administrador `ALL`, encargado `BRANCH`) e `inventory/domain/InventoryModels.MovementType` (`TRANSFER_OUT`, `TRANSFER_IN`, `TRANSFER_LOSS`).
- Pruebas: `inventory/domain/TransferRulesTests.java` y `team/AccessRulesTests.java`.

**Tablas de V39:**
- `transfer_counter`: igual que `sale_counter`.
- `stock_transfer (id, number bigint UNIQUE > 0, from_branch_id, to_branch_id, status, note ≤ 200, sent_by, sent_at, send_operation_id, closed_by, closed_at, close_operation_id)`:
  - `CHECK (from_branch_id <> to_branch_id)`;
  - `status IN ('IN_TRANSIT','RECEIVED','RECEIVED_SHORT','CANCELLED')`;
  - `(status = 'IN_TRANSIT') = (closed_at IS NULL)`.
- `stock_transfer_line (id, transfer_id, position, product_id, variant_id, presentation_id, product_name, variant_name, presentation_name, factor, quantity > 0, base_quantity > 0, value_cents ≥ 0, received_quantity NULL, reason NULL)`:
  - `CHECK (received_quantity IS NULL OR received_quantity BETWEEN 0 AND quantity)`;
  - `CHECK ((received_quantity < quantity) = (reason IS NOT NULL))`, cuando `received_quantity` no es nulo.
- `stock_transfer_serial (line_id, serial_id, received boolean NULL)`.
- `stock_movement`:
  - Rehacer `stock_movement_type_check` y `stock_movement_direction` con `TRANSFER_IN` (entrada) y `TRANSFER_OUT` y `TRANSFER_LOSS` (salida).
  - `stock_movement_return_has_source` incluye `TRANSFER_IN`.
- Insertar `STOCK_TRANSFER` en `role_permission` para los negocios que ya existen, como en `V37`.

**Interfaces:**
- Produce:
  - `enum TransferStatus { IN_TRANSIT, RECEIVED, RECEIVED_SHORT, CANCELLED }`
  - `record TransferLineRequest(UUID productId, UUID variantId, UUID presentationId, long quantity, List<String> serials)`
  - `record TransferRequest(UUID fromBranchId, UUID toBranchId, String note, List<TransferLineRequest> lines, boolean receiveNow)`
  - `record ReceivedLine(UUID lineId, long quantity, List<String> serials, String reason)`
  - `record TransferLineView(UUID id, UUID productId, UUID variantId, UUID presentationId, String productName, String variantName, String presentationName, long quantity, Long receivedQuantity, String reason, List<String> serials, List<String> missingSerials)`
  - `record TransferView(UUID id, long number, String code, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName, TransferStatus status, String note, String sentByName, Instant sentAt, String closedByName, Instant closedAt, Long valueCents, List<TransferLineView> lines)`
  - `record TransferRow(UUID id, String code, String fromBranchName, String toBranchName, TransferStatus status, int lineCount, Instant sentAt, Instant closedAt)`
  - `TransferRules.code(long)`, `TransferRules.validateRoute(UUID from, UUID to)` (`TRANSFER_SAME_BRANCH`, 422), `TransferRules.validateReceived(long sent, long received, String reason)` (`RECEIVED_TOO_MUCH` y `REASON_REQUIRED`, 422), y `TransferRules.statusAfter(List<long[]> sentAndReceived) → TransferStatus`.

- [ ] **Paso 1:** pruebas:
  - `codeHasSixDigits` (`T-000001`)
  - `sameBranchRejected`
  - `receivingMoreThanSentRejected`
  - `shortWithoutReasonRejected`
  - `shortWithReasonPasses`
  - `allReceivedIsReceived` y `anyShortIsReceivedShort`
  - en `AccessRulesTests`: `managerTransfersInOwnBranchOnly`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar.
- [ ] **Paso 4:** `mvnw -q test -Dtest=TransferRulesTests,AccessRulesTests,ModularStructureTests` en verde.
- [ ] **Paso 5:** commit `feat(transfers): rules, permission and tables`.

### Tarea 1b: Sucursales y su cupo

**Archivos:**
- Crear: `V40__branch_capacity.sql`, con `business_capacity (singleton, branches integer NOT NULL DEFAULT 1 CHECK (branches BETWEEN 1 AND 50))` y su fila.
- Modificar:
  - `team`: rutas `POST /businesses/{b}/branches` (`{"name"}`, 201 con la sucursal) y `PUT /businesses/{b}/branches/{id}` (`{"name"}`, 204);
  - `backoffice`: `PUT /backoffice/businesses/{id}/branches` (`{"branches"}`, con auditoría `backoffice.branches_set`), y `PanelBusinessDetail` lleva `branchesAllowed` y `branchesUsed`;
  - frontend: un bloque "Sucursales" en `settings/settings-screen.tsx` (`settings/branches-settings.tsx`) y el campo "Sucursales contratadas" en la ficha del negocio en `/panel`.
- Pruebas: `team/BranchApiTests.java` y `backoffice/BackofficeApiTests.java`.

**Comportamiento:**
- Crear y renombrar exige `BUSINESS_CONFIGURE` o ser el dueño. El nombre se recorta, no puede quedar vacío, tiene hasta 60 letras y no se repite (`BRANCH_NAME_TAKEN`, 409; la base ya tiene `UNIQUE`).
- Al llegar al cupo responde `BRANCH_LIMIT` (409): "Tu plan incluye N sucursales. Pide más a la plataforma."
- El operador no puede fijar menos sucursales de las que el negocio ya tiene (`BRANCHES_IN_USE`, 422).

- [ ] **Paso 1:** pruebas:
  - `ownerAddsSecondBranchWithinLimit`
  - `branchOverLimitIsConflict`
  - `cashierCannotAddBranch`
  - `renameKeepsHistory`
  - `duplicateNameIsConflict`
  - `newBranchCanReceiveStock` (tiene su ubicación por defecto)
  - en `BackofficeApiTests`: `operatorSetsBranches` y `cannotSetBelowBranchesInUse`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar, regenerar el contrato y `pnpm contract:generate`, y las dos pantallas.
- [ ] **Paso 4:** `mvnw -q test -Dtest=BranchApiTests,BackofficeApiTests,ApiContractTests` en verde, y `pnpm typecheck` y `pnpm lint` en verde.
- [ ] **Paso 5:** commit `feat(team): branches and how many a business may have`.

### Tarea 2: Enviar y cancelar

**Archivos:**
- Crear:
  - `inventory/application/StockOut.java`: la salida de stock por lotes (vence primero, sale primero), por series o sin seguimiento, extraída de `SaleStockUseCases`, con el `MovementType` como parámetro.
  - `inventory/application/port/TransferStore.java`, `inventory/adapter/out/JdbcTransferStore.java`, `inventory/application/TransferUseCases.java` e `inventory/adapter/in/TransferController.java`.
- Modificar: `SaleStockUseCases`, que pasa a usar `StockOut` sin cambiar su comportamiento.
- Pruebas: `inventory/TransferApiTests.java`, más `SalesApiTests` y `LayawayApiTests` sin cambios.

**Interfaces:**
- Consume: lo que produce la tarea 1.
- Produce:
  - `StockOut.take(UUID businessId, StockOut.Request request) → StockOut.Taken`, donde:
    - `Request(UUID operationId, UUID productId, UUID variantId, UUID branchId, long baseQuantity, List<String> serials, boolean allowShortage, LocalDate today, UUID actorId, MovementType type)`;
    - `Taken(long valueCents, long shortage)`.
  - `TransferUseCases.send(AccessContext, TransferRequest) → TransferView` y `TransferUseCases.cancel(AccessContext, UUID transferId) → TransferView`.
  - Rutas:
    - `POST /businesses/{b}/transfers`, con `Idempotency-Key` y respuesta 201;
    - `POST /businesses/{b}/transfers/{id}/cancel`.

**Comportamiento:**
- `send` exige `STOCK_TRANSFER` en el origen. El destino debe existir y ser distinto del origen.
- Cada línea:
  - sale con `TRANSFER_OUT` y `allowShortage = false`;
  - guarda `value_cents` y los nombres;
  - rechaza servicios (`TRANSFER_SERVICE`) y productos archivados (`PRODUCT_ARCHIVED`).
- Los productos se bloquean en el mismo orden que en la venta.
- `receiveNow = true` exige además `STOCK_TRANSFER` en el destino y llama a recibir todo (tarea 3).
- `cancel` exige `STOCK_TRANSFER` en el origen y estado `IN_TRANSIT` (si no, `TRANSFER_CLOSED`, 409). Devuelve todo al origen con `TRANSFER_IN`, con `source_operation_id = send_operation_id`, los mismos lotes y las mismas series.
- Eventos `transfer.sent` y `transfer.cancelled`.

- [ ] **Paso 1:** pruebas:
  - `sendTakesStockFromOrigin`
  - `sentStockCannotBeSoldAtOrigin` (`INSUFFICIENT_STOCK` en la caja)
  - `cannotSendMoreThanStock`
  - `servicesCannotBeSent`
  - `expiredLotIsNotSent`
  - `cashierWithoutPermissionGets403`
  - `cancelReturnsStockWithLots`
  - `cancellingReceivedIsConflict`
  - `retryWithSameKeyDoesNotSendTwice`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar. Extraer `StockOut` primero y confirmar que `SalesApiTests` y `LayawayApiTests` siguen en verde.
- [ ] **Paso 4:** `mvnw -q test -Dtest=TransferApiTests,SalesApiTests,LayawayApiTests,InventoryApiTests` en verde.
- [ ] **Paso 5:** commit `feat(transfers): send and cancel transfers between branches`.

### Tarea 3: Recibir

**Archivos:**
- Modificar: `TransferUseCases`, `TransferStore`, `JdbcTransferStore` y `TransferController`.
- Modificar: `report/adapter/out/JdbcReportStore.java`, para que las pérdidas (línea 166) incluyan `TRANSFER_LOSS`.
- Pruebas: `inventory/TransferApiTests.java` y `report/ReportApiTests.java`.

**Interfaces:**
- Produce:
  - `TransferUseCases.receive(AccessContext, UUID transferId, List<ReceivedLine> lines) → TransferView`;
  - la ruta `POST /businesses/{b}/transfers/{id}/receive`, con cuerpo `{"lines":[{"lineId","quantity","serials","reason"}]}`.

**Comportamiento:**
- Exige `STOCK_TRANSFER` en el destino. Bloquea el traspaso con `FOR UPDATE`; si ya no está `IN_TRANSIT`, responde `TRANSFER_CLOSED`.
- Todas las líneas deben venir, una vez cada una (`INVALID_RECEIPT`, 422).
- Por línea:
  - entra todo lo enviado al destino con `TRANSFER_IN`, con los mismos lotes y valores (`lotsTakenBy` con `TRANSFER_OUT`/`TRANSFER_IN`) y las mismas series;
  - después sale la diferencia con `TRANSFER_LOSS`, desde los últimos lotes tomados o con las series que no llegaron;
  - con series, `quantity` debe ser igual a las series recibidas por `ONE`.
- Estado final con `TransferRules.statusAfter`. Evento `transfer.received`.
- `valueCents` en la vista solo para quien tiene `COST_VIEW`.

- [ ] **Paso 1:** pruebas:
  - `destinationStockRisesOnlyWhenReceived`
  - `transferKeepsTotalValue` (el costo total del negocio es el mismo antes y después de recibir completo)
  - `shortReceiptRecordsLossWithReason` (aparece en el reporte de pérdidas)
  - `lotsArriveWithTheirExpiry`
  - `serialMovesToDestination` y `missingSerialIsLost`
  - `receivingTwiceIsConflict`
  - `managerOfAnotherBranchCannotReceive` (403)
  - `sendAndReceiveInOneStep`
  - `receivingMoreThanSentIs422`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar.
- [ ] **Paso 4:** `mvnw -q test -Dtest=TransferApiTests,ReportApiTests` en verde.
- [ ] **Paso 5:** commit `feat(transfers): receive transfers and record what did not arrive`.

### Tarea 4: Leer traspasos y el stock por sucursal

**Archivos:**
- Modificar:
  - `TransferController`, `TransferUseCases` y `JdbcTransferStore`;
  - `inventory/adapter/in/InventoryController.java` (`GET /products/{id}` acepta `branchId` opcional);
  - `ProductUseCases.detail` y `JdbcProductStore` (`ProductDetail` lleva `long inTransit`).
- Regenerar `backend/api/openapi.json` (`-DupdateContract=true`) y `pnpm contract:generate`.
- Pruebas: `inventory/TransferApiTests.java` e `inventory/InventoryApiTests.java`.

**Interfaces:**
- Produce:
  - `GET /businesses/{b}/transfers?status=&branchId=` → `List<TransferRow>`, los más nuevos primero, hasta 100. Solo traspasos cuyo origen o destino la persona puede ver con `STOCK_TRANSFER`.
  - `GET /businesses/{b}/transfers/{id}` → `TransferView` (404 si no puede ver ni el origen ni el destino).
  - `GET /products/{id}?branchId=` → `ProductDetail` con `stock`, `variants[].stock` y `lots` de esa sucursal; sin `branchId`, como hoy.
  - `ProductDetail.inTransit`: lo enviado y no recibido de ese producto hacia o desde las sucursales que la persona ve.

- [ ] **Paso 1:** pruebas:
  - `listShowsOnlyMyBranches`
  - `transferOfOtherBranchesIsNotFound`
  - `productDetailByBranch`
  - `inTransitIsShownApartFromStock`
  - `costHiddenWithoutCostView`
- [ ] **Paso 2:** correrlas. Esperado: fallan.
- [ ] **Paso 3:** implementar y regenerar el contrato.
- [ ] **Paso 4:** `mvnw -q test -Dtest=TransferApiTests,InventoryApiTests,ApiContractTests` en verde, y `pnpm typecheck` en verde.
- [ ] **Paso 5:** commit `feat(transfers): list transfers and stock by branch`.

### Tarea 5: Dominio del frontend

**Archivos:**
- Crear: `frontend/src/domain/transfers.ts` y `transfers.test.ts`.
- Modificar: `frontend/src/lib/api.ts`, con los tipos `Transfer`, `TransferRow` y `TransferStatus` y las llamadas `transfers`, `transfer`, `sendTransfer`, `receiveTransfer`, `cancelTransfer`, además de `product(businessId, id, branchId?)`.

**Interfaces:**
- Produce:
  - `transferStatusLabel(status)`: "En camino", "Recibido", "Recibido con diferencia", "Cancelado".
  - `receiveDraft(transfer) → ReceiveRow[]`, con la cantidad recibida ya llenada con lo enviado.
  - `receiveProblem(rows) → string | null`, con el mismo mensaje que el servidor.
  - `transferPrintModel(transfer, tradeName)`: incluye `notice` con el texto exacto de las reglas globales, sin costos.
  - `canSendAndReceive(access, fromId, toId) → boolean`.

- [ ] **Paso 1:** pruebas:
  - `draftStartsWithEverythingSent`
  - `shortLineNeedsReason`
  - `cannotReceiveMoreThanSent`
  - `printModelHasNoticeAndNoCosts`
  - `sendAndReceiveNeedsBothBranches`
- [ ] **Paso 2:** `pnpm vitest run src/domain/transfers.test.ts`. Esperado: fallan.
- [ ] **Paso 3:** implementar.
- [ ] **Paso 4:** en verde, con `pnpm typecheck` y `pnpm lint`.
- [ ] **Paso 5:** commit `feat(transfers): transfer rules on the device`.

### Tarea 6: Pantallas de traspasos

**Archivos:**
- Crear:
  - `frontend/src/app/traspasos/page.tsx`, que solo muestra la pantalla;
  - `frontend/src/components/transfers/transfers-screen.tsx`, con "Por recibir", "En camino" y el historial filtrado por estado y sucursal;
  - `transfer-form.tsx` (nuevo traspaso con buscador de productos, cantidades, series, nota, "Enviar" y "Enviado y recibido");
  - `transfer-receive.tsx`;
  - `transfer-paper.tsx`: el documento para imprimir en ticket o A4, con el patrón de impresión de `quotes/quote-detail.tsx`.
- Modificar:
  - `components/shell/app-shell.tsx`: "Traspasos" en Catálogo, solo con dos o más sucursales y con `STOCK_TRANSFER` o como dueño;
  - `app/globals.css`: `#printable-transfer` en las reglas de impresión.

- [ ] **Paso 1:** `pnpm typecheck` y `pnpm lint` en verde.
- [ ] **Paso 2:** commit `feat(transfers): send, receive and print transfers`.

### Tarea 7: Stock por sucursal en la ficha

**Archivos:**
- Modificar: `components/inventory/product-card.tsx` y `stock-grid.tsx`.
- Comportamiento:
  - el selector "Todas" o cada sucursal visible aparece solo con dos o más sucursales;
  - recarga `product(businessId, id, branchId)`;
  - "En camino" se muestra aparte cuando es mayor que cero.

- [ ] **Paso 1:** `pnpm typecheck`, `pnpm lint` y `pnpm vitest run` en verde.
- [ ] **Paso 2:** commit `feat(inventory): stock by branch and what is on its way`.

### Tarea 8: Recorrido, cierre y versión

**Archivos:**
- Crear: `frontend/e2e/transfers-journey.mjs`, con el estilo de `wholesale-journey.mjs`.
- Modificar: `docs/loops/22-transfers.md` (resultados), `docs/notes/next-session.md`, y `CHANGELOG.md` con las versiones (`0.24.0`).

**Pasos del recorrido** (cada uno con su verificación):
1. El operador sube el cupo a 2 desde la herramienta local, y el dueño agrega la sucursal "Mercado" en Ajustes; la principal se renombra "Centro". Stock en Centro: un producto con lote y otro con serie.
2. Enviar 10 u. y un celular por su serie de Centro a Mercado: el stock de Centro baja y "En camino" lo muestra.
3. Imprimir el documento: tiene el número `T-000001` y el aviso exacto.
4. Recibir en Mercado 9 u., con motivo "Se rompió": queda "Recibido con diferencia".
5. La ficha, filtrada por Mercado, muestra 9 u.
6. Reportes muestra la pérdida.
7. "Enviado y recibido" en un paso.
8. En el celular, la pantalla cabe sin desplazamiento lateral.

- [ ] **Paso 1:** escribir el recorrido y correrlo. Antes, revisar que no queden `postgres.exe` huérfanos.
- [ ] **Paso 2:** `quality.cmd` en verde: suite completa, sola.
- [ ] **Paso 3:** revisión de código y de seguridad, sobre todo: recibir en una sucursal ajena por su id, recibir dos veces, mandar más de lo que hay y que el costo total no cambie.
- [ ] **Paso 4:** documentar, actualizar la memoria y unir a `main` con avance rápido, con la etiqueta `v0.24.0`. Solo git local.
