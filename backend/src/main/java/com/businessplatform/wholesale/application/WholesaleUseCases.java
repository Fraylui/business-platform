package com.businessplatform.wholesale.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import com.businessplatform.wholesale.application.port.WholesaleStore;
import com.businessplatform.wholesale.application.port.WholesaleStore.PresentationTiers;
import com.businessplatform.wholesale.application.port.WholesaleStore.TypeView;
import com.businessplatform.wholesale.WholesalePricing;
import com.businessplatform.wholesale.WholesalePricing.WholesaleSnapshot;
import com.businessplatform.wholesale.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import com.businessplatform.wholesale.WholesaleModels.PriceTier;
import com.businessplatform.wholesale.WholesaleRules;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The owner sets prices by quantity and kinds of customer; the counter reads them. Everything needs the WHOLESALE extra. */
@Service
public class WholesaleUseCases implements WholesalePricing {

    private final WholesaleStore store;

    public WholesaleUseCases(WholesaleStore store) {
        this.store = store;
    }

    public record FixedPrice(UUID presentationId, long priceCents) {}

    public record TypeDraft(String name, int percentOff, List<FixedPrice> fixedPrices) {}

    public List<PresentationTiers> tiersOfProduct(AccessContext context, UUID productId) {
        requireEnabled(context);
        requireAny(context, Permission.PRICES_WHOLESALE_MANAGE, Permission.PRODUCT_MANAGE, Permission.SALES_SELL);
        return store.tiersOfProduct(context.businessId(), productId);
    }

    public void replaceTiers(AccessContext context, UUID productId, UUID presentationId, List<PriceTier> tiers) {
        requireEnabled(context);
        requireManage(context);
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var presentation = store.presentationOf(businessId, productId, presentationId).orElseThrow(DomainException::notFound);
            WholesaleRules.validateTiers(presentation.priceCents(), tiers);
            for (var old : store.tiers(businessId, presentationId)) {
                if (!tiers.contains(old)) {
                    store.recordChange(businessId, productId, presentationId, null, old.minQuantity(), old.priceCents(), context.personId());
                }
            }
            store.replaceTiers(businessId, presentationId, tiers);
            return null;
        });
    }

    public List<TypeView> types(AccessContext context) {
        requireEnabled(context);
        requireAny(context, Permission.PRICES_WHOLESALE_MANAGE, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE);
        return store.types(context.businessId());
    }

    public UUID createType(AccessContext context, TypeDraft draft) {
        requireEnabled(context);
        requireManage(context);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (store.typeCount(businessId) >= WholesaleRules.MAX_TYPES) {
                throw new DomainException(Kind.CONFLICT, "TOO_MANY_TYPES", "Puedes tener hasta %d tipos de cliente.".formatted(WholesaleRules.MAX_TYPES));
            }
            var fixed = validated(businessId, draft);
            var id = store.insertType(businessId, draft.name().strip(), draft.percentOff()).orElseThrow(WholesaleUseCases::nameTaken);
            store.replaceTypePrices(businessId, id, fixed);
            return id;
        });
    }

    public void updateType(AccessContext context, UUID typeId, TypeDraft draft) {
        requireEnabled(context);
        requireManage(context);
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.typeExists(businessId, typeId)) {
                throw DomainException.notFound();
            }
            var fixed = validated(businessId, draft);
            var old = store.type(businessId, typeId).orElseThrow(DomainException::notFound);
            if (!store.updateType(businessId, typeId, draft.name().strip(), draft.percentOff())) {
                throw nameTaken();
            }
            recordOldPrices(context, old, draft.percentOff(), fixed);
            store.replaceTypePrices(businessId, typeId, fixed);
            return null;
        });
    }

    /** The customers of that type keep their data and go back to normal prices; past sales keep what they charged. */
    public void deleteType(AccessContext context, UUID typeId) {
        requireEnabled(context);
        requireManage(context);
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var old = store.type(businessId, typeId).orElseThrow(DomainException::notFound);
            recordOldPrices(context, old, -1, Map.of());
            store.deleteType(businessId, typeId);
            return null;
        });
    }

    public WholesaleSnapshot snapshot(AccessContext context) {
        requireEnabled(context);
        requireAny(context, Permission.SALES_SELL, Permission.QUOTES_CREATE);
        return store.snapshot(context.businessId());
    }

    @Override
    public void requireAssignable(AccessContext context, UUID typeId) {
        if (typeId == null) {
            return;
        }
        requireEnabled(context);
        requireManage(context);
        if (!store.typeExists(context.businessId(), typeId)) {
            throw new DomainException(Kind.UNPROCESSABLE, "CUSTOMER_TYPE_UNKNOWN", "Ese tipo de cliente ya no existe.");
        }
    }

    private Map<UUID, Long> validated(UUID businessId, TypeDraft draft) {
        var fixed = new LinkedHashMap<UUID, Long>();
        for (var price : draft.fixedPrices()) {
            if (fixed.put(price.presentationId(), price.priceCents()) != null) {
                throw new DomainException(Kind.UNPROCESSABLE, "TYPE_PRICE", "Cada producto va una sola vez en la lista de precios especiales.");
            }
        }
        var normal = new HashMap<UUID, Long>();
        store.presentations(businessId, fixed.keySet()).forEach((id, presentation) -> normal.put(id, presentation.priceCents()));
        WholesaleRules.validateType(draft.name(), draft.percentOff(), fixed, normal);
        return fixed;
    }

    /**
     * Keeps, as the normal price history does, the prices that stop applying now, so a sale made without internet can
     * still prove what it saw. {@code newPercent} -1 means the type is going away.
     */
    private void recordOldPrices(AccessContext context, CustomerType old, int newPercent, Map<UUID, Long> newFixed) {
        var businessId = context.businessId();
        if (old.percentOff() != newPercent) {
            store.recordChange(businessId, null, null, old.id(), null, old.percentOff(), context.personId());
        }
        var presentations = store.presentations(businessId, old.fixedPrices().keySet());
        old.fixedPrices().forEach((presentationId, price) -> {
            var presentation = presentations.get(presentationId);
            if (presentation != null && !price.equals(newFixed.get(presentationId))) {
                store.recordChange(businessId, presentation.productId(), presentationId, old.id(), null, price, context.personId());
            }
        });
    }

    @Override
    public SalePricing forSale(UUID businessId, UUID customerId) {
        var customer = customerId == null ? null : store.customer(businessId, customerId).orElseThrow(DomainException::notFound);
        if (!store.enabled(businessId)) {
            return SalePricing.NORMAL;
        }
        var type = customer == null || customer.typeId() == null ? null : store.type(businessId, customer.typeId()).orElse(null);
        return new SalePricing(true, type);
    }

    @Override
    public List<PriceTier> tiers(UUID businessId, UUID presentationId) {
        return store.tiers(businessId, presentationId);
    }

    @Override
    public Optional<PriceSource> offeredSince(UUID businessId, UUID presentationId, CustomerType type, long normalPriceCents, long seenPriceCents, Instant since) {
        if (store.tiers(businessId, presentationId).stream().anyMatch(tier -> tier.priceCents() == seenPriceCents)
                || store.tierPriceEndedSince(businessId, presentationId, seenPriceCents, since)) {
            return Optional.of(PriceSource.QUANTITY);
        }
        if (type == null) {
            return Optional.empty();
        }
        var percents = new ArrayList<>(store.typePercentsEndedSince(businessId, type.id(), since));
        percents.add(type.percentOff());
        if (seenPriceCents == type.fixedPrices().getOrDefault(presentationId, -1L)
                || store.typePriceEndedSince(businessId, type.id(), presentationId, seenPriceCents, since)
                || percents.stream().anyMatch(percent -> normalPriceCents * (100 - percent) / 100 == seenPriceCents)) {
            return Optional.of(PriceSource.CUSTOMER_TYPE);
        }
        return Optional.empty();
    }

    private void requireEnabled(AccessContext context) {
        if (!store.enabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "EXTRA_REQUIRED", "Los precios por mayor y las proformas son un extra. Actívalo en tu plan para usarlo.");
        }
    }

    private static void requireManage(AccessContext context) {
        requireAny(context, Permission.PRICES_WHOLESALE_MANAGE);
    }

    private static void requireAny(AccessContext context, Permission... permissions) {
        if (context.owner()) {
            return;
        }
        for (var permission : permissions) {
            if (context.has(permission)) {
                return;
            }
        }
        throw DomainException.forbidden();
    }

    private static DomainException nameTaken() {
        return new DomainException(Kind.CONFLICT, "TYPE_NAME_TAKEN", "Ya tienes un tipo de cliente con ese nombre.");
    }
}
