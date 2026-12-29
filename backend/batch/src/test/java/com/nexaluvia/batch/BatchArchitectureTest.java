package com.nexaluvia.batch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class BatchArchitectureTest {

    @Test
    void batchMustNotDependOnApi() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.nexaluvia.batch");

        noClasses().that().resideInAPackage("com.nexaluvia.batch..")
                .should().dependOnClassesThat().resideInAPackage("com.nexaluvia.api..")
                .check(classes);
    }
}
