package com.businessplatform.inventory.application;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.application.port.StockStore;
import com.businessplatform.inventory.application.port.StockStore.Balance;
import com.businessplatform.inventory.application.port.StockStore.Movement;
import com.businessplatform.inventory.domain.InventoryModels.MovementType;
import com.businessplatform.inventory.domain.StockRules;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Takes sold goods out of the ledger, never touching expired lots. */
@Service
public class SaleStockUseCases implements SaleStock {

    private final StockStore store;
    private final BusinessEvents events;

    public SaleStockUseCases(StockStore store, BusinessEvents events) {
        this.store = store;
        this.events = events;
    }

    @Override
    public Optional<Sellable> lockForSale(UUID businessId, UUID productId) {
        return store.lockSellable(businessId, productId);
    }

    @Override
    public boolean hadPriceSince(UUID businessId, UUID productId, String presentationName, long priceCents, Instant since) {
        return store.hadPriceSince(businessId, productId, presentationName, priceCents, since);
    }

    @Override
    public Withdrawn withdraw(UUID businessId, Withdrawal withdrawal) {
        var product = store.lockProduct(businessId, withdrawal.productId()).orElseThrow(DomainException::notFound);
        var locationId = store.defaultLocation(businessId, withdrawal.branchId()).orElseThrow(DomainException::notFound);
        var before = store.branchLevel(businessId, withdrawal.productId(), withdrawal.branchId());
        var withdrawn = switch (product.tracking()) {
            case NONE -> withdrawPlain(businessId, withdrawal, locationId);
            case LOT -> withdrawLots(businessId, withdrawal, locationId);
            case SERIAL -> withdrawSerials(businessId, withdrawal, locationId);
        };
        var after = store.branchLevel(businessId, withdrawal.productId(), withdrawal.branchId());
        // Once, when the sale crosses the line: not again for every sale while it stays low.
        if (after.minimum() > 0 && before.stock() > after.minimum() && after.stock() <= after.minimum()) {
            events.publish(businessId, new NewEvent(
                    "stock.low", "product", withdrawal.productId(), withdrawal.actorId(), withdrawal.branchId(),
                    Map.of("stock", after.stock(), "minimum", after.minimum())));
        }
        return withdrawn;
    }

    /** Plain goods may be on the shelf without being registered, so the owner decides what happens. */
    private Withdrawn withdrawPlain(UUID businessId, Withdrawal withdrawal, UUID locationId) {
        var balance = store.lockBalance(businessId, withdrawal.productId(), withdrawal.variantId(), locationId, null);
        var taken = Math.min(balance.quantity(), withdrawal.quantity());
        var shortage = withdrawal.quantity() - taken;
        if (shortage > 0 && !withdrawal.allowShortage()) {
            throw insufficientStock();
        }
        var cost = taken == 0 ? 0 : release(businessId, withdrawal, locationId, balance, taken, null);
        return new Withdrawn(cost, shortage);
    }

    /** What expires first leaves first. A lot must be known, so it can never be sold short. */
    private Withdrawn withdrawLots(UUID businessId, Withdrawal withdrawal, UUID locationId) {
        var balances = store.lockSellableLots(businessId, withdrawal.variantId(), locationId, withdrawal.today());
        var available = balances.stream().mapToLong(Balance::quantity).sum();
        if (available < withdrawal.quantity()) {
            if (store.hasExpiredStock(businessId, withdrawal.variantId(), locationId, withdrawal.today())) {
                throw new DomainException(Kind.CONFLICT, "PRODUCT_EXPIRED", "Lo que queda de este producto está vencido y no se puede vender.");
            }
            throw insufficientStock();
        }
        var pending = withdrawal.quantity();
        var cost = 0L;
        for (var balance : balances) {
            if (pending == 0) {
                break;
            }
            var taken = Math.min(balance.quantity(), pending);
            cost += release(businessId, withdrawal, locationId, balance, taken, null);
            pending -= taken;
        }
        return new Withdrawn(cost, 0);
    }

    private Withdrawn withdrawSerials(UUID businessId, Withdrawal withdrawal, UUID locationId) {
        var serials = cleanSerials(withdrawal.serials());
        if (withdrawal.quantity() != serials.size() * ONE_UNIT) {
            throw new DomainException(Kind.UNPROCESSABLE, "SERIALS_DO_NOT_MATCH", "Elige una unidad por cada producto vendido.");
        }
        var balance = store.lockBalance(businessId, withdrawal.productId(), withdrawal.variantId(), locationId, null);
        var cost = 0L;
        for (var serial : serials) {
            var serialId = takeSerial(businessId, withdrawal, locationId, serial);
            var value = release(businessId, withdrawal, locationId, balance, ONE_UNIT, serialId);
            balance = new Balance(balance.id(), balance.lotId(), balance.quantity() - ONE_UNIT, balance.valueCents() - value);
            cost += value;
        }
        return new Withdrawn(cost, 0);
    }

    private UUID takeSerial(UUID businessId, Withdrawal withdrawal, UUID locationId, String serial) {
        var found = store.findSerial(businessId, withdrawal.productId(), serial)
                .filter(item -> item.inStock() && withdrawal.variantId().equals(item.variantId()) && locationId.equals(item.locationId()))
                .orElseThrow(() -> new DomainException(Kind.CONFLICT, "SERIAL_NOT_AVAILABLE", "El número %s no está disponible aquí.".formatted(serial)));
        store.moveSerialOut(businessId, found.id());
        return found.id();
    }

    private long release(UUID businessId, Withdrawal withdrawal, UUID locationId, Balance balance, long quantity, UUID serialId) {
        var value = StockRules.share(balance.valueCents(), quantity, balance.quantity());
        var remaining = balance.quantity() - quantity;
        store.saveBalance(businessId, balance.id(), remaining, balance.valueCents() - value);
        store.insertMovement(businessId, new Movement(
                withdrawal.operationId(), withdrawal.purpose() == Purpose.LAYAWAY ? MovementType.LAYAWAY : MovementType.SALE, withdrawal.productId(), withdrawal.variantId(), locationId, balance.lotId(), serialId,
                -quantity, -value, remaining, null, withdrawal.actorId(), null));
        return value;
    }

    @Override
    public void takeBack(UUID businessId, TakeBack back) {
        var product = store.lockProduct(businessId, back.productId()).orElseThrow(DomainException::notFound);
        var locationId = store.defaultLocation(businessId, back.branchId()).orElseThrow(DomainException::notFound);
        switch (product.tracking()) {
            case NONE -> putBack(businessId, back, locationId, null, back.quantity(), back.valueCents(), null);
            case LOT -> takeBackLots(businessId, back, locationId);
            case SERIAL -> takeBackSerials(businessId, back, locationId);
        }
    }

    /** Lots refill in the order the sale took them, never beyond what it took from each. */
    private void takeBackLots(UUID businessId, TakeBack back, UUID locationId) {
        var pending = back.quantity();
        for (var lot : store.lotsTakenBy(businessId, back.saleId(), back.variantId(), out(back.purpose()), in(back.purpose()))) {
            if (pending == 0) {
                break;
            }
            var quantity = Math.min(lot.quantity(), pending);
            if (quantity <= 0) {
                continue;
            }
            var value = StockRules.share(back.valueCents(), quantity, back.quantity());
            putBack(businessId, back, locationId, lot.lotId(), quantity, value, null);
            pending -= quantity;
        }
        if (pending > 0) {
            throw new DomainException(Kind.UNPROCESSABLE, "RETURN_EXCEEDS_SALE", "No se puede devolver más de lo que se vendió.");
        }
    }

    private void takeBackSerials(UUID businessId, TakeBack back, UUID locationId) {
        var serials = cleanSerials(back.serials());
        if (back.quantity() != serials.size() * ONE_UNIT) {
            throw new DomainException(Kind.UNPROCESSABLE, "SERIALS_DO_NOT_MATCH", "Indica el número de serie de cada unidad devuelta.");
        }
        var taken = store.serialsTakenBy(businessId, back.saleId(), back.variantId(), out(back.purpose()));
        for (var serial : serials) {
            var found = store.findSerial(businessId, back.productId(), serial)
                    .filter(item -> taken.stream().anyMatch(sold -> sold.id().equals(item.id())))
                    .orElseThrow(() -> new DomainException(Kind.UNPROCESSABLE, "SERIAL_NOT_SOLD", "El número %s no salió en esta venta.".formatted(serial)));
            store.moveSerialIn(businessId, found.id(), back.variantId(), locationId);
            putBack(businessId, back, locationId, null, ONE_UNIT, StockRules.share(back.valueCents(), ONE_UNIT, back.quantity()), found.id());
        }
    }

    private void putBack(UUID businessId, TakeBack back, UUID locationId, UUID lotId, long quantity, long value, UUID serialId) {
        var balance = store.lockBalance(businessId, back.productId(), back.variantId(), locationId, lotId);
        var after = balance.quantity() + quantity;
        store.saveBalance(businessId, balance.id(), after, balance.valueCents() + value);
        store.insertMovement(businessId, new Movement(
                back.returnId(), in(back.purpose()), back.productId(), back.variantId(), locationId, lotId, serialId, quantity, value, after, null,
                back.actorId(), back.saleId()));
    }

    private static MovementType out(Purpose purpose) {
        return purpose == Purpose.LAYAWAY ? MovementType.LAYAWAY : MovementType.SALE;
    }

    private static MovementType in(Purpose purpose) {
        return purpose == Purpose.LAYAWAY ? MovementType.LAYAWAY_RELEASE : MovementType.RETURN;
    }

    private static List<String> cleanSerials(List<String> serials) {
        return serials == null ? List.of() : serials.stream().map(String::strip).filter(serial -> !serial.isEmpty()).distinct().toList();
    }

    private static DomainException insufficientStock() {
        return new DomainException(Kind.CONFLICT, "INSUFFICIENT_STOCK", "No hay suficiente stock para esta venta.");
    }
}
