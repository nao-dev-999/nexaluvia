package com.nexaluvia.api;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ApiArchitectureTest {

    private final com.tngtech.archunit.core.domain.JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.nexaluvia.api");

    @Test
    void apiMustNotDependOnBatch() {
        noClasses().that().resideInAPackage("com.nexaluvia.api..")
                .should().dependOnClassesThat().resideInAPackage("com.nexaluvia.batch..")
                .check(classes);
    }

    @Test
    void controllersMustNotAccessRepositoriesDirectly() {
        noClasses().that().resideInAPackage("com.nexaluvia.api.controller..")
                .should().dependOnClassesThat().resideInAPackage("com.nexaluvia.core.repository..")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void servicesMustNotDependOnHttpLayer() {
        noClasses().that().resideInAPackage("com.nexaluvia.api.service..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "jakarta.servlet..", "org.springframework.web..")
                .allowEmptyShould(true)
                .check(classes);
    }
}
