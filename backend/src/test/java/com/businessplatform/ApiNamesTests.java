package com.businessplatform;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The API contract names each type by its simple name, so two records with the same name in different modules
 * silently merge into one and one of them disappears from the contract.
 */
class ApiNamesTests {

    @Test
    void typesThatTheApiCanShowHaveUniqueNames() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.businessplatform");
        var repeated = classes.stream()
                .filter(JavaClass::isRecord)
                .filter(type -> !type.getModifiers().contains(JavaModifier.PRIVATE))
                .filter(type -> type.getPackageName().contains(".domain") || type.getPackageName().endsWith(".adapter.in")
                        || type.getPackageName().endsWith(".application"))
                .collect(Collectors.groupingBy(JavaClass::getSimpleName, Collectors.mapping(JavaClass::getName, Collectors.toList())))
                .entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> entry.getKey() + " " + entry.getValue())
                .toList();
        assertThat(repeated).isEmpty();
    }
}
