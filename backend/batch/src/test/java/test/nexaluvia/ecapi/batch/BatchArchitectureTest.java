package test.nexaluvia.ecapi.batch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class BatchArchitectureTest {

    @Test
    void batchMustNotDependOnApi() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("test.nexaluvia.ecapi.batch");

        noClasses().that().resideInAPackage("test.nexaluvia.ecapi.batch..")
                .should().dependOnClassesThat().resideInAPackage("test.nexaluvia.ecapi.api..")
                .check(classes);
    }
}
