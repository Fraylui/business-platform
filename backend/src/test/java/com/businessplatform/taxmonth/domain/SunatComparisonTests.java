package com.businessplatform.taxmonth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.taxmonth.domain.SireFile.Entry;
import com.businessplatform.taxmonth.domain.SunatComparison.RecordedReceipt;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class SunatComparisonTests {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 15);

    private static Entry sunat(String series, long number, String supplier, long total) {
        return new Entry("01", series, number, DAY, supplier, "PROVEEDOR", 0, total, "PEN");
    }

    private static RecordedReceipt mine(String series, long number, String supplier, long total) {
        return new RecordedReceipt("01", series, number, DAY, supplier, "Proveedor", 0, total);
    }

    @Test
    void findsWhatOnlyOneSideHasAndDifferentTotals() {
        var result = SunatComparison.compare(
                List.of(sunat("F001", 1, "20512345678", 11_800), sunat("F001", 2, "20512345678", 5_000), sunat("F002", 9, "20600000001", 2_000)),
                List.of(mine("f001", 1, "20512345678", 11_805), mine("F001", 2, "20512345678", 4_000), mine("F003", 7, "20512345678", 900)),
                true);
        assertThat(result.matched()).isEqualTo(2);
        // Five céntimos apart is the same total rounded differently; a thousand is not.
        assertThat(result.differentTotals()).hasSize(1);
        assertThat(result.differentTotals().getFirst().recordedTotalCents()).isEqualTo(4_000);
        assertThat(result.onlyInSunat()).extracting(SunatComparison.SunatLine::series).containsExactly("F002");
        assertThat(result.onlyRecorded()).extracting(SunatComparison.SunatLine::series).containsExactly("F003");
        assertThat(result.sunatTotalCents()).isEqualTo(18_800);
        assertThat(result.recordedTotalCents()).isEqualTo(16_705);
    }

    @Test
    void theSameNumberFromAnotherSupplierIsAnotherReceipt() {
        var result = SunatComparison.compare(List.of(sunat("F001", 1, "20600000001", 100)), List.of(mine("F001", 1, "20512345678", 100)), true);
        assertThat(result.matched()).isZero();
        // For sales the customer is not part of the key.
        assertThat(SunatComparison.compare(List.of(sunat("B001", 1, "1", 100)), List.of(mine("B001", 1, "2", 100)), false).matched()).isEqualTo(1);
    }

    @Test
    void creditNotesCompareByAmountAndForeignCurrencyIsSetApart() {
        var note = new Entry("07", "FC01", 3, DAY, "x", "x", 0, -500, "PEN");
        var dollars = new Entry("01", "F001", 4, DAY, "x", "x", 0, 999, "USD");
        var result = SunatComparison.compare(List.of(note, dollars), List.of(new RecordedReceipt("07", "FC01", 3, DAY, "x", "x", 0, 500)), false);
        assertThat(result.differentTotals()).isEmpty();
        assertThat(result.otherCurrencyCount()).isEqualTo(1);
        assertThat(result.onlyInSunatCount()).isEqualTo(1);
    }
}
