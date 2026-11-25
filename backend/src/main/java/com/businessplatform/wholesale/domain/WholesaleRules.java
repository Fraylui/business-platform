package com.businessplatform.wholesale.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.wholesale.domain.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.domain.WholesaleModels.PriceSource;
import com.businessplatform.wholesale.domain.WholesaleModels.PriceTier;
import com.businessplatform.wholesale.domain.WholesaleModels.PricedLine;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which price a line takes. The lowest that applies wins and discounts never add up, so the cashier can always say in a
 * few words why a price dropped. No wholesale price is ever above the normal one.
 */
public final class WholesaleRules {

    public static final int MAX_TIERS = 3;
    public static final int MAX_TYPES = 10;
    public static final int MAX_PERCENT_OFF = 50;
    public static final int MAX_TYPE_NAME = 40;
    /** Sale quantities travel in thousandths; tiers are counted in whole units. */
    private static final long ONE = 1000;

    private WholesaleRules() {}

    /** Ties keep the earlier source: normal, then quantity, then the customer's type. */
    public static PricedLine bestPrice(long normalPriceCents, UUID presentationId, List<PriceTier> tiers, long quantityThousandths, CustomerType type) {
        var best = new PricedLine(normalPriceCents, PriceSource.NORMAL, null);
        for (var tier : tiers) {
            if (quantityThousandths >= tier.minQuantity() * ONE && tier.priceCents() < best.priceCents()) {
                best = new PricedLine(tier.priceCents(), PriceSource.QUANTITY, "Desde %d u.".formatted(tier.minQuantity()));
            }
        }
        if (type != null) {
            var typePrice = typePrice(normalPriceCents, presentationId, type);
            if (typePrice < best.priceCents()) {
                best = new PricedLine(typePrice, PriceSource.CUSTOMER_TYPE, "Precio " + type.name());
            }
        }
        return best;
    }

    /** The lower of the type's fixed price and its percentage off, which rounds down to the cent. */
    public static long typePrice(long normalPriceCents, UUID presentationId, CustomerType type) {
        var byPercent = normalPriceCents * (100 - type.percentOff()) / 100;
        var fixed = type.fixedPrices().get(presentationId);
        return fixed == null ? byPercent : Math.min(fixed, byPercent);
    }

    /** Tiers go up in quantity and down in price, and every one is below the normal price. */
    public static void validateTiers(long normalPriceCents, List<PriceTier> tiers) {
        if (tiers.size() > MAX_TIERS) {
            throw unprocessable("TOO_MANY_TIERS", "Puedes poner hasta %d precios por cantidad.".formatted(MAX_TIERS));
        }
        long lastQuantity = 1;
        long lastPrice = normalPriceCents;
        for (var tier : tiers) {
            if (tier.minQuantity() <= lastQuantity) {
                throw unprocessable("TIER_QUANTITY", "Cada precio por cantidad empieza desde más unidades que el anterior, y desde 2 como mínimo.");
            }
            if (tier.priceCents() < 0 || tier.priceCents() >= lastPrice) {
                throw unprocessable("TIER_PRICE", "Cada precio por cantidad debe ser menor que el normal y que el anterior.");
            }
            lastQuantity = tier.minQuantity();
            lastPrice = tier.priceCents();
        }
    }

    /** {@code normalPrices} holds today's normal price of every presentation that gets a fixed price. */
    public static void validateType(String name, int percentOff, Map<UUID, Long> fixedPrices, Map<UUID, Long> normalPrices) {
        var trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TYPE_NAME) {
            throw unprocessable("TYPE_NAME", "Ponle un nombre de hasta %d letras.".formatted(MAX_TYPE_NAME));
        }
        if (percentOff < 0 || percentOff > MAX_PERCENT_OFF) {
            throw unprocessable("TYPE_PERCENT", "El descuento va de 0 a %d %%.".formatted(MAX_PERCENT_OFF));
        }
        fixedPrices.forEach((presentationId, price) -> {
            var normal = normalPrices.get(presentationId);
            if (normal == null || price < 0 || price > normal) {
                throw unprocessable("TYPE_PRICE", "Un precio especial no puede ser mayor que el precio normal.");
            }
        });
    }

    private static DomainException unprocessable(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
