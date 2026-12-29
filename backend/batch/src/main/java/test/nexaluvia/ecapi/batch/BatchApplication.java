package test.nexaluvia.ecapi.batch;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import test.nexaluvia.ecapi.core.CoreModule;

@SpringBootApplication(scanBasePackageClasses = {BatchApplication.class, CoreModule.class})
public class BatchApplication {

    public static void main(String[] args) {
        // Job selection and execution will be enabled only when the batch foundation is implemented.
        throw new IllegalStateException("Batch jobs are not implemented yet");
    }
}
