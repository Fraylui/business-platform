package com.businessplatform.inventory.application;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.application.port.StockStore;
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
    private final StockMoves moves;

    public SaleStockUseCases(StockStore store, BusinessEvents events, StockMoves moves) {
        this.store = store;
        this.events = events;
        this.moves = moves;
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
        var taken = moves.take(businessId, product.tracking(), new StockMoves.Take(
                withdrawal.operationId(), out(withdrawal.purpose()), withdrawal.productId(), withdrawal.variantId(), locationId, withdrawal.quantity(),
                withdrawal.serials(), withdrawal.allowShortage(), withdrawal.today(), withdrawal.actorId(), "No hay suficiente stock para esta venta."));
        var withdrawn = new Withdrawn(taken.valueCents(), taken.shortage());
        var after = store.branchLevel(businessId, withdrawal.productId(), withdrawal.branchId());
        // Once, when the sale crosses the line: not again for every sale while it stays low.
        if (after.minimum() > 0 && before.stock() > after.minimum() && after.stock() <= after.minimum()) {
            events.publish(businessId, new NewEvent(
                    "stock.low", "product", withdrawal.productId(), withdrawal.actorId(), withdrawal.branchId(),
                    Map.of("stock", after.stock(), "minimum", after.minimum())));
        }
        return withdrawn;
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
        var serials = StockMoves.cleanSerials(back.serials());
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
        moves.put(businessId, back.returnId(), in(back.purpose()), back.productId(), back.variantId(), locationId, lotId, serialId, quantity, value,
                back.actorId(), back.saleId());
    }

    private static MovementType out(Purpose purpose) {
        return purpose == Purpose.LAYAWAY ? MovementType.LAYAWAY : MovementType.SALE;
    }

    private static MovementType in(Purpose purpose) {
        return purpose == Purpose.LAYAWAY ? MovementType.LAYAWAY_RELEASE : MovementType.RETURN;
    }
}
