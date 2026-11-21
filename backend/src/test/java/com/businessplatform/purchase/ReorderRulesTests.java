package com.businessplatform.purchase;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.purchase.domain.ReorderModels.Demand;
import com.businessplatform.purchase.domain.ReorderRules;
import org.junit.jupiter.api.Test;

class ReorderRulesTests {

    @Test
    void buysEnoughForTheDaysChosen() {
        var demand = new Demand(10_000, 28_000, 28, 0);
        assertThat(ReorderRules.perDay(demand)).isEqualTo(1_000);
        assertThat(ReorderRules.daysLeft(demand)).isEqualTo(10);
        assertThat(ReorderRules.suggested(demand, 7)).isZero();
        assertThat(ReorderRules.suggested(demand, 14)).isEqualTo(4_000);
    }

    @Test
    void neverFallsUnderTheMinimumEvenWithoutSales() {
        var demand = new Demand(2_000, 0, 28, 5_000);
        assertThat(ReorderRules.daysLeft(demand)).isNull();
        assertThat(ReorderRules.suggested(demand, 14)).isEqualTo(3_000);
    }

    @Test
    void roundsUpToWholePacks() {
        assertThat(ReorderRules.packs(5_000, 12_000)).isEqualTo(1);
        assertThat(ReorderRules.packs(13_000, 12_000)).isEqualTo(2);
        assertThat(ReorderRules.packs(1_500, 1_000)).isEqualTo(2);
    }
}
