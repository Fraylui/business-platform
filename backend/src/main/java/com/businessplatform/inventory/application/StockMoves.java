package com.businessplatform.inventory.application;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.StockStore;
import com.businessplatform.inventory.application.port.StockStore.Balance;
import com.businessplatform.inventory.application.port.StockStore.Movement;
import com.businessplatform.inventory.domain.InventoryModels.MovementType;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.StockRules;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Takes goods out of one place in the ledger and puts them in another, the same way for a sale, a layaway or a transfer:
 * what expires first leaves first, an expired lot never leaves, and a serial leaves only from where it is.
 */
@Component
public class StockMoves {

    private final StockStore store;

    public StockMoves(StockStore store) {
        this.store = store;
    }

    /**
     * {@code quantity} is in thousandths of the base unit. {@code shortMessage} says, in the words of the operation, that
     * there is not enough. A shortage is allowed only for goods without tracking.
     */
    public record Take(
            UUID operationId,
            MovementType type,
            UUID productId,
            UUID variantId,
            UUID locationId,
            long quantity,
            List<String> serials,
            boolean allowShortage,
            LocalDate today,
            UUID actorId,
            String shortMessage) {}

    /** {@code serialIds} are the units that left, in the order they were asked for. */
    public record Taken(long valueCents, long shortage, List<UUID> serialIds) {}

    public Taken take(UUID businessId, Tracking tracking, Take take) {
        return switch (tracking) {
            case NONE -> takePlain(businessId, take);
            case LOT -> takeLots(businessId, take);
            case SERIAL -> takeSerials(businessId, take);
        };
    }

    /** Puts goods into a place; {@code sourceOperationId} names the operation they come back or arrive from. */
    public void put(UUID businessId, UUID operationId, MovementType type, UUID productId, UUID variantId, UUID locationId, UUID lotId, UUID serialId,
                    long quantity, long valueCents, UUID actorId, UUID sourceOperationId) {
        var balance = store.lockBalance(businessId, productId, variantId, locationId, lotId);
        var after = balance.quantity() + quantity;
        store.saveBalance(businessId, balance.id(), after, balance.valueCents() + valueCents);
        store.insertMovement(businessId, new Movement(
                operationId, type, productId, variantId, locationId, lotId, serialId, quantity, valueCents, after, null, actorId, sourceOperationId));
    }

    /** Takes a known amount out of one balance, lot or serial, at that balance's own cost. */
    public long release(UUID businessId, Take take, Balance balance, long quantity, UUID serialId) {
        var value = StockRules.share(balance.valueCents(), quantity, balance.quantity());
        var remaining = balance.quantity() - quantity;
        store.saveBalance(businessId, balance.id(), remaining, balance.valueCents() - value);
        store.insertMovement(businessId, new Movement(
                take.operationId(), take.type(), take.productId(), take.variantId(), take.locationId(), balance.lotId(), serialId,
                -quantity, -value, remaining, null, take.actorId(), null));
        return value;
    }

    /** Plain goods may be on the shelf without being registered, so the operation decides whether that is allowed. */
    private Taken takePlain(UUID businessId, Take take) {
        var balance = store.lockBalance(businessId, take.productId(), take.variantId(), take.locationId(), null);
        var taken = Math.min(balance.quantity(), take.quantity());
        var shortage = take.quantity() - taken;
        if (shortage > 0 && !take.allowShortage()) {
            throw insufficient(take);
        }
        var cost = taken == 0 ? 0 : release(businessId, take, balance, taken, null);
        return new Taken(cost, shortage, List.of());
    }

    /** A lot must be known, so it can never leave short. */
    private Taken takeLots(UUID businessId, Take take) {
        var balances = store.lockSellableLots(businessId, take.variantId(), take.locationId(), take.today());
        var available = balances.stream().mapToLong(Balance::quantity).sum();
        if (available < take.quantity()) {
            if (store.hasExpiredStock(businessId, take.variantId(), take.locationId(), take.today())) {
                throw new DomainException(Kind.CONFLICT, "PRODUCT_EXPIRED", "Lo que queda de este producto está vencido y no se puede %s.".formatted(selling(take) ? "vender" : "enviar"));
            }
            throw insufficient(take);
        }
        var pending = take.quantity();
        var cost = 0L;
        for (var balance : balances) {
            if (pending == 0) {
                break;
            }
            var taken = Math.min(balance.quantity(), pending);
            cost += release(businessId, take, balance, taken, null);
            pending -= taken;
        }
        return new Taken(cost, 0, List.of());
    }

    private Taken takeSerials(UUID businessId, Take take) {
        var serials = cleanSerials(take.serials());
        if (take.quantity() != serials.size() * ONE_UNIT) {
            throw new DomainException(Kind.UNPROCESSABLE, "SERIALS_DO_NOT_MATCH", selling(take) ? "Elige una unidad por cada producto vendido." : "Elige el número de serie de cada unidad.");
        }
        var balance = store.lockBalance(businessId, take.productId(), take.variantId(), take.locationId(), null);
        var cost = 0L;
        var ids = new ArrayList<UUID>();
        for (var serial : serials) {
            var found = store.findSerial(businessId, take.productId(), serial)
                    .filter(item -> item.inStock() && take.variantId().equals(item.variantId()) && take.locationId().equals(item.locationId()))
                    .orElseThrow(() -> new DomainException(Kind.CONFLICT, "SERIAL_NOT_AVAILABLE", "El número %s no está disponible aquí.".formatted(serial)));
            store.moveSerialOut(businessId, found.id());
            var value = release(businessId, take, balance, ONE_UNIT, found.id());
            balance = new Balance(balance.id(), balance.lotId(), balance.quantity() - ONE_UNIT, balance.valueCents() - value);
            cost += value;
            ids.add(found.id());
        }
        return new Taken(cost, 0, ids);
    }

    static List<String> cleanSerials(List<String> serials) {
        return serials == null ? List.of() : serials.stream().map(String::strip).filter(serial -> !serial.isEmpty()).distinct().toList();
    }

    private static boolean selling(Take take) {
        return take.type() == MovementType.SALE || take.type() == MovementType.LAYAWAY;
    }

    private static DomainException insufficient(Take take) {
        return new DomainException(Kind.CONFLICT, "INSUFFICIENT_STOCK", take.shortMessage());
    }
}
