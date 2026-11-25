package com.businessplatform.wholesale.application.port;

import com.businessplatform.wholesale.WholesalePricing.WholesaleSnapshot;
import com.businessplatform.wholesale.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.WholesaleModels.PriceTier;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Prices by quantity and kinds of customer, inside each business's own database. */
public interface WholesaleStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean enabled(UUID businessId);

    /** Today's normal price of a presentation and the product it belongs to. */
    record PresentationPrice(UUID productId, UUID presentationId, long priceCents) {}

    /** Empty when the presentation is not of that product. */
    Optional<PresentationPrice> presentationOf(UUID businessId, UUID productId, UUID presentationId);

    Map<UUID, PresentationPrice> presentations(UUID businessId, Collection<UUID> presentationIds);

    record PresentationTiers(UUID presentationId, String name, long priceCents, List<PriceTier> tiers) {}

    List<PresentationTiers> tiersOfProduct(UUID businessId, UUID productId);

    void replaceTiers(UUID businessId, UUID presentationId, List<PriceTier> tiers);

    record FixedPriceView(UUID presentationId, UUID productId, String productName, String presentationName, long normalPriceCents, long priceCents) {}

    record TypeView(UUID id, String name, int percentOff, List<FixedPriceView> fixedPrices, long customers) {}

    List<TypeView> types(UUID businessId);

    int typeCount(UUID businessId);

    boolean typeExists(UUID businessId, UUID typeId);

    /** Empty when another type already has that name. */
    Optional<UUID> insertType(UUID businessId, String name, int percentOff);

    /** False when another type already has that name; throws nothing when the type is gone, the caller checks first. */
    boolean updateType(UUID businessId, UUID typeId, String name, int percentOff);

    void replaceTypePrices(UUID businessId, UUID typeId, Map<UUID, Long> fixedPrices);

    boolean deleteType(UUID businessId, UUID typeId);

    List<PriceTier> tiers(UUID businessId, UUID presentationId);

    Optional<CustomerType> type(UUID businessId, UUID typeId);

    /** A customer and the kind they are; {@code typeId} is null without one. */
    record CustomerRef(UUID customerId, UUID typeId) {}

    /** Empty when nobody has that id. */
    Optional<CustomerRef> customer(UUID businessId, UUID customerId);

    /** Whether a tier of the presentation stopped costing this at or after {@code since}. */
    boolean tierPriceEndedSince(UUID businessId, UUID presentationId, long priceCents, Instant since);

    /** Whether the type's fixed price for the presentation stopped being this at or after {@code since}. */
    boolean typePriceEndedSince(UUID businessId, UUID typeId, UUID presentationId, long priceCents, Instant since);

    /** The percentages off the type stopped having at or after {@code since}. */
    List<Integer> typePercentsEndedSince(UUID businessId, UUID typeId, Instant since);

    /**
     * Appends to the history that never changes the price that stops applying now, as the normal price history does.
     * {@code presentationId} null keeps a type's percentage off.
     */
    void recordChange(UUID businessId, UUID productId, UUID presentationId, UUID typeId, Long minQuantity, long priceCents, UUID actorId);

    WholesaleSnapshot snapshot(UUID businessId);
}
