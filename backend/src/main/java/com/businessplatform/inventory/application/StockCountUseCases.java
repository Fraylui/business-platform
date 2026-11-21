package com.businessplatform.inventory.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.StockCountStore;
import com.businessplatform.inventory.application.port.StockCountStore.Header;
import com.businessplatform.inventory.application.port.StockCountStore.Row;
import com.businessplatform.inventory.domain.StockCountModels.CountConfirmed;
import com.businessplatform.inventory.domain.ProductRules;
import com.businessplatform.inventory.domain.StockCountModels.CountLine;
import com.businessplatform.inventory.domain.StockCountModels.CountPending;
import com.businessplatform.inventory.domain.StockCountModels.CountStatus;
import com.businessplatform.inventory.domain.StockCountModels.StockCount;
import com.businessplatform.inventory.domain.StockRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * A guided count: whoever sells may count, only whoever adjusts stock starts, reviews and confirms. Each line keeps the
 * stock the system had when it was counted; at confirmation only that difference is applied, so what was sold or bought
 * while counting never turns into a false loss or gain.
 */
@Service
public class StockCountUseCases {

    private static final int PENDING_SHOWN = 200;

    /** A billion units: more than any shop holds, far below where sums of stock could overflow. */
    public static final long MOST_COUNTED = 1_000_000_000_000L;

    private final StockCountStore store;
    private final StockUseCases stock;

    public StockCountUseCases(StockCountStore store, StockUseCases stock) {
        this.store = store;
        this.stock = stock;
    }

    public StockCount start(AccessContext context, UUID branchId, String name) {
        requireManager(context, branchId);
        requireBranch(context, branchId);
        var title = name == null || name.isBlank() ? "Toma de inventario" : name.strip();
        if (title.length() > 80) {
            throw new DomainException(Kind.UNPROCESSABLE, "NAME_TOO_LONG", "El nombre puede tener hasta 80 letras.");
        }
        var id = store.start(context.businessId(), branchId, title, context.personId())
                .orElseThrow(() -> new DomainException(Kind.CONFLICT, "COUNT_ALREADY_OPEN", "Ya hay una toma de inventario abierta en este local."));
        return view(context, store.find(context.businessId(), id).orElseThrow());
    }

    /** The count open at a branch, if any. */
    public Optional<StockCount> current(AccessContext context, UUID branchId) {
        requireCounter(context, branchId);
        requireBranch(context, branchId);
        return store.open(context.businessId(), branchId).map(header -> view(context, header));
    }

    public StockCount get(AccessContext context, UUID countId) {
        var header = store.find(context.businessId(), countId).orElseThrow(DomainException::notFound);
        requireCounter(context, header.branchId());
        return view(context, header);
    }

    /** What is left to count whose name has every word typed, for shops with more items than the screen lists at once. */
    public List<CountPending> pending(AccessContext context, UUID countId, String query) {
        var header = store.find(context.businessId(), countId).orElseThrow(DomainException::notFound);
        requireCounter(context, header.branchId());
        var words = query == null || query.isBlank() ? List.<String>of() : List.of(ProductRules.searchText(query, null).split(" "));
        return store.pending(context.businessId(), countId, words.subList(0, Math.min(words.size(), 5)), 40);
    }

    /** Records what is on the shelf; counting the same item again replaces the earlier count. */
    public StockCount count(AccessContext context, UUID countId, UUID productId, UUID variantId, long quantity) {
        if (quantity < 0 || quantity > MOST_COUNTED) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_QUANTITY", "La cantidad no puede ser negativa.");
        }
        var businessId = context.businessId();
        var header = store.inTransaction(businessId, () -> {
            var locked = store.lock(businessId, countId).orElseThrow(DomainException::notFound);
            requireCounter(context, locked.branchId());
            requireOpen(locked);
            var countable = store.countable(businessId, productId)
                    .orElseThrow(() -> new DomainException(Kind.UNPROCESSABLE, "NOT_COUNTABLE", "Este producto se cuenta desde su ficha, por lote o por serie."));
            var variant = variantId != null ? variantId : single(countable);
            if (!countable.variantIds().contains(variant)) {
                throw DomainException.notFound();
            }
            store.saveLine(businessId, countId, productId, variant, quantity, store.stockOf(businessId, variant, locked.branchId()), context.personId());
            return locked;
        });
        return view(context, header);
    }

    /**
     * Applies every difference in one operation; what was not counted does not change. The manager says what they reviewed
     * (how many lines and the latest one), so lines counted afterwards are never applied unseen. Items that can no longer
     * be counted this way (archived, or now tracked by lot or serial) are left out instead of blocking the rest.
     */
    public CountConfirmed confirm(AccessContext context, UUID countId, int reviewedLines, Instant reviewedUntil) {
        return confirm(context, countId, new Reviewed(reviewedLines, reviewedUntil));
    }

    /** For screens from before the review was sent: they confirm what is there, as they always did. */
    public CountConfirmed confirm(AccessContext context, UUID countId) {
        return confirm(context, countId, (Reviewed) null);
    }

    private record Reviewed(int lines, Instant until) {}

    private CountConfirmed confirm(AccessContext context, UUID countId, Reviewed reviewed) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var header = store.lock(businessId, countId).orElseThrow(DomainException::notFound);
            requireManager(context, header.branchId());
            requireOpen(header);
            var lines = store.lines(businessId, countId, header.branchId());
            var latest = lines.stream().map(Row::countedAt).max(Instant::compareTo).orElse(null);
            if (reviewed != null && (lines.size() != reviewed.lines() || (latest != null && (reviewed.until() == null || latest.isAfter(reviewed.until()))))) {
                throw new DomainException(Kind.CONFLICT, "COUNT_CHANGED", "Se contó algo más mientras revisabas. Revisa otra vez antes de confirmar.");
            }
            var operationId = UUID.randomUUID();
            var adjusted = 0;
            var skipped = 0;
            var movements = 0L;
            for (var line : lines) {
                var difference = line.counted() - line.expected();
                if (difference != 0 && store.countable(businessId, line.productId()).isEmpty()) {
                    skipped++;
                } else if (difference != 0) {
                    movements += stock.applyCounted(businessId, operationId, header.branchId(), context.personId(), line.productId(), line.variantId(), difference);
                    adjusted++;
                }
            }
            store.close(businessId, countId, CountStatus.CONFIRMED, context.personId(), operationId);
            return new CountConfirmed(countId, adjusted, skipped, movements);
        });
    }

    public void cancel(AccessContext context, UUID countId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var header = store.lock(businessId, countId).orElseThrow(DomainException::notFound);
            requireManager(context, header.branchId());
            requireOpen(header);
            store.close(businessId, countId, CountStatus.CANCELLED, context.personId(), null);
            return null;
        });
    }

    private StockCount view(AccessContext context, Header header) {
        var businessId = context.businessId();
        var manager = context.allows(Permission.STOCK_ADJUST, header.branchId(), context.personId());
        var costs = manager && context.allows(Permission.COST_VIEW, header.branchId(), context.personId());
        var rows = store.lines(businessId, header.id(), header.branchId());
        var lines = rows.stream().map(row -> line(row, manager, costs)).toList();
        Long missing = null;
        Long found = null;
        if (costs) {
            missing = lines.stream().mapToLong(line -> Math.min(0, line.differenceValueCents())).sum() * -1;
            found = lines.stream().mapToLong(line -> Math.max(0, line.differenceValueCents())).sum();
        }
        var open = header.status() == CountStatus.OPEN;
        return new StockCount(
                header.id(),
                header.branchId(),
                header.name(),
                header.status(),
                header.startedAt(),
                header.startedBy(),
                lines,
                open ? store.pending(businessId, header.id(), List.of(), PENDING_SHOWN) : List.of(),
                open ? store.pendingTotal(businessId, header.id()) : 0,
                missing,
                found,
                open && manager);
    }

    /** The difference is valued at the average cost of what is on the shelf now. */
    private static CountLine line(Row row, boolean manager, boolean costs) {
        var difference = row.counted() - row.expected();
        Long value = null;
        if (costs) {
            value = row.stockNow() == 0 ? 0 : Long.signum(difference) * StockRules.share(row.valueNow(), Math.abs(difference), row.stockNow());
        }
        return new CountLine(
                row.productId(),
                row.variantId(),
                row.name(),
                row.unit(),
                row.counted(),
                manager ? row.expected() : null,
                manager ? difference : null,
                value,
                row.countedBy(),
                row.countedAt());
    }

    private static UUID single(StockCountStore.Countable countable) {
        if (countable.variantIds().size() != 1) {
            throw new DomainException(Kind.UNPROCESSABLE, "VARIANT_REQUIRED", "Elige la variante.");
        }
        return countable.variantIds().getFirst();
    }

    private void requireBranch(AccessContext context, UUID branchId) {
        if (branchId == null || !store.branchExists(context.businessId(), branchId)) {
            throw DomainException.notFound();
        }
    }

    private static void requireManager(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.STOCK_ADJUST, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
    }

    private static void requireCounter(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.STOCK_ADJUST, branchId, context.personId()) && !context.allows(Permission.SALES_SELL, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
    }

    private static void requireOpen(Header header) {
        if (header.status() != CountStatus.OPEN) {
            throw new DomainException(Kind.CONFLICT, "COUNT_CLOSED", "Esta toma de inventario ya se cerró.");
        }
    }
}
