package test.nexaluvia.ecapi.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import test.nexaluvia.ecapi.core.CoreModule;

@SpringBootApplication(scanBasePackageClasses = {ApiApplication.class, CoreModule.class})
public class ApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }
}
