package test.nexaluvia.ecapi.api;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ApiArchitectureTest {

    private final com.tngtech.archunit.core.domain.JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("test.nexaluvia.ecapi.api");

    @Test
    void apiMustNotDependOnBatch() {
        noClasses().that().resideInAPackage("test.nexaluvia.ecapi.api..")
                .should().dependOnClassesThat().resideInAPackage("test.nexaluvia.ecapi.batch..")
                .check(classes);
    }

    @Test
    void controllersMustNotAccessRepositoriesDirectly() {
        noClasses().that().resideInAPackage("test.nexaluvia.ecapi.api.controller..")
                .should().dependOnClassesThat().resideInAPackage("test.nexaluvia.ecapi.core.repository..")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void servicesMustNotDependOnHttpLayer() {
        noClasses().that().resideInAPackage("test.nexaluvia.ecapi.api.service..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "jakarta.servlet..", "org.springframework.web..")
                .allowEmptyShould(true)
                .check(classes);
    }
}
