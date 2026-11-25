package com.businessplatform.wholesale.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

import com.businessplatform.common.DomainException;
import com.businessplatform.wholesale.domain.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.domain.WholesaleModels.PriceSource;
import com.businessplatform.wholesale.domain.WholesaleModels.PriceTier;
import com.businessplatform.wholesale.domain.WholesaleModels.PricedLine;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WholesaleRulesTests {

    private static final long ONE = 1000;
    private static final UUID PRESENTATION = UUID.randomUUID();
    private static final List<PriceTier> TIERS = List.of(new PriceTier(12, 450), new PriceTier(50, 420));

    private static CustomerType maestro(int percentOff, Map<UUID, Long> fixed) {
        return new CustomerType(UUID.randomUUID(), "Maestro de obra", percentOff, fixed);
    }

    private static void rejected(Runnable rule, String code) {
        assertThatThrownBy(rule::run).isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(code));
    }

    @Test
    void tierFromTwelveAppliesAtTwelve() {
        assertThat(WholesaleRules.bestPrice(500, PRESENTATION, TIERS, 12 * ONE, null))
                .isEqualTo(new PricedLine(450, PriceSource.QUANTITY, "Desde 12 u."));
    }

    @Test
    void elevenKeepsNormal() {
        assertThat(WholesaleRules.bestPrice(500, PRESENTATION, TIERS, 11 * ONE, null)).isEqualTo(new PricedLine(500, PriceSource.NORMAL, null));
    }

    @Test
    void fractionalQuantityBelowTierKeepsNormal() {
        assertThat(WholesaleRules.bestPrice(500, PRESENTATION, TIERS, 11_500, null).source()).isEqualTo(PriceSource.NORMAL);
    }

    @Test
    void fiftyUsesSecondTier() {
        assertThat(WholesaleRules.bestPrice(500, PRESENTATION, TIERS, 50 * ONE, null).priceCents()).isEqualTo(420);
    }

    @Test
    void typePercentRoundsDown() {
        var priced = WholesaleRules.bestPrice(333, PRESENTATION, List.of(), ONE, maestro(10, Map.of()));
        assertThat(priced).isEqualTo(new PricedLine(299, PriceSource.CUSTOMER_TYPE, "Precio Maestro de obra"));
    }

    @Test
    void typeFixedPriceBeatsPercent() {
        var priced = WholesaleRules.bestPrice(500, PRESENTATION, List.of(), ONE, maestro(10, Map.of(PRESENTATION, 400L)));
        assertThat(priced).isEqualTo(new PricedLine(400, PriceSource.CUSTOMER_TYPE, "Precio Maestro de obra"));
    }

    @Test
    void fixedPriceOfAnotherPresentationIsIgnored() {
        var priced = WholesaleRules.bestPrice(500, PRESENTATION, List.of(), ONE, maestro(0, Map.of(UUID.randomUUID(), 100L)));
        assertThat(priced.source()).isEqualTo(PriceSource.NORMAL);
    }

    @Test
    void lowestWinsNoStacking() {
        // Tier 450, type 10 % gives 450 too, and the fixed 460 is dearer: the quantity tier wins the tie.
        var priced = WholesaleRules.bestPrice(500, PRESENTATION, TIERS, 12 * ONE, maestro(10, Map.of(PRESENTATION, 460L)));
        assertThat(priced).isEqualTo(new PricedLine(450, PriceSource.QUANTITY, "Desde 12 u."));
    }

    @Test
    void zeroPercentTypeKeepsNormal() {
        assertThat(WholesaleRules.bestPrice(500, PRESENTATION, List.of(), ONE, maestro(0, Map.of())).source()).isEqualTo(PriceSource.NORMAL);
    }

    @Test
    void validTiersPass() {
        assertThatNoException().isThrownBy(() -> WholesaleRules.validateTiers(500, TIERS));
        assertThatNoException().isThrownBy(() -> WholesaleRules.validateTiers(500, List.of()));
    }

    @Test
    void tierEqualToNormalRejected() {
        rejected(() -> WholesaleRules.validateTiers(500, List.of(new PriceTier(12, 500))), "TIER_PRICE");
    }

    @Test
    void tiersMustRiseInQuantityAndFallInPrice() {
        rejected(() -> WholesaleRules.validateTiers(500, List.of(new PriceTier(12, 450), new PriceTier(10, 440))), "TIER_QUANTITY");
        rejected(() -> WholesaleRules.validateTiers(500, List.of(new PriceTier(12, 450), new PriceTier(50, 460))), "TIER_PRICE");
    }

    @Test
    void fourTiersRejected() {
        var four = List.of(new PriceTier(2, 490), new PriceTier(3, 480), new PriceTier(4, 470), new PriceTier(5, 460));
        rejected(() -> WholesaleRules.validateTiers(500, four), "TOO_MANY_TIERS");
    }

    @Test
    void minQuantityOneRejected() {
        rejected(() -> WholesaleRules.validateTiers(500, List.of(new PriceTier(1, 450))), "TIER_QUANTITY");
    }

    @Test
    void negativeTierPriceRejected() {
        rejected(() -> WholesaleRules.validateTiers(500, List.of(new PriceTier(12, -1))), "TIER_PRICE");
    }

    @Test
    void validTypePasses() {
        assertThatNoException().isThrownBy(() -> WholesaleRules.validateType("Maestro de obra", 10, Map.of(PRESENTATION, 400L), Map.of(PRESENTATION, 500L)));
    }

    @Test
    void typePercentAboveFiftyRejected() {
        rejected(() -> WholesaleRules.validateType("Maestro", 51, Map.of(), Map.of()), "TYPE_PERCENT");
        rejected(() -> WholesaleRules.validateType("Maestro", -1, Map.of(), Map.of()), "TYPE_PERCENT");
    }

    @Test
    void typeFixedAboveNormalRejected() {
        rejected(() -> WholesaleRules.validateType("Maestro", 0, Map.of(PRESENTATION, 501L), Map.of(PRESENTATION, 500L)), "TYPE_PRICE");
    }

    @Test
    void typeNameRequiredAndShort() {
        rejected(() -> WholesaleRules.validateType("  ", 0, Map.of(), Map.of()), "TYPE_NAME");
        rejected(() -> WholesaleRules.validateType("x".repeat(41), 0, Map.of(), Map.of()), "TYPE_NAME");
    }
}
