package com.nexaluvia.core.service.order;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.IntStream;

/** Shared delivery rules for AP0013, AP0020 and AP0015. */
public final class ShippingPolicy {
    public static final String METHOD_CODE = "10";
    private static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");
    private static final List<String> SLOTS = List.of("00", "10", "20", "30", "40", "50");
    private final int standardFee;
    private final int remoteFee;
    private final int freeThreshold;
    private final List<String> remotePrefixes;

    public ShippingPolicy(int standardFee, int remoteFee, int freeThreshold, List<String> remotePrefixes) {
        if (standardFee < 0 || remoteFee < 0 || freeThreshold < 0) {
            throw new IllegalArgumentException("Shipping amounts must be nonnegative");
        }
        this.standardFee = standardFee;
        this.remoteFee = remoteFee;
        this.freeThreshold = freeThreshold;
        this.remotePrefixes = List.copyOf(remotePrefixes);
        if (this.remotePrefixes.stream().anyMatch(value -> !value.matches("[0-9]{1,7}"))) {
            throw new IllegalArgumentException("Remote postal code prefixes must contain 1 to 7 ASCII digits");
        }
    }

    public boolean remote(String postalCode) {
        return remotePrefixes.stream().anyMatch(postalCode::startsWith);
    }

    public int fee(String postalCode, long discountedItemTotal) {
        if (remote(postalCode)) return remoteFee;
        return discountedItemTotal >= freeThreshold ? 0 : standardFee;
    }

    public record Option(String shippingMethodCode, String name, int shippingFee) {}
    public record Options(List<Option> items, List<LocalDate> deliveryDates, List<String> deliverySlots) {}

    public Options options(String postalCode, long discountedItemTotal, Instant now) {
        var items = List.of(new Option(METHOD_CODE, "宅配便", fee(postalCode, discountedItemTotal)));
        if (remote(postalCode)) return new Options(items, List.of(), List.of("00"));
        var today = now.atZone(JAPAN).toLocalDate();
        return new Options(items, IntStream.rangeClosed(3, 10).mapToObj(today::plusDays).toList(), SLOTS);
    }
}
