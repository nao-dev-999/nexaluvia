package com.nexaluvia.core.service.order;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Shared BR-029/031 rules; use the purchase-time returnability flag, not current catalog settings. */
public final class OrderReturnPolicy {
    private static final int RETURN_DAYS = 14;

    private OrderReturnPolicy() {}

    public static boolean canCancel(String statusCode) {
        return "15".equals(statusCode) || "20".equals(statusCode);
    }

    public static boolean withinReturnPeriod(String statusCode, Instant shippedAt, Instant now) {
        if (!"40".equals(statusCode) || shippedAt == null || now.isBefore(shippedAt)) return false;
        return !now.isAfter(shippedAt.plus(RETURN_DAYS, ChronoUnit.DAYS));
    }

    public static int returnableQuantity(boolean withinPeriod, boolean returnable, int purchased, long requested) {
        if (!withinPeriod || !returnable || purchased <= 0) return 0;
        return (int) Math.max(0L, purchased - Math.max(0L, requested));
    }

    public static boolean consumesReturnQuantity(String returnStatus) {
        return !"50".equals(returnStatus);
    }
}
