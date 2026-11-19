package com.businessplatform;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Fails the build when a change breaks the agreed architecture. */
class HexagonalArchitectureTests {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.businessplatform");
    }

    @Test
    void businessRulesDependOnNoFrameworkOrDatabase() {
        noClasses()
                .that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..", "jakarta..", "java.sql..", "javax.sql..", "..application..", "..adapter..")
                .check(classes);
    }

    @Test
    void useCasesNeverTouchTheDatabaseOrTheWebDirectly() {
        noClasses()
                .that().resideInAPackage("..application..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.jdbc..", "org.springframework.web..", "jakarta.servlet..", "java.sql..", "..adapter..")
                .check(classes);
    }

    @Test
    void incomingAdaptersNeverReachTheDatabaseAdapters() {
        noClasses()
                .that().resideInAPackage("..adapter.in..")
                .should().dependOnClassesThat().resideInAnyPackage("..adapter.out..", "org.springframework.jdbc..")
                .check(classes);
    }

    @Test
    void salesFollowCapabilitiesAndSettingsNeverTheBusinessCategory() {
        noClasses()
                .that().resideInAPackage("com.businessplatform.sales..")
                .should().dependOnClassesThat().resideInAPackage("com.businessplatform.category..")
                .check(classes);
    }

    @Test
    void outgoingAdaptersNeverDependOnTheWeb() {
        noClasses()
                .that().resideInAPackage("..adapter.out..")
                .should().dependOnClassesThat().resideInAnyPackage("..adapter.in..", "jakarta.servlet..")
                .check(classes);
    }
}
