package com.businessplatform.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import org.junit.jupiter.api.Test;

class SaleRulesTests {

    @Test
    void presentationsBecomeBaseUnits() {
        assertThat(SaleRules.baseQuantity(2_000, 10_000, true)).isEqualTo(20_000);
        assertThat(SaleRules.baseQuantity(250, 1_000, false)).isEqualTo(250);
    }

    @Test
    void countedGoodsCannotBeSoldInFractions() {
        assertThatThrownBy(() -> SaleRules.baseQuantity(500, 1_000, true)).isInstanceOf(DomainException.class);
    }

    @Test
    void impossibleQuantitiesAreRejected() {
        assertThatThrownBy(() -> SaleRules.baseQuantity(0, 1_000, false)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> SaleRules.baseQuantity(1, 1, false)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> SaleRules.baseQuantity(Long.MAX_VALUE, Long.MAX_VALUE, false)).isInstanceOf(DomainException.class);
    }

    @Test
    void aFractionOfAPriceRoundsToTheNearestCent() {
        assertThat(SaleRules.lineTotal(350, 250)).isEqualTo(88);
        assertThat(SaleRules.lineTotal(100, 3_000)).isEqualTo(300);
    }

    @Test
    void anAbsurdLineTotalIsRejected() {
        assertThatThrownBy(() -> SaleRules.lineTotal(Long.MAX_VALUE, 1_000_000)).isInstanceOf(DomainException.class);
    }

    @Test
    void aDiscountNeverRoundsBelowItsRealPercentage() {
        assertThat(SaleRules.discountPercent(1_000, 950)).isEqualTo(5);
        assertThat(SaleRules.discountPercent(1_000, 949)).isEqualTo(6);
        assertThat(SaleRules.discountPercent(0, 0)).isZero();
    }

    @Test
    void theCodeCanNeverBeMistakenForATaxReceipt() {
        assertThat(SaleRules.code(3)).isEqualTo("CI-00000003");
    }
}
