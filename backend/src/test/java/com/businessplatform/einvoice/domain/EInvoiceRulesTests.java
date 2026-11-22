package com.businessplatform.einvoice.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.domain.EInvoiceModels.Buyer;
import com.businessplatform.einvoice.domain.EInvoiceModels.DocumentType;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineInput;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptStatus;
import com.businessplatform.einvoice.domain.EInvoiceModels.SunatOutcome;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class EInvoiceRulesTests {

    @Test
    void checksTheRucCheckDigit() {
        assertThat(EInvoiceRules.isValidRuc("20100070970")).isTrue();
        assertThat(EInvoiceRules.isValidRuc("10467793549")).isTrue();
        for (var bad : List.of("20100070971", "2010007097", "30100070970", "2010007097A", "", "201000709700")) {
            assertThat(EInvoiceRules.isValidRuc(bad)).as(bad).isFalse();
        }
        assertThat(EInvoiceRules.isValidDni("46779354")).isTrue();
        assertThat(EInvoiceRules.isValidDni("4677935")).isFalse();
    }

    @Test
    void takesTheTaxOutOfPricesThatIncludeIt() {
        var totals = EInvoiceRules.totals(List.of(
                new LineInput(2000, 1_000, 2000, TaxTreatment.TAXED, 1_800),
                new LineInput(1000, 590, 590, TaxTreatment.TAXED, 1_800),
                new LineInput(3000, 250, 750, TaxTreatment.EXEMPT, 0)));

        var first = totals.lines().get(0);
        assertThat(first.valueCents()).isEqualTo(1_695);
        assertThat(first.taxCents()).isEqualTo(305);
        assertThat(first.totalCents()).isEqualTo(2_000);
        assertThat(totals.lines().get(1).valueCents()).isEqualTo(500);
        assertThat(totals.lines().get(1).taxCents()).isEqualTo(90);
        assertThat(totals.taxedCents()).isEqualTo(2_195);
        assertThat(totals.exemptCents()).isEqualTo(750);
        assertThat(totals.unaffectedCents()).isZero();
        assertThat(totals.taxCents()).isEqualTo(395);
        assertThat(totals.payableCents()).isEqualTo(2_000 + 590 + 750);
    }

    @Test
    void refusesLinesThatMakeNoSense() {
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of())).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(0, 100, 0, TaxTreatment.TAXED, 1_800)))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1000, 100, 100, TaxTreatment.EXEMPT, 1_800)))).isInstanceOf(DomainException.class);
    }

    @Test
    void anInvoiceNeedsARucAndABigReceiptNeedsADocument() {
        var ruc = new Buyer(DocumentType.RUC, "20100070970", "Supermercados Peruanos S.A.");
        var dni = new Buyer(DocumentType.DNI, "46779354", "Rosa Quispe");

        EInvoiceRules.checkBuyer(ReceiptKind.INVOICE, ruc, 900_000);
        assertThatThrownBy(() -> EInvoiceRules.checkBuyer(ReceiptKind.INVOICE, dni, 1_000))
                .isInstanceOf(DomainException.class).hasMessageContaining("RUC");
        assertThatThrownBy(() -> EInvoiceRules.checkBuyer(ReceiptKind.INVOICE, new Buyer(DocumentType.RUC, "20100070971", "X"), 1_000))
                .isInstanceOf(DomainException.class);

        EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, Buyer.anonymous(), 70_000);
        assertThatThrownBy(() -> EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, Buyer.anonymous(), 70_001))
                .isInstanceOf(DomainException.class).hasMessageContaining("700");
        EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, dni, 70_001);
    }

    @Test
    void seriesStartWithTheLetterOfTheirKind() {
        EInvoiceRules.checkSeries(ReceiptKind.RECEIPT, "B001");
        EInvoiceRules.checkSeries(ReceiptKind.INVOICE, "F001");
        EInvoiceRules.checkSeries(ReceiptKind.CREDIT_NOTE, "FC01");
        EInvoiceRules.checkSeries(ReceiptKind.CREDIT_NOTE, "BC01");
        for (var bad : List.of("F001", "b001", "B01", "B0011", "B-01")) {
            assertThatThrownBy(() -> EInvoiceRules.checkSeries(ReceiptKind.RECEIPT, bad)).as(bad).isInstanceOf(DomainException.class);
        }
        assertThat(EInvoiceRules.creditNoteSeriesMatches("FC01", "F001")).isTrue();
        assertThat(EInvoiceRules.creditNoteSeriesMatches("BC01", "F001")).isFalse();
    }

    @Test
    void readsTheAnswerOfTheTaxOffice() {
        assertThat(EInvoiceRules.outcome("0")).isEqualTo(SunatOutcome.ACCEPTED);
        assertThat(EInvoiceRules.outcome("4252")).isEqualTo(SunatOutcome.OBSERVED);
        assertThat(EInvoiceRules.outcome("2800")).isEqualTo(SunatOutcome.REJECTED);
        assertThat(EInvoiceRules.outcome("0109")).isEqualTo(SunatOutcome.RETRY);
        assertThat(EInvoiceRules.outcome("1033")).isEqualTo(SunatOutcome.ALREADY_RECEIVED);
        assertThat(EInvoiceRules.outcome("soap:Server")).isEqualTo(SunatOutcome.RETRY);
    }

    @Test
    void statusesOnlyMoveForward() {
        assertThat(ReceiptStatus.SIGNED.canMoveTo(ReceiptStatus.ACCEPTED)).isTrue();
        assertThat(ReceiptStatus.SIGNED.canMoveTo(ReceiptStatus.IN_SUMMARY)).isTrue();
        assertThat(ReceiptStatus.ACCEPTED.canMoveTo(ReceiptStatus.VOID_REQUESTED)).isTrue();
        assertThat(ReceiptStatus.VOID_REQUESTED.canMoveTo(ReceiptStatus.VOIDED)).isTrue();
        assertThat(ReceiptStatus.REJECTED.canMoveTo(ReceiptStatus.ACCEPTED)).isFalse();
        assertThat(ReceiptStatus.ACCEPTED.canMoveTo(ReceiptStatus.SIGNED)).isFalse();
        assertThat(ReceiptStatus.VOIDED.canMoveTo(ReceiptStatus.ACCEPTED)).isFalse();
    }

    @Test
    void theRegimeDecidesWhatCanBeIssued() {
        assertThat(EInvoiceModels.TaxRegime.NRUS.allows(ReceiptKind.RECEIPT)).isTrue();
        assertThat(EInvoiceModels.TaxRegime.NRUS.allows(ReceiptKind.INVOICE)).isFalse();
        assertThat(EInvoiceModels.TaxRegime.NONE.allows(ReceiptKind.RECEIPT)).isFalse();
        for (var regime : List.of(EInvoiceModels.TaxRegime.RER, EInvoiceModels.TaxRegime.RMT, EInvoiceModels.TaxRegime.GENERAL)) {
            assertThat(regime.allows(ReceiptKind.INVOICE)).as(regime.name()).isTrue();
        }
    }

    @Test
    void knowsTheLastDayToSend() {
        var deadlines = Deadlines.standard();
        var monday = LocalDate.of(2026, 11, 23);
        assertThat(deadlines.lastDayToSend(ReceiptKind.INVOICE, monday)).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(deadlines.lastDayToSend(ReceiptKind.RECEIPT, monday)).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(deadlines.lastDayToVoid(monday)).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void writesTheQrTheWaySunatReadsIt() {
        var qr = EInvoiceRules.qrText("20100070970", ReceiptKind.RECEIPT, "B001", 15, 395, 3_340,
                LocalDate.of(2026, 11, 23), Buyer.anonymous(), "abc=");
        assertThat(qr).isEqualTo("20100070970|03|B001|15|3.95|33.40|2026-11-23|0|-|abc=|");
    }

    @Test
    void theRateFollowsThePlanAndTheYear() {
        assertThat(EInvoiceRules.igvRate(EInvoiceModels.IgvPlan.GENERAL, LocalDate.of(2026, 11, 23))).isEqualTo(1_800);
        assertThat(EInvoiceRules.igvRate(EInvoiceModels.IgvPlan.MYPE_REDUCED, LocalDate.of(2026, 11, 23))).isEqualTo(1_050);
        assertThat(EInvoiceRules.igvRate(EInvoiceModels.IgvPlan.MYPE_REDUCED, LocalDate.of(2027, 1, 1))).isEqualTo(1_500);
        assertThat(EInvoiceRules.igvRate(EInvoiceModels.IgvPlan.MYPE_REDUCED, LocalDate.of(2028, 1, 1))).isEqualTo(1_800);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(
                new LineInput(1_000, 1_000, 1_000, TaxTreatment.TAXED, 1_800),
                new LineInput(1_000, 1_000, 1_000, TaxTreatment.TAXED, 1_050))))
                .isInstanceOf(DomainException.class).extracting("code").isEqualTo("MIXED_TAX_RATES");
        assertThat(EInvoiceRules.totals(List.of(new LineInput(1_000, 2_000, 2_000, TaxTreatment.TAXED, 1_050))).taxCents()).isEqualTo(190);
    }

    @Test
    void theBagTaxComesOutOfThePriceBeforeTheIgv() {
        var totals = EInvoiceRules.totals(List.of(
                new LineInput(2_000, 60, 120, TaxTreatment.TAXED, 1_800, 50),
                new LineInput(1_000, 1_000, 1_000, TaxTreatment.TAXED, 1_800)));
        var bags = totals.lines().getFirst();
        assertThat(bags.bagTaxCents()).isEqualTo(100);
        assertThat(bags.valueCents()).isEqualTo(17);
        assertThat(bags.taxCents()).isEqualTo(3);
        assertThat(totals.bagTaxCents()).isEqualTo(100);
        assertThat(totals.payableCents()).isEqualTo(1_120);
        assertThat(totals.taxCents()).isEqualTo(3 + 153);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1_000, 50, 50, TaxTreatment.TAXED, 1_800, 50))))
                .isInstanceOf(DomainException.class).extracting("code").isEqualTo("BAG_PRICE_TOO_LOW");
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1_500, 60, 90, TaxTreatment.TAXED, 1_800, 50))))
                .isInstanceOf(DomainException.class).extracting("code").isEqualTo("BAGS_ARE_WHOLE");
        assertThat(EInvoiceRules.bagTaxPerUnitCents(LocalDate.of(2026, 11, 23))).isEqualTo(50);
    }

    @Test
    void rejectsEveryMalformedLine() {
        assertThatThrownBy(() -> EInvoiceRules.totals(null)).isInstanceOf(DomainException.class);
        var tooMany = java.util.Collections.nCopies(EInvoiceRules.MAX_LINES + 1, new LineInput(1_000, 100, 100, TaxTreatment.EXEMPT, 0));
        assertThatThrownBy(() -> EInvoiceRules.totals(tooMany)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1_000, -1, 100, TaxTreatment.TAXED, 1_800)))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1_000, 100, -1, TaxTreatment.TAXED, 1_800)))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1_000, 100, 100, TaxTreatment.TAXED, 0)))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.totals(List.of(new LineInput(1_000, 100, 100, TaxTreatment.TAXED, 10_001)))).isInstanceOf(DomainException.class);
        var unaffected = EInvoiceRules.totals(List.of(new LineInput(1_000, 300, 300, TaxTreatment.UNAFFECTED, 0)));
        assertThat(unaffected.unaffectedCents()).isEqualTo(300);
        assertThat(unaffected.taxRateBasisPoints()).isZero();
    }

    @Test
    void checksEveryKindOfBuyerDocument() {
        EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, new Buyer(DocumentType.FOREIGNER_CARD, "001234567", "Ana Silva"), 80_000);
        EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, new Buyer(DocumentType.PASSPORT, "AB123456", "John Smith"), 80_000);
        EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, new Buyer(DocumentType.RUC, "20100070970", "Supermercados"), 80_000);
        for (var bad : List.of(
                new Buyer(DocumentType.FOREIGNER_CARD, "12", "Ana"),
                new Buyer(DocumentType.PASSPORT, null, "John"),
                new Buyer(DocumentType.DNI, "46779354", " "),
                new Buyer(DocumentType.DNI, "46779354", null),
                new Buyer(DocumentType.DNI, "46779354", "x".repeat(201)))) {
            assertThatThrownBy(() -> EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, bad, 1_000)).as(bad.toString()).isInstanceOf(DomainException.class);
        }
        assertThatThrownBy(() -> EInvoiceRules.checkBuyer(ReceiptKind.RECEIPT, null, 1_000)).isInstanceOf(DomainException.class);
        EInvoiceRules.checkBuyer(ReceiptKind.CREDIT_NOTE, Buyer.anonymous(), 900_000);
        assertThat(EInvoiceRules.isValidRuc(null)).isFalse();
        assertThat(EInvoiceRules.isValidDni(null)).isFalse();
    }

    @Test
    void readsOddAnswersAndWritesOddAmounts() {
        assertThat(EInvoiceRules.outcome(null)).isEqualTo(SunatOutcome.RETRY);
        assertThat(EInvoiceRules.outcome("98")).isEqualTo(SunatOutcome.RETRY);
        assertThat(EInvoiceRules.amount(5)).isEqualTo("0.05");
        assertThat(EInvoiceRules.amount(-150)).isEqualTo("-1.50");
        assertThatThrownBy(() -> EInvoiceRules.checkSeries(ReceiptKind.CREDIT_NOTE, null)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> EInvoiceRules.checkSeries(ReceiptKind.CREDIT_NOTE, "XC01")).isInstanceOf(DomainException.class);
        assertThat(EInvoiceRules.igvRate(EInvoiceModels.IgvPlan.MYPE_REDUCED, LocalDate.of(2025, 6, 1))).isEqualTo(1_800);
        assertThat(EInvoiceRules.bagTaxPerUnitCents(LocalDate.of(2022, 6, 1))).isEqualTo(30);
        assertThatThrownBy(() -> new Deadlines(-1, 7, 7)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Deadlines(3, -1, 7)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Deadlines(3, 7, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Deadlines.standard().lastDayToSend(ReceiptKind.CREDIT_NOTE, LocalDate.of(2026, 11, 23))).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(EInvoiceModels.TaxRegime.NRUS.allows(ReceiptKind.CREDIT_NOTE)).isTrue();
        assertThat(EInvoiceModels.ReceiptStatus.IN_SUMMARY.canMoveTo(EInvoiceModels.ReceiptStatus.SIGNED)).isTrue();
        assertThat(EInvoiceModels.ReceiptStatus.VOID_REQUESTED.canMoveTo(EInvoiceModels.ReceiptStatus.ACCEPTED)).isTrue();
    }
}
