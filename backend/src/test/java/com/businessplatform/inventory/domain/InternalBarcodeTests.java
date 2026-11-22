package com.businessplatform.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class InternalBarcodeTests {

    @Test
    void buildsAValidEan13InTheInStoreRange() {
        assertThat(InternalBarcode.ean13(1)).isEqualTo("2000000000015");
        assertThat(InternalBarcode.ean13(9_999_999_999L)).startsWith("20").hasSize(13);
    }

    @Test
    void computesTheGs1CheckDigit() {
        // A published example: 400638133393 → 1.
        assertThat(InternalBarcode.checkDigit("400638133393")).isEqualTo(1);
    }

    @Test
    void refusesNumbersOutsideTheRange() {
        assertThatThrownBy(() -> InternalBarcode.ean13(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
