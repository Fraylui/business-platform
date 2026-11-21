package com.businessplatform.inventory.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.PurchaseStock.PriceChange;
import com.businessplatform.inventory.application.port.MarginStore;
import com.businessplatform.inventory.domain.MarginRules;
import com.businessplatform.inventory.domain.MarginRules.MarginItem;
import com.businessplatform.inventory.domain.MarginRules.MarginList;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.Comparator;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Finds the prices that leave too little, or lose money, and lets whoever may change prices fix them in one step. */
@Service
public class MarginUseCases {

    private static final int SHOWN = 100;

    private final MarginStore store;
    private final StockUseCases stock;

    public MarginUseCases(MarginStore store, StockUseCases stock) {
        this.store = store;
        this.stock = stock;
    }

    /** Prices under the target margin, those that lose money first. Only for whoever sees costs. */
    public MarginList thin(AccessContext context, UUID branchId, int targetPercent) {
        if (targetPercent < 1 || targetPercent > 80) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_TARGET", "Elige un margen entre 1 % y 80 %.");
        }
        if (!context.allows(Permission.COST_VIEW, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        if (!store.branchExists(context.businessId(), branchId)) {
            throw DomainException.notFound();
        }
        var items = store.pricedCosts(context.businessId(), branchId).stream()
                .map(row -> new MarginItem(
                        row.productId(),
                        row.presentationId(),
                        row.name(),
                        row.priceCents(),
                        row.costCents(),
                        MarginRules.marginPercent(row.priceCents(), row.costCents()),
                        MarginRules.suggestedPrice(row.costCents(), targetPercent)))
                .filter(item -> item.marginPercent() < targetPercent)
                .sorted(Comparator.comparingInt(MarginItem::marginPercent).thenComparing(MarginItem::name))
                .limit(SHOWN)
                .toList();
        return new MarginList(targetPercent, items);
    }

    /** Changes one price, only if it is still the one the person saw. */
    public void changePrice(AccessContext context, UUID productId, UUID presentationId, long seenPriceCents, long newPriceCents) {
        if (!context.has(Permission.PRICE_CHANGE)) {
            throw DomainException.forbidden();
        }
        stock.changePrice(context.businessId(), new PriceChange(productId, presentationId, seenPriceCents, newPriceCents, context.personId()));
    }
}
