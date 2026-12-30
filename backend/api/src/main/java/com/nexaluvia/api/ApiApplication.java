package com.nexaluvia.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.nexaluvia.core.CoreModule;

@SpringBootApplication(scanBasePackageClasses = {ApiApplication.class, CoreModule.class})
public class ApiApplication {

    public static void main(String[] args) {
        java.security.Security.setProperty("networkaddress.cache.ttl", "5");
        SpringApplication.run(ApiApplication.class, args);
    }
}
