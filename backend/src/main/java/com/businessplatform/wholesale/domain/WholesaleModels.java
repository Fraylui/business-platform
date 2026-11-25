package com.businessplatform.wholesale.domain;

import java.util.Map;
import java.util.UUID;

/** Lower prices for those who buy more, or for the kind of customer they are. */
public final class WholesaleModels {

    private WholesaleModels() {}

    /** From {@code minQuantity} whole units of a presentation on one line, each unit costs {@code priceCents}. */
    public record PriceTier(long minQuantity, long priceCents) {}

    /**
     * A kind of customer the business names itself, such as "Maestro de obra". It takes a percentage off every normal
     * price, and can fix lower prices for some presentations, keyed by presentation id.
     */
    public record CustomerType(UUID id, String name, int percentOff, Map<UUID, Long> fixedPrices) {

        public CustomerType {
            fixedPrices = Map.copyOf(fixedPrices);
        }
    }

    /** Why a line costs what it costs. */
    public enum PriceSource {
        NORMAL,
        QUANTITY,
        CUSTOMER_TYPE,
        QUOTE
    }

    /** The price a line starts from and the words the cashier sees beside it; {@code label} is null at the normal price. */
    public record PricedLine(long priceCents, PriceSource source, String label) {}
}
