package com.nexaluvia.core.client.search;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

public final class ProductIndexNames {
    public static final String ALIAS = "products";
    private static final Pattern GENERATION = Pattern.compile("products_[0-9]{14}");
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("uuuuMMddHHmmss")
            .withZone(ZoneId.of("Asia/Tokyo"));

    private ProductIndexNames() {}

    public static String at(Instant startedAt) {
        return "products_" + TIMESTAMP.format(startedAt);
    }

    public static boolean isGeneration(String name) {
        return name != null && GENERATION.matcher(name).matches();
    }

    public static String requireGeneration(String name) {
        if (!isGeneration(name)) {
            throw new IllegalArgumentException("Invalid product index generation");
        }
        return name;
    }
}
