package com.businessplatform.purchase.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.purchase.application.port.ReorderStore;
import com.businessplatform.purchase.application.port.ReorderStore.Candidate;
import com.businessplatform.purchase.domain.ReorderModels.Demand;
import com.businessplatform.purchase.domain.ReorderModels.ReorderGroup;
import com.businessplatform.purchase.domain.ReorderModels.ReorderItem;
import com.businessplatform.purchase.domain.ReorderModels.ReorderList;
import com.businessplatform.purchase.domain.ReorderRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Suggests what to buy again: enough of what sells to last the days chosen, never under each product's minimum, in the
 * pack size and from the supplier it was last bought from.
 */
@Service
public class ReorderUseCases {

    /** Four whole weeks, so every weekday weighs the same. */
    static final int SOLD_DAYS = 28;

    private static final int ONE_UNIT = 1000;

    private final ReorderStore store;
    private final Clock clock;

    public ReorderUseCases(ReorderStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public ReorderList suggestions(AccessContext context, UUID branchId, int coverDays) {
        if (coverDays < 3 || coverDays > 60) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_COVER", "Elige entre 3 y 60 días.");
        }
        var me = context.personId();
        if (!context.allows(Permission.PURCHASE_REGISTER, branchId, me) && !context.allows(Permission.PURCHASE_VIEW, branchId, me)) {
            throw DomainException.forbidden();
        }
        if (!store.branchExists(context.businessId(), branchId)) {
            throw DomainException.notFound();
        }
        var withCosts = context.allows(Permission.COST_VIEW, branchId, me);
        var since = clock.instant().minus(Duration.ofDays(SOLD_DAYS));
        var items = new LinkedHashMap<Candidate, ReorderItem>();
        for (var candidate : store.candidates(context.businessId(), branchId, since)) {
            var item = item(candidate, coverDays, withCosts);
            if (item != null) {
                items.put(candidate, item);
            }
        }
        return new ReorderList(coverDays, SOLD_DAYS, groups(items, withCosts));
    }

    private static ReorderItem item(Candidate candidate, int coverDays, boolean withCosts) {
        var demand = new Demand(candidate.stock(), candidate.sold(), SOLD_DAYS, candidate.minimum());
        var suggested = ReorderRules.suggested(demand, coverDays);
        if (suggested == 0) {
            return null;
        }
        var factor = candidate.presentationName() == null ? ONE_UNIT : candidate.presentationFactor();
        var packs = ReorderRules.packs(suggested, factor);
        Long unitCost = withCosts ? candidate.unitCostCents() : null;
        Long cost = unitCost == null ? null : Math.ceilDiv(packs * factor * unitCost, ONE_UNIT);
        return new ReorderItem(
                candidate.productId(),
                candidate.variantId(),
                candidate.name(),
                candidate.unit(),
                candidate.stock(),
                candidate.minimum(),
                ReorderRules.perDay(demand),
                ReorderRules.daysLeft(demand),
                suggested,
                candidate.presentationName(),
                factor,
                packs,
                unitCost,
                cost);
    }

    /** One group per supplier, the most urgent first; what was never bought goes last. */
    private static List<ReorderGroup> groups(LinkedHashMap<Candidate, ReorderItem> items, boolean withCosts) {
        var bySupplier = new LinkedHashMap<UUID, List<Candidate>>();
        items.keySet().stream()
                .sorted(Comparator.comparing((Candidate candidate) -> urgency(items.get(candidate))).thenComparing(Candidate::name))
                .forEach(candidate -> bySupplier.computeIfAbsent(candidate.supplierId(), key -> new ArrayList<>()).add(candidate));
        var groups = new ArrayList<ReorderGroup>();
        bySupplier.forEach((supplierId, candidates) -> {
            var first = candidates.getFirst();
            var groupItems = candidates.stream().map(items::get).toList();
            Long cost = withCosts && groupItems.stream().allMatch(item -> item.costCents() != null)
                    ? groupItems.stream().mapToLong(ReorderItem::costCents).sum()
                    : null;
            groups.add(new ReorderGroup(supplierId, first.supplierName(), first.supplierPhone(), groupItems, cost));
        });
        groups.sort(Comparator.comparing((ReorderGroup group) -> group.supplierId() == null));
        return groups.stream().filter(Objects::nonNull).toList();
    }

    private static int urgency(ReorderItem item) {
        return item.daysLeft() == null ? Integer.MAX_VALUE : item.daysLeft();
    }
}
