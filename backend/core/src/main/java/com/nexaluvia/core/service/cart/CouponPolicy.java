package com.nexaluvia.core.service.cart;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

/** Shared calculation for cart, coupon application, order preview and checkout. No usage is reserved here. */
public final class CouponPolicy {
    private CouponPolicy() {}

    public record Conditions(String code, boolean active, Instant start, Instant end, int minAmount,
            Integer usageLimit, int usedCount, boolean usedByMember, String discountCode, int discountValue,
            Set<Long> excludedProducts) {}
    public record Line(long productId, long amount) {}
    public record Discount(String code, long amount, String errorCode) {
        public static Discount none() { return new Discount(null, 0, null); }
    }

    public enum Purpose { DISPLAY, APPLY, CHECKOUT }

    public static Discount evaluate(Conditions coupon, Instant now, long total, Collection<Line> purchasable) {
        return evaluate(coupon, now, total, purchasable, Purpose.DISPLAY);
    }

    public static Discount evaluate(Conditions coupon, Instant now, long total, Collection<Line> purchasable,
            Purpose purpose) {
        if (coupon == null) return rejected(null, "E3001");
        if (!coupon.active() || now.isBefore(coupon.start()) || !now.isBefore(coupon.end())) {
            return rejected(coupon.code(), "E3001");
        }
        if (purpose != Purpose.DISPLAY && coupon.usedByMember()) return rejected(coupon.code(), "E3001");
        if (total < coupon.minAmount()) return rejected(coupon.code(), "E3002");
        if (purpose == Purpose.DISPLAY && limitReached(coupon)) {
            return rejected(coupon.code(), "E3003");
        }
        var eligible = purchasable.stream().filter(line -> !coupon.excludedProducts().contains(line.productId())).toList();
        if (coupon.usedByMember() || eligible.isEmpty()) return rejected(coupon.code(), "E3001");
        // AP0012 checks the limit before applying. AP0015 reserves it atomically at confirmation,
        // not during AP0013's read-only quote; keep that separate from amount calculation.
        if (purpose == Purpose.APPLY && limitReached(coupon)) return rejected(coupon.code(), "E3003");
        long target = eligible.stream().mapToLong(Line::amount).reduce(0L, Math::addExact);
        long amount = switch (coupon.discountCode()) {
            case "10" -> coupon.discountValue();
            case "20" -> Math.multiplyExact(target, coupon.discountValue()) / 100;
            default -> throw new IllegalStateException("Unknown coupon discount code");
        };
        return new Discount(coupon.code(), Math.min(target, amount), null);
    }

    private static boolean limitReached(Conditions coupon) {
        return coupon.usageLimit() != null && coupon.usedCount() >= coupon.usageLimit();
    }

    private static Discount rejected(String code, String error) {
        return new Discount(code, 0, error);
    }
}
