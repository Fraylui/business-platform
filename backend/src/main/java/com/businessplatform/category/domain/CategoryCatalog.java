package com.businessplatform.category.domain;

import com.businessplatform.common.DomainException;
import java.text.Collator;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The published list of categories, checked as a whole when the application starts. */
public final class CategoryCatalog {

    private final List<BusinessCategory> categories;
    private final Map<String, BusinessCategory> byCode;

    public CategoryCatalog(List<BusinessCategory> categories) {
        if (categories.isEmpty()) {
            throw new IllegalArgumentException("At least one business category is required");
        }
        this.byCode = categories.stream().collect(Collectors.toUnmodifiableMap(BusinessCategory::code, Function.identity(), (first, second) -> {
            throw new IllegalArgumentException("Duplicate business category: " + first.code());
        }));
        var spanish = Collator.getInstance(Locale.forLanguageTag("es-PE"));
        this.categories = categories.stream()
                .sorted(Comparator.comparing(BusinessCategory::group, spanish).thenComparing(BusinessCategory::name, spanish))
                .toList();
    }

    public List<BusinessCategory> all() {
        return categories;
    }

    /** Combines the abilities of every chosen category, because one business can be several things. */
    public Set<BusinessCapability> capabilitiesOf(List<String> codes) {
        var capabilities = EnumSet.noneOf(BusinessCapability.class);
        for (var code : codes) {
            var category = byCode.get(code);
            if (category == null) {
                throw new DomainException(DomainException.Kind.UNPROCESSABLE, "UNKNOWN_CATEGORY", "Elige un rubro de la lista.");
            }
            capabilities.addAll(category.capabilities());
        }
        return capabilities;
    }
}
