package com.businessplatform.inventory.application;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.PurchaseStock;
import com.businessplatform.inventory.application.port.RecipeStore;
import com.businessplatform.inventory.application.port.StockStore;
import com.businessplatform.inventory.application.port.StockStore.Balance;
import com.businessplatform.inventory.application.port.StockStore.Movement;
import com.businessplatform.inventory.application.port.StockStore.StockProduct;
import com.businessplatform.inventory.domain.InventoryModels.MovementPage;
import com.businessplatform.inventory.domain.InventoryModels.MovementType;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.StockAction;
import com.businessplatform.inventory.domain.InventoryModels.StockRequest;
import com.businessplatform.inventory.domain.InventoryModels.StockResult;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.StockRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Every stock change goes through here and leaves a ledger row that can never be edited. */
@Service
public class StockUseCases implements PurchaseStock {

    private final StockStore store;
    private final RecipeStore recipes;

    public StockUseCases(StockStore store, RecipeStore recipes) {
        this.store = store;
        this.recipes = recipes;
    }

    /** The details of one request while it is applied. */
    private record Operation(UUID businessId, UUID operationId, StockProduct product, UUID variantId, UUID locationId, StockRequest request, UUID actorId) {}

    public StockResult record(AccessContext context, StockRequest request) {
        requireAllowed(context, request);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> apply(businessId, UUID.randomUUID(), request, context.personId()));
    }

    /**
     * Applies what a guided count found, inside the caller's transaction: the difference seen when the item was counted is
     * added to the stock there is now, so sales made meanwhile are not taken for losses.
     */
    public int applyCounted(UUID businessId, UUID operationId, UUID branchId, UUID actorId, UUID productId, UUID variantId, long difference) {
        store.lockProduct(businessId, productId).orElseThrow(DomainException::notFound);
        var locationId = store.defaultLocation(businessId, branchId).orElseThrow(DomainException::notFound);
        var balance = store.lockBalance(businessId, productId, variantId, locationId, null);
        var target = Math.max(0, Math.addExact(balance.quantity(), difference));
        var request = new StockRequest(productId, variantId, branchId, StockAction.COUNT, target, null, null, null, List.of(), "Toma de inventario");
        return apply(businessId, operationId, request, actorId).movements();
    }

    private StockResult apply(UUID businessId, UUID operationId, StockRequest request, UUID actorId) {
        var product = store.lockProduct(businessId, request.productId()).orElseThrow(DomainException::notFound);
        requireStockable(product);
        // A dish with a recipe keeps no stock of its own: its ingredients do. A count of zero still passes, so a guided count closes.
        if (request.action().entry() && request.quantity() > 0 && recipes.hasRecipe(businessId, product.id())) {
            throw invalid("DISH_HAS_RECIPE", "Este plato se prepara con receta: su stock sale de sus insumos. Registra la compra en cada insumo.");
        }
        var variantId = variantOf(product, request.variantId());
        var locationId = store.defaultLocation(businessId, request.branchId()).orElseThrow(DomainException::notFound);
        var operation = new Operation(businessId, operationId, product, variantId, locationId, request, actorId);
        var movements = switch (product.tracking()) {
            case NONE -> applyPlain(operation);
            case LOT -> applyLot(operation);
            case SERIAL -> applySerial(operation);
        };
        return new StockResult(operation.operationId(), product.id(), movements, store.totalStock(businessId, product.id()));
    }

    /** The purchases module already checked who may buy. Here only the goods and the presentation are checked. */
    @Override
    public Received receive(UUID businessId, Receipt receipt) {
        var presentation = store.presentation(businessId, receipt.productId(), receipt.presentationId()).orElseThrow(DomainException::notFound);
        if (receipt.quantity() <= 0 || receipt.costCents() < 0) {
            throw invalid("INVALID_QUANTITY", "Revisa la cantidad y el costo de %s.".formatted(presentation.productName()));
        }
        var scaled = java.math.BigInteger.valueOf(receipt.quantity()).multiply(java.math.BigInteger.valueOf(presentation.factor()))
                .divideAndRemainder(java.math.BigInteger.valueOf(ONE_UNIT));
        if (scaled[1].signum() != 0 || scaled[0].bitLength() > 62) {
            throw invalid("INVALID_QUANTITY", "Revisa la cantidad de %s.".formatted(presentation.productName()));
        }
        var baseQuantity = scaled[0].longValueExact();
        var request = new StockRequest(
                receipt.productId(), receipt.variantId(), receipt.branchId(), StockAction.PURCHASE, baseQuantity, receipt.costCents(), receipt.lotCode(),
                receipt.expiresOn(), receipt.serials(), null);
        apply(businessId, receipt.operationId(), request, receipt.actorId());
        var variantId = receipt.variantId() == null ? store.lockProduct(businessId, receipt.productId()).orElseThrow().variantIds().getFirst() : receipt.variantId();
        return new Received(receipt.productId(), variantId, presentation.productName(), presentation.name(), baseQuantity);
    }

    @Override
    public void changePrice(UUID businessId, PriceChange change) {
        var presentation = store.presentation(businessId, change.productId(), change.presentationId()).orElseThrow(DomainException::notFound);
        if (change.newPriceCents() < 0) {
            throw invalid("INVALID_PRICE", "El precio no puede ser negativo.");
        }
        if (change.newPriceCents() == presentation.priceCents()) {
            return;
        }
        if (!store.changePresentationPrice(businessId, change.productId(), change.presentationId(), change.seenPriceCents(), change.newPriceCents())) {
            throw new DomainException(Kind.CONFLICT, "PRICE_CHANGED", "El precio de %s cambió. Revísalo de nuevo.".formatted(presentation.productName()));
        }
        store.recordPriceChange(
                businessId, change.productId(), presentation.name(), presentation.priceCents(), change.newPriceCents(), change.actorId());
    }

    public MovementPage movements(AccessContext context, UUID productId, String cursor, int limit) {
        return store.movements(
                context.businessId(), productId, ProductUseCases.branchesOf(context), cursor, Math.clamp(limit, 1, 100), context.has(Permission.COST_VIEW));
    }

    private static void requireAllowed(AccessContext context, StockRequest request) {
        var action = request.action();
        var purchase = action == StockAction.PURCHASE;
        var permission = purchase ? Permission.PURCHASE_REGISTER : Permission.STOCK_ADJUST;
        if (!context.allows(permission, request.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        if (request.quantity() < 0 || (request.quantity() == 0 && action != StockAction.COUNT)) {
            throw invalid("INVALID_QUANTITY", "La cantidad debe ser mayor que cero.");
        }
        if (request.totalCostCents() != null && request.totalCostCents() < 0) {
            throw invalid("INVALID_COST", "El costo no puede ser negativo.");
        }
        if (action.needsNote() && (request.note() == null || request.note().isBlank())) {
            throw invalid("NOTE_REQUIRED", "Escribe el motivo del ajuste.");
        }
        var wholeUnits = Math.ceilDiv(request.quantity(), ONE_UNIT);
        if (!purchase && action != StockAction.COUNT && !context.withinLimit(LimitKey.STOCK_ADJUST_UNITS, wholeUnits)) {
            throw new DomainException(Kind.FORBIDDEN, "STOCK_LIMIT_EXCEEDED", "Esta cantidad supera el límite de tu rol.");
        }
    }

    private static void requireStockable(StockProduct product) {
        if (product.kind() == ProductKind.SERVICE) {
            throw invalid("NOT_STOCKED", "Los servicios no llevan stock.");
        }
        if (product.status() != ProductStatus.ACTIVE) {
            throw new DomainException(Kind.CONFLICT, "PRODUCT_ARCHIVED", "Este producto está archivado.");
        }
    }

    private static UUID variantOf(StockProduct product, UUID requested) {
        if (requested == null) {
            if (product.variantIds().size() > 1) {
                throw invalid("VARIANT_REQUIRED", "Elige la variante.");
            }
            return product.variantIds().getFirst();
        }
        if (!product.variantIds().contains(requested)) {
            throw DomainException.notFound();
        }
        return requested;
    }

    private long applyPlainCount(Operation operation, UUID lotId) {
        var balance = store.lockBalance(operation.businessId(), operation.product().id(), operation.variantId(), operation.locationId(), lotId);
        var difference = operation.request().quantity() - balance.quantity();
        if (difference == 0) {
            return 0;
        }
        if (difference > 0) {
            receive(operation, balance, MovementType.COUNT_GAIN, difference, costOfGain(operation, balance, difference), null);
        } else {
            release(operation, balance, MovementType.COUNT_LOSS, -difference, null);
        }
        return 1;
    }

    private int applyPlain(Operation operation) {
        var request = operation.request();
        if (request.action() == StockAction.COUNT) {
            return (int) applyPlainCount(operation, null);
        }
        var balance = store.lockBalance(operation.businessId(), operation.product().id(), operation.variantId(), operation.locationId(), null);
        if (request.action().entry()) {
            receive(operation, balance, entryType(request.action()), request.quantity(), costOfEntry(request, balance), null);
        } else {
            requireAvailable(balance.quantity(), request.quantity());
            release(operation, balance, exitType(request.action()), request.quantity(), null);
        }
        return 1;
    }

    private int applyLot(Operation operation) {
        var request = operation.request();
        if (request.action() == StockAction.COUNT) {
            return (int) applyPlainCount(operation, lotFor(operation).id());
        }
        if (request.action().entry()) {
            var lot = lotFor(operation);
            var balance = store.lockBalance(operation.businessId(), operation.product().id(), operation.variantId(), operation.locationId(), lot.id());
            receive(operation, balance, entryType(request.action()), request.quantity(), costOfEntry(request, balance), null);
            return 1;
        }
        if (hasLotChoice(request)) {
            var lot = lotFor(operation);
            var balance = store.lockBalance(operation.businessId(), operation.product().id(), operation.variantId(), operation.locationId(), lot.id());
            requireAvailable(balance.quantity(), request.quantity());
            release(operation, balance, exitType(request.action()), request.quantity(), null);
            return 1;
        }
        return releaseFirstExpiring(operation);
    }

    /** Stock that expires first leaves first, unless the person names a lot. */
    private int releaseFirstExpiring(Operation operation) {
        var balances = store.lockLotBalances(operation.businessId(), operation.variantId(), operation.locationId());
        var available = balances.stream().mapToLong(Balance::quantity).sum();
        var pending = operation.request().quantity();
        requireAvailable(available, pending);
        var movements = 0;
        for (var balance : balances) {
            if (pending == 0) {
                break;
            }
            var taken = Math.min(balance.quantity(), pending);
            release(operation, balance, exitType(operation.request().action()), taken, null);
            pending -= taken;
            movements++;
        }
        return movements;
    }

    private StockStore.Lot lotFor(Operation operation) {
        var request = operation.request();
        var code = StockRules.lotCode(request.lotCode(), request.expiresOn());
        var existing = store.findLot(operation.businessId(), operation.product().id(), code);
        if (existing.isEmpty()) {
            if (!request.action().entry()) {
                throw DomainException.notFound();
            }
            return store.insertLot(operation.businessId(), operation.product().id(), code, request.expiresOn());
        }
        var lot = existing.get();
        if (request.expiresOn() != null && lot.expiresOn() != null && !request.expiresOn().equals(lot.expiresOn())) {
            throw new DomainException(Kind.CONFLICT, "LOT_EXPIRY_MISMATCH", "Ese lote ya está registrado con otra fecha de vencimiento.");
        }
        return lot;
    }

    private int applySerial(Operation operation) {
        var request = operation.request();
        if (request.action() == StockAction.COUNT) {
            throw invalid("COUNT_NOT_SUPPORTED", "Los productos con número de serie se revisan uno por uno.");
        }
        var serials = cleanSerials(request.serials(), operation.product().serialKind());
        if (request.quantity() != serials.size() * ONE_UNIT) {
            throw invalid("SERIALS_DO_NOT_MATCH", "La cantidad debe coincidir con los números de serie.");
        }
        var balance = store.lockBalance(operation.businessId(), operation.product().id(), operation.variantId(), operation.locationId(), null);
        var totalCost = request.action().entry() ? costOfEntry(request, balance) : 0;
        var assigned = 0L;
        for (var index = 0; index < serials.size(); index++) {
            if (request.action().entry()) {
                var upTo = StockRules.share(totalCost, index + 1L, serials.size());
                var serialId = admitSerial(operation, serials.get(index));
                balance = receive(operation, balance, entryType(request.action()), ONE_UNIT, upTo - assigned, serialId);
                assigned = upTo;
            } else {
                var serialId = takeSerial(operation, serials.get(index));
                balance = release(operation, balance, exitType(request.action()), ONE_UNIT, serialId);
            }
        }
        return serials.size();
    }

    private UUID admitSerial(Operation operation, String serial) {
        var existing = store.findSerial(operation.businessId(), operation.product().id(), serial);
        if (existing.isEmpty()) {
            return store.insertSerial(operation.businessId(), operation.product().id(), operation.variantId(), operation.locationId(), serial);
        }
        if (existing.get().inStock()) {
            throw new DomainException(Kind.CONFLICT, "SERIAL_TAKEN", "El número %s ya está en stock.".formatted(serial));
        }
        store.moveSerialIn(operation.businessId(), existing.get().id(), operation.variantId(), operation.locationId());
        return existing.get().id();
    }

    private UUID takeSerial(Operation operation, String serial) {
        var found = store.findSerial(operation.businessId(), operation.product().id(), serial)
                .filter(item -> item.inStock() && item.variantId().equals(operation.variantId()) && item.locationId().equals(operation.locationId()))
                .orElseThrow(() -> new DomainException(Kind.CONFLICT, "SERIAL_NOT_AVAILABLE", "El número %s no está disponible aquí.".formatted(serial)));
        store.moveSerialOut(operation.businessId(), found.id());
        return found.id();
    }

    private static List<String> cleanSerials(List<String> serials, SerialKind kind) {
        if (serials == null || serials.isEmpty()) {
            throw invalid("SERIALS_REQUIRED", "Escribe los números de serie.");
        }
        var clean = serials.stream().map(String::strip).filter(serial -> !serial.isEmpty()).toList();
        if (new HashSet<>(clean).size() != clean.size()) {
            throw invalid("SERIAL_REPEATED", "Hay números de serie repetidos.");
        }
        if (kind == SerialKind.IMEI) {
            clean.stream().filter(serial -> !StockRules.validImei(serial)).findFirst().ifPresent(serial -> {
                throw invalid("INVALID_IMEI", "El IMEI %s no es válido. Revisa los 15 dígitos.".formatted(serial));
            });
        }
        return clean;
    }

    private Balance receive(Operation operation, Balance balance, MovementType type, long quantity, long valueCents, UUID serialId) {
        var updated = new Balance(balance.id(), balance.lotId(), balance.quantity() + quantity, balance.valueCents() + valueCents);
        write(operation, updated, type, quantity, valueCents, serialId);
        return updated;
    }

    private Balance release(Operation operation, Balance balance, MovementType type, long quantity, UUID serialId) {
        var valueCents = StockRules.share(balance.valueCents(), quantity, balance.quantity());
        var updated = new Balance(balance.id(), balance.lotId(), balance.quantity() - quantity, balance.valueCents() - valueCents);
        write(operation, updated, type, -quantity, -valueCents, serialId);
        return updated;
    }

    private void write(Operation operation, Balance updated, MovementType type, long quantity, long valueCents, UUID serialId) {
        store.saveBalance(operation.businessId(), updated.id(), updated.quantity(), updated.valueCents());
        store.insertMovement(operation.businessId(), new Movement(
                operation.operationId(), type, operation.product().id(), operation.variantId(), operation.locationId(), updated.lotId(), serialId,
                quantity, valueCents, updated.quantity(), noteOf(operation.request()), operation.actorId(), null));
    }

    /** Without a known cost, new stock keeps the average of what is already on the shelf. */
    private static long costOfEntry(StockRequest request, Balance balance) {
        if (request.totalCostCents() != null) {
            return request.totalCostCents();
        }
        return balance.quantity() == 0 ? 0 : StockRules.share(balance.valueCents(), request.quantity(), balance.quantity());
    }

    private static long costOfGain(Operation operation, Balance balance, long difference) {
        if (operation.request().totalCostCents() != null) {
            return operation.request().totalCostCents();
        }
        return balance.quantity() == 0 ? 0 : StockRules.share(balance.valueCents(), difference, balance.quantity());
    }

    private static void requireAvailable(long available, long requested) {
        if (requested > available) {
            throw new DomainException(Kind.CONFLICT, "INSUFFICIENT_STOCK", "No hay suficiente stock para esta salida.");
        }
    }

    private static boolean hasLotChoice(StockRequest request) {
        return (request.lotCode() != null && !request.lotCode().isBlank()) || request.expiresOn() != null;
    }

    private static MovementType entryType(StockAction action) {
        return switch (action) {
            case OPENING -> MovementType.OPENING;
            case PURCHASE -> MovementType.PURCHASE;
            case ADJUSTMENT_IN -> MovementType.ADJUSTMENT_IN;
            default -> throw new IllegalArgumentException("Not an entry: " + action);
        };
    }

    private static MovementType exitType(StockAction action) {
        return switch (action) {
            case ADJUSTMENT_OUT -> MovementType.ADJUSTMENT_OUT;
            case LOSS -> MovementType.LOSS;
            case EXPIRED -> MovementType.EXPIRED;
            case INTERNAL_USE -> MovementType.INTERNAL_USE;
            default -> throw new IllegalArgumentException("Not an exit: " + action);
        };
    }

    private static String noteOf(StockRequest request) {
        return request.note() == null || request.note().isBlank() ? null : request.note().strip();
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
