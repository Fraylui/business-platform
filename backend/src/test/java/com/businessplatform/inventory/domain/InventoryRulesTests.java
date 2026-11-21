package com.businessplatform.inventory.domain;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.InventoryModels.VariantDraft;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class InventoryRulesTests {

    private static final PresentationDraft UNIT_PRICE = new PresentationDraft(null, "Unidad", ONE_UNIT, 150, null);

    private static ProductDraft product(StockUnit unit, Tracking tracking, List<VariantDraft> variants, List<PresentationDraft> presentations) {
        return new ProductDraft(ProductKind.PRODUCT, " Arroz extra ", " ", null, unit, tracking, null, 0, null, null, false, false, variants, presentations, null);
    }

    @Test
    void aProductWithoutVariantsGetsOneSoStockKeepsTheSameShape() {
        var clean = ProductRules.validated(product(StockUnit.KILOGRAM, Tracking.NONE, null, List.of(UNIT_PRICE)));

        assertThat(clean.name()).isEqualTo("Arroz extra");
        assertThat(clean.brand()).isNull();
        assertThat(clean.variants()).hasSize(1);
    }

    @Test
    void aSerialProductIsCountedAndSoldByUnit() {
        assertThatThrownBy(() -> ProductRules.validated(product(StockUnit.KILOGRAM, Tracking.SERIAL, null, List.of(UNIT_PRICE))))
                .isInstanceOf(DomainException.class);
        var box = new PresentationDraft(null, "Caja", 10 * ONE_UNIT, 1000, null);
        assertThatThrownBy(() -> ProductRules.validated(product(StockUnit.UNIT, Tracking.SERIAL, null, List.of(box))))
                .isInstanceOf(DomainException.class);

        var clean = ProductRules.validated(product(StockUnit.UNIT, Tracking.SERIAL, null, List.of(UNIT_PRICE)));
        assertThat(clean.serialKind()).isEqualTo(SerialKind.GENERIC);
    }

    @Test
    void aServiceNeverCarriesStockRules() {
        var draft = new ProductDraft(
                ProductKind.SERVICE, "Corte", null, null, StockUnit.KILOGRAM, Tracking.LOT, null, 5_000, null, null, true, true, null, List.of(UNIT_PRICE), null);

        var clean = ProductRules.validated(draft);

        assertThat(clean.tracking()).isEqualTo(Tracking.NONE);
        assertThat(clean.unit()).isEqualTo(StockUnit.UNIT);
        assertThat(clean.minimumStock()).isZero();
        assertThat(clean.requiresPrescription()).isFalse();
        assertThat(clean.controlled()).isFalse();
    }

    @Test
    void aControlledMedicineAlwaysNeedsAPrescription() {
        var draft = new ProductDraft(
                ProductKind.PRODUCT, "Clonazepam", null, null, StockUnit.UNIT, Tracking.LOT, null, 0, null, null, false, true, null, List.of(UNIT_PRICE), null);

        var clean = ProductRules.validated(draft);

        assertThat(clean.controlled()).isTrue();
        assertThat(clean.requiresPrescription()).isTrue();
    }

    @Test
    void repeatedOptionsAndBarcodesAreRejected() {
        var twice = List.of(UNIT_PRICE, new PresentationDraft(null, "UNIDAD", 2 * ONE_UNIT, 300, null));
        assertThatThrownBy(() -> ProductRules.validated(product(StockUnit.UNIT, Tracking.NONE, null, twice))).isInstanceOf(DomainException.class);

        var sameCode = List.of(new VariantDraft(null, "S", "77512345", null), new VariantDraft(null, "M", "77512345", null));
        assertThatThrownBy(() -> ProductRules.validated(product(StockUnit.UNIT, Tracking.NONE, sameCode, List.of(UNIT_PRICE))))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void searchIgnoresAccentsCapitalsAndExtraSpaces() {
        assertThat(ProductRules.searchText("  Azúcar   RUBIA ", "Cartavio")).isEqualTo("azucar rubia cartavio");
    }

    @Test
    void valueIsSharedWithoutCreatingOrLosingCents() {
        assertThat(StockRules.share(1000, 1, 3)).isEqualTo(333);
        assertThat(StockRules.share(1000, 2, 3)).isEqualTo(667);
        assertThat(StockRules.share(1000, 3, 3)).isEqualTo(1000);
    }

    @Test
    void anImeiMustPassItsCheckDigit() {
        assertThat(StockRules.validImei("490154203237518")).isTrue();
        assertThat(StockRules.validImei("490154203237519")).isFalse();
        assertThat(StockRules.validImei("49015420323751")).isFalse();
        assertThat(StockRules.validImei("49015420323751A")).isFalse();
    }

    @Test
    void theExpiryDateCanIdentifyALot() {
        assertThat(StockRules.lotCode(" a214 ", null)).isEqualTo("A214");
        assertThat(StockRules.lotCode(null, LocalDate.of(2027, 3, 15))).isEqualTo("VENCE-2027-03-15");
        assertThatThrownBy(() -> StockRules.lotCode(" ", null)).isInstanceOf(DomainException.class);
    }

    @Test
    void sizesAndColorsNameEachCombination() {
        var combinations = List.of(new VariantDraft(null, null, null, List.of(" M ", "Negro")), new VariantDraft(null, null, null, List.of("L", "Negro")));
        var draft = new ProductDraft(
                ProductKind.PRODUCT, "Polo básico", null, null, StockUnit.UNIT, Tracking.NONE, null, 0, null, null, false, false, combinations,
                List.of(UNIT_PRICE), List.of("Talla", "Color"));

        var clean = ProductRules.validated(draft);

        assertThat(clean.variantAxes()).containsExactly("Talla", "Color");
        assertThat(clean.variants()).extracting(VariantDraft::name).containsExactly("M · Negro", "L · Negro");
        assertThat(clean.variants().getFirst().values()).containsExactly("M", "Negro");
    }

    @Test
    void everyCombinationNeedsOneValuePerAxisAndNoRepeats() {
        var missing = List.of(new VariantDraft(null, null, null, List.of("M")));
        var repeated = List.of(new VariantDraft(null, null, null, List.of("M", "Negro")), new VariantDraft(null, null, null, List.of("m", "negro")));
        for (var combinations : List.of(missing, repeated)) {
            var draft = new ProductDraft(
                    ProductKind.PRODUCT, "Polo básico", null, null, StockUnit.UNIT, Tracking.NONE, null, 0, null, null, false, false, combinations,
                    List.of(UNIT_PRICE), List.of("Talla", "Color"));
            assertThatThrownBy(() -> ProductRules.validated(draft)).isInstanceOf(DomainException.class);
        }
    }
}
