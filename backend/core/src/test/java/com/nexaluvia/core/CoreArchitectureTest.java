package com.nexaluvia.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class CoreArchitectureTest {

    @Test
    void coreMustNotDependOnApiBatchOrHttpLayer() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.nexaluvia.core");

        noClasses().that().resideInAPackage("com.nexaluvia.core..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.nexaluvia.api..",
                        "com.nexaluvia.batch..",
                        "jakarta.servlet..",
                        "org.springframework.web..")
                .check(classes);
    }
}
