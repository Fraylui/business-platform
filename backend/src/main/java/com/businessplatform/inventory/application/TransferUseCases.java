package com.businessplatform.inventory.application;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.inventory.SaleStock.Sellable;
import com.businessplatform.inventory.SaleStock.Variant;
import com.businessplatform.inventory.application.port.StockStore;
import com.businessplatform.inventory.application.port.StockStore.LotTaken;
import com.businessplatform.inventory.application.port.TransferStore;
import com.businessplatform.inventory.application.port.TransferStore.NewLine;
import com.businessplatform.inventory.application.port.TransferStore.NewTransfer;
import com.businessplatform.inventory.application.port.TransferStore.StoredLine;
import com.businessplatform.inventory.application.port.TransferStore.StoredTransfer;
import com.businessplatform.inventory.domain.InventoryModels.MovementType;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.StockRules;
import com.businessplatform.inventory.domain.TransferModels.ReceivedLine;
import com.businessplatform.inventory.domain.TransferModels.TransferLineRequest;
import com.businessplatform.inventory.domain.TransferModels.TransferRequest;
import com.businessplatform.inventory.domain.TransferModels.TransferRow;
import com.businessplatform.inventory.domain.TransferModels.TransferStatus;
import com.businessplatform.inventory.domain.TransferModels.TransferView;
import com.businessplatform.inventory.domain.TransferRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;

/**
 * Goods leave a branch, travel and arrive at another with the same cost, lots and serials. While on their way they are
 * in no branch's stock, so nobody can sell them. What did not arrive leaves the destination as a loss, with its reason.
 */
@Service
public class TransferUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final int LIST_LIMIT = 100;

    private final TransferStore transfers;
    private final StockStore stock;
    private final StockMoves moves;
    private final BusinessEvents events;
    private final Clock clock;

    public TransferUseCases(TransferStore transfers, StockStore stock, StockMoves moves, BusinessEvents events, Clock clock) {
        this.transfers = transfers;
        this.stock = stock;
        this.moves = moves;
        this.events = events;
        this.clock = clock;
    }

    public TransferView send(AccessContext context, TransferRequest request) {
        requireTransfer(context, request.fromBranchId());
        TransferRules.validateRoute(request.fromBranchId(), request.toBranchId());
        if (request.receiveNow()) {
            requireTransfer(context, request.toBranchId());
        }
        var businessId = context.businessId();
        return transfers.inTransaction(businessId, () -> {
            if (transfers.branchName(businessId, request.fromBranchId()).isEmpty() || transfers.branchName(businessId, request.toBranchId()).isEmpty()) {
                throw DomainException.notFound();
            }
            var id = UUID.randomUUID();
            var note = request.note() == null || request.note().isBlank() ? null : request.note().strip();
            transfers.insert(businessId, new NewTransfer(
                    id, transfers.nextNumber(businessId), request.fromBranchId(), request.toBranchId(), note, context.personId(), UUID.randomUUID()));
            var origin = stock.defaultLocation(businessId, request.fromBranchId()).orElseThrow(DomainException::notFound);
            var requests = request.lines();
            // Products are always locked in the same order, as a sale does, so the two never block each other forever.
            IntStream.range(0, requests.size()).boxed()
                    .sorted(Comparator.comparing(index -> requests.get(index).productId(), Comparator.nullsLast(Comparator.naturalOrder())))
                    .forEach(index -> transfers.insertLine(businessId, id, sendLine(context, origin, index, requests.get(index))));
            events.publish(businessId, new NewEvent(
                    "transfer.sent", "transfer", id, context.personId(), request.fromBranchId(), Map.of("lines", requests.size(), "to", request.toBranchId().toString())));
            if (request.receiveNow()) {
                var stored = transfers.lock(businessId, id).orElseThrow(DomainException::notFound);
                var everything = stored.lines().stream().map(line -> new ReceivedLine(line.id(), line.quantity(), serialsOf(businessId, line), null)).toList();
                receiveLocked(context, stored, everything);
            }
            return view(context, id);
        });
    }

    public TransferView receive(AccessContext context, UUID transferId, List<ReceivedLine> lines) {
        var businessId = context.businessId();
        return transfers.inTransaction(businessId, () -> {
            var stored = locked(context, transferId);
            requireTransfer(context, stored.toBranchId());
            receiveLocked(context, stored, lines);
            return view(context, transferId);
        });
    }

    /** Everything goes back to the origin, with its cost, lots and serials. */
    public TransferView cancel(AccessContext context, UUID transferId) {
        var businessId = context.businessId();
        return transfers.inTransaction(businessId, () -> {
            var stored = locked(context, transferId);
            requireTransfer(context, stored.fromBranchId());
            requireInTransit(stored);
            var closeOperation = UUID.randomUUID();
            var origin = stock.defaultLocation(businessId, stored.fromBranchId()).orElseThrow(DomainException::notFound);
            for (var line : sortedByProduct(stored.lines())) {
                var tracking = stock.lockProduct(businessId, line.productId()).orElseThrow(DomainException::notFound).tracking();
                bringIn(businessId, line, tracking, origin, closeOperation, context.personId(), lotsOf(businessId, line, tracking));
            }
            transfers.close(businessId, transferId, TransferStatus.CANCELLED, context.personId(), closeOperation);
            events.publish(businessId, new NewEvent("transfer.cancelled", "transfer", transferId, context.personId(), stored.fromBranchId(), Map.of()));
            return view(context, transferId);
        });
    }

    public TransferView detail(AccessContext context, UUID transferId) {
        var view = transfers.view(context.businessId(), transferId, false).orElseThrow(DomainException::notFound);
        if (!sees(context, view.fromBranchId()) && !sees(context, view.toBranchId())) {
            throw DomainException.notFound();
        }
        return view(context, transferId);
    }

    /** Only transfers that leave from or arrive at a branch where the person may transfer. */
    public List<TransferRow> list(AccessContext context, TransferStatus status, UUID branchId) {
        if (!context.owner() && !context.has(Permission.STOCK_TRANSFER)) {
            throw DomainException.forbidden();
        }
        var branches = context.owner() || context.allBranches() ? null : context.branchIds();
        return transfers.list(context.businessId(), branches, status, branchId, LIST_LIMIT).stream()
                .filter(row -> sees(context, row.fromBranchId()) || sees(context, row.toBranchId()))
                .toList();
    }

    private NewLine sendLine(AccessContext context, UUID origin, int position, TransferLineRequest request) {
        var businessId = context.businessId();
        if (request.productId() == null || request.presentationId() == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_LINE", "Revisa los productos del traspaso.");
        }
        var product = stock.lockProduct(businessId, request.productId()).orElseThrow(DomainException::notFound);
        var sellable = stock.lockSellable(businessId, request.productId()).orElseThrow(DomainException::notFound);
        if (sellable.service()) {
            throw new DomainException(Kind.UNPROCESSABLE, "TRANSFER_SERVICE", "%s es un servicio: no se traslada.".formatted(sellable.name()));
        }
        if (!sellable.active()) {
            throw new DomainException(Kind.CONFLICT, "PRODUCT_ARCHIVED", "%s ya no está activo.".formatted(sellable.name()));
        }
        var variant = variantOf(sellable, request.variantId());
        var presentation = sellable.presentations().stream()
                .filter(item -> item.id().equals(request.presentationId()))
                .findFirst()
                .orElseThrow(DomainException::notFound);
        var base = TransferRules.baseQuantity(request.quantity(), presentation.factor(), sellable.wholeUnitsOnly());
        var lineId = UUID.randomUUID();
        var taken = moves.take(businessId, product.tracking(), new StockMoves.Take(
                lineId, MovementType.TRANSFER_OUT, request.productId(), variant.id(), origin, base, request.serials(), false, today(), context.personId(),
                "No hay suficiente stock de %s para enviar.".formatted(sellable.name())));
        return new NewLine(
                lineId, position, request.productId(), variant.id(), presentation.id(), sellable.name(), variant.name(), presentation.name(), presentation.factor(),
                request.quantity(), base, taken.valueCents(), taken.serialIds());
    }

    private void receiveLocked(AccessContext context, StoredTransfer stored, List<ReceivedLine> received) {
        var businessId = context.businessId();
        requireInTransit(stored);
        var byLine = new HashMap<UUID, ReceivedLine>();
        for (var line : received) {
            if (line.lineId() == null || byLine.put(line.lineId(), line) != null) {
                throw invalidReceipt();
            }
        }
        if (byLine.size() != stored.lines().size() || stored.lines().stream().anyMatch(line -> !byLine.containsKey(line.id()))) {
            throw invalidReceipt();
        }
        var closeOperation = UUID.randomUUID();
        var destination = stock.defaultLocation(businessId, stored.toBranchId()).orElseThrow(DomainException::notFound);
        var outcome = new ArrayList<long[]>();
        for (var line : sortedByProduct(stored.lines())) {
            var arrived = byLine.get(line.id());
            var reason = arrived.reason() == null || arrived.reason().isBlank() ? null : arrived.reason().strip();
            TransferRules.validateReceived(line.quantity(), arrived.quantity(), reason);
            var tracking = stock.lockProduct(businessId, line.productId()).orElseThrow(DomainException::notFound).tracking();
            var lots = lotsOf(businessId, line, tracking);
            var receivedBase = arrived.quantity() == 0 ? 0 : StockRules.share(line.baseQuantity(), arrived.quantity(), line.quantity());
            var missingSerials = tracking == Tracking.SERIAL ? missingSerials(businessId, line, arrived) : List.<UUID>of();
            bringIn(businessId, line, tracking, destination, closeOperation, context.personId(), lots);
            var lost = line.baseQuantity() - receivedBase;
            if (lost > 0) {
                loseAtDestination(businessId, line, tracking, destination, closeOperation, context.personId(), lots, lost, missingSerials);
            }
            for (var serialId : line.serialIds()) {
                transfers.markSerial(businessId, line.id(), serialId, !missingSerials.contains(serialId));
            }
            transfers.saveReceived(businessId, line.id(), arrived.quantity(), arrived.quantity() < line.quantity() ? reason : null);
            outcome.add(new long[] {line.quantity(), arrived.quantity()});
        }
        var status = TransferRules.statusAfter(outcome);
        transfers.close(businessId, stored.id(), status, context.personId(), closeOperation);
        events.publish(businessId, new NewEvent(
                "transfer.received", "transfer", stored.id(), context.personId(), stored.toBranchId(), Map.of("short", status == TransferStatus.RECEIVED_SHORT)));
    }

    /** Units tracked by serial must say which ones arrived; the rest are the missing ones. */
    private List<UUID> missingSerials(UUID businessId, StoredLine line, ReceivedLine arrived) {
        var named = StockMoves.cleanSerials(arrived.serials());
        if (named.size() * ONE_UNIT != StockRules.share(line.baseQuantity(), arrived.quantity(), line.quantity())) {
            throw new DomainException(Kind.UNPROCESSABLE, "SERIALS_DO_NOT_MATCH", "Marca el número de serie de cada unidad que llegó.");
        }
        var numbers = transfers.serialNumbers(businessId, line.serialIds());
        var arrivedIds = new HashSet<UUID>();
        for (var serial : named) {
            var index = numbers.indexOf(serial);
            if (index < 0) {
                throw new DomainException(Kind.UNPROCESSABLE, "SERIAL_NOT_SENT", "El número %s no viene en este traspaso.".formatted(serial));
            }
            arrivedIds.add(line.serialIds().get(index));
        }
        return line.serialIds().stream().filter(id -> !arrivedIds.contains(id)).toList();
    }

    /** What left for this line, lot by lot; empty for goods without lots. Read before anything comes back. */
    private List<LotTaken> lotsOf(UUID businessId, StoredLine line, Tracking tracking) {
        return tracking == Tracking.LOT ? stock.lotsTakenBy(businessId, line.id(), line.variantId(), MovementType.TRANSFER_OUT, MovementType.TRANSFER_IN) : List.of();
    }

    /** Puts everything a line sent into a place, at the cost it left with. */
    private void bringIn(UUID businessId, StoredLine line, Tracking tracking, UUID locationId, UUID operationId, UUID actorId, List<LotTaken> lots) {
        switch (tracking) {
            case NONE -> moves.put(businessId, operationId, MovementType.TRANSFER_IN, line.productId(), line.variantId(), locationId, null, null,
                    line.baseQuantity(), line.valueCents(), actorId, line.id());
            case LOT -> {
                for (var lot : lots) {
                    moves.put(businessId, operationId, MovementType.TRANSFER_IN, line.productId(), line.variantId(), locationId, lot.lotId(), null,
                            lot.quantity(), lot.valueCents(), actorId, line.id());
                }
            }
            case SERIAL -> {
                var remaining = line.valueCents();
                for (var index = 0; index < line.serialIds().size(); index++) {
                    var serialId = line.serialIds().get(index);
                    var last = index == line.serialIds().size() - 1;
                    var value = last ? remaining : StockRules.share(line.valueCents(), ONE_UNIT, line.baseQuantity());
                    remaining -= value;
                    stock.moveSerialIn(businessId, serialId, line.variantId(), locationId);
                    moves.put(businessId, operationId, MovementType.TRANSFER_IN, line.productId(), line.variantId(), locationId, null, serialId,
                            ONE_UNIT, value, actorId, line.id());
                }
            }
        }
    }

    /** What did not arrive leaves the destination as a loss: from the last lots taken, or the serials that are missing. */
    private void loseAtDestination(UUID businessId, StoredLine line, Tracking tracking, UUID locationId, UUID operationId, UUID actorId,
                                   List<LotTaken> lots, long lost, List<UUID> missingSerials) {
        var take = new StockMoves.Take(operationId, MovementType.TRANSFER_LOSS, line.productId(), line.variantId(), locationId, lost, List.of(), false, today(),
                actorId, "");
        switch (tracking) {
            case NONE -> moves.release(businessId, take, stock.lockBalance(businessId, line.productId(), line.variantId(), locationId, null), lost, null);
            case LOT -> {
                var pending = lost;
                for (var index = lots.size() - 1; index >= 0 && pending > 0; index--) {
                    var balance = stock.lockBalance(businessId, line.productId(), line.variantId(), locationId, lots.get(index).lotId());
                    var quantity = Math.min(Math.min(pending, lots.get(index).quantity()), balance.quantity());
                    moves.release(businessId, take, balance, quantity, null);
                    pending -= quantity;
                }
            }
            case SERIAL -> {
                for (var serialId : missingSerials) {
                    stock.moveSerialOut(businessId, serialId);
                    moves.release(businessId, take, stock.lockBalance(businessId, line.productId(), line.variantId(), locationId, null), ONE_UNIT, serialId);
                }
            }
        }
    }

    private List<String> serialsOf(UUID businessId, StoredLine line) {
        return line.serialIds().isEmpty() ? List.of() : transfers.serialNumbers(businessId, line.serialIds());
    }

    private StoredTransfer locked(AccessContext context, UUID transferId) {
        var stored = transfers.lock(context.businessId(), transferId).orElseThrow(DomainException::notFound);
        if (!sees(context, stored.fromBranchId()) && !sees(context, stored.toBranchId())) {
            throw DomainException.notFound();
        }
        return stored;
    }

    private TransferView view(AccessContext context, UUID transferId) {
        var withoutCost = transfers.view(context.businessId(), transferId, false).orElseThrow(DomainException::notFound);
        var withCost = context.allows(Permission.COST_VIEW, withoutCost.fromBranchId(), context.personId())
                || context.allows(Permission.COST_VIEW, withoutCost.toBranchId(), context.personId());
        return withCost ? transfers.view(context.businessId(), transferId, true).orElseThrow(DomainException::notFound) : withoutCost;
    }

    private static List<StoredLine> sortedByProduct(List<StoredLine> lines) {
        return lines.stream().sorted(Comparator.comparing(StoredLine::productId)).toList();
    }

    private static Variant variantOf(Sellable product, UUID requested) {
        if (requested == null) {
            if (product.variants().size() > 1) {
                throw new DomainException(Kind.UNPROCESSABLE, "VARIANT_REQUIRED", "Elige la variante de %s.".formatted(product.name()));
            }
            return product.variants().getFirst();
        }
        return product.variants().stream().filter(item -> item.id().equals(requested)).findFirst().orElseThrow(DomainException::notFound);
    }

    private static void requireInTransit(StoredTransfer stored) {
        if (stored.status() != TransferStatus.IN_TRANSIT) {
            throw new DomainException(Kind.CONFLICT, "TRANSFER_CLOSED", "Este traspaso ya se recibió o se canceló.");
        }
    }

    private static void requireTransfer(AccessContext context, UUID branchId) {
        if (!sees(context, branchId)) {
            throw DomainException.forbidden();
        }
    }

    private static boolean sees(AccessContext context, UUID branchId) {
        return context.allows(Permission.STOCK_TRANSFER, branchId, context.personId());
    }

    private static DomainException invalidReceipt() {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_RECEIPT", "Indica lo que llegó de cada producto, una vez cada uno.");
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }
}
