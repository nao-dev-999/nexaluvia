package test.nexaluvia.ecapi.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class CoreArchitectureTest {

    @Test
    void coreMustNotDependOnApiBatchOrHttpLayer() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("test.nexaluvia.ecapi.core");

        noClasses().that().resideInAPackage("test.nexaluvia.ecapi.core..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "test.nexaluvia.ecapi.api..",
                        "test.nexaluvia.ecapi.batch..",
                        "jakarta.servlet..",
                        "org.springframework.web..")
                .check(classes);
    }
}
