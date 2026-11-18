package com.businessplatform.category.domain;

import static com.businessplatform.category.domain.BusinessCapability.EXPIRY_TRACKING;
import static com.businessplatform.category.domain.BusinessCapability.SERIAL_NUMBERS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CategoryCatalogTests {

    private static final BusinessCategory PHARMACY = category("pharmacy", "Salud", "Botica", Set.of(EXPIRY_TRACKING));
    private static final BusinessCategory PHONES = category("phone-store", "Comercio", "Celulares", Set.of(SERIAL_NUMBERS));

    @Test
    void aBusinessWithSeveralCategoriesGetsTheAbilitiesOfAll() {
        var catalog = new CategoryCatalog(List.of(PHARMACY, PHONES));

        assertThat(catalog.capabilitiesOf(List.of("pharmacy", "phone-store"))).containsExactlyInAnyOrder(EXPIRY_TRACKING, SERIAL_NUMBERS);
    }

    @Test
    void anUnknownCategoryIsRejected() {
        var catalog = new CategoryCatalog(List.of(PHARMACY));

        assertThatThrownBy(() -> catalog.capabilitiesOf(List.of("unknown")))
                .isInstanceOfSatisfying(DomainException.class, failure -> assertThat(failure.code()).isEqualTo("UNKNOWN_CATEGORY"));
    }

    @Test
    void categoriesAreListedByGroupAndName() {
        assertThat(new CategoryCatalog(List.of(PHARMACY, PHONES)).all()).containsExactly(PHONES, PHARMACY);
    }

    @Test
    void repeatedCodesAreRejected() {
        assertThatThrownBy(() -> new CategoryCatalog(List.of(PHARMACY, PHARMACY))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anEmptyListIsRejected() {
        assertThatThrownBy(() -> new CategoryCatalog(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unsafeCodesAreRejected() {
        assertThatThrownBy(() -> category("Botica 1", "Salud", "Botica", Set.of())).isInstanceOf(IllegalArgumentException.class);
    }

    private static BusinessCategory category(String code, String group, String name, Set<BusinessCapability> capabilities) {
        return new BusinessCategory(code, group, name, List.of(), capabilities);
    }
}
