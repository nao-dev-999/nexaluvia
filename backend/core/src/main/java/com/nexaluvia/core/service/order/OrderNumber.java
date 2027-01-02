package com.nexaluvia.core.service.order;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class OrderNumber {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyMMdd", Locale.ROOT)
            .withZone(ZoneId.of("Asia/Tokyo"));

    private OrderNumber() {}

    public static String create(Instant now, long sequence) {
        if (sequence < 1 || sequence > 99_999_999L) throw new IllegalStateException("Order sequence exhausted");
        String prefix = DATE.format(now) + String.format(Locale.ROOT, "%08d", sequence);
        return prefix + String.format(Locale.ROOT, "%02d", Long.parseLong(prefix) % 97);
    }
}
