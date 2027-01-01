package com.nexaluvia.api.database;

import java.time.Duration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "nexaluvia.datasource")
public record ApiDatabaseProperties(
        @NotNull @Valid Pool writer,
        @NotNull @Valid Pool reader,
        @NotNull @Valid Hikari hikari) {

    public record Pool(String host, @Positive int maximumPoolSize) { }

    public record Hikari(
            @NotNull Duration connectionTimeout,
            @NotNull Duration validationTimeout,
            @NotNull Duration maxLifetime,
            @NotNull Duration keepaliveTime,
            @NotNull Duration leakDetectionThreshold) { }
}
