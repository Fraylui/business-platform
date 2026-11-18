package com.businessplatform.category.domain;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** A starting template for a kind of business. It suggests abilities and never limits what is sold. */
public record BusinessCategory(String code, String group, String name, List<String> keywords, Set<BusinessCapability> capabilities) {

    private static final Pattern SAFE_CODE = Pattern.compile("^[a-z]+(-[a-z]+)*$");

    public BusinessCategory {
        if (code == null || !SAFE_CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("Category code must use lowercase words separated by hyphens: " + code);
        }
        if (group == null || group.isBlank() || name == null || name.isBlank()) {
            throw new IllegalArgumentException("Category needs a group and a name: " + code);
        }
        if (keywords == null || capabilities == null) {
            throw new IllegalArgumentException("Category needs keywords and capabilities: " + code);
        }
        keywords = List.copyOf(keywords);
        capabilities = Set.copyOf(capabilities);
    }
}
