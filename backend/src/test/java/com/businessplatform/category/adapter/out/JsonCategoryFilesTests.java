package com.businessplatform.category.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.category.domain.BusinessCapability;
import com.businessplatform.category.domain.CategoryCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonCategoryFilesTests {

    @Test
    void aNewCategoryOnlyNeedsItsFile() {
        var categories = new JsonCategoryFiles("classpath:category-fixtures/valid/*.json").load();

        assertThat(categories).singleElement().satisfies(category -> {
            assertThat(category.code()).isEqualTo("tea-shop");
            assertThat(category.capabilities()).containsExactly(BusinessCapability.WEIGHT_AND_MEASURE);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown-capability", "wrong-file-name", "unknown-field", "missing-name"})
    void aWrongFileStopsTheApplicationAndNamesTheFile(String fixture) {
        var files = new JsonCategoryFiles("classpath:category-fixtures/%s/*.json".formatted(fixture));

        assertThatThrownBy(files::load).isInstanceOf(IllegalStateException.class).hasMessageContaining(".json");
    }

    @Test
    void everyPublishedCategoryIsValid() {
        var published = new JsonCategoryFiles("classpath:business-categories/*.json").load();

        assertThat(new CategoryCatalog(published).all()).hasSizeGreaterThanOrEqualTo(20);
    }
}
