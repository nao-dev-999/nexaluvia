package com.nexaluvia.core.service.order;

import com.nexaluvia.core.service.cart.CheckoutCart;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntToLongFunction;

/** BR-035: deterministic integer allocation with per-line caps. */
public final class OrderAllocation {
    private OrderAllocation() {}

    public record Allocated(CheckoutCart.Line line, int couponAllocated, int pointAllocated) {}

    public static List<Allocated> allocate(CheckoutCart cart, long coupon, long points) {
        var lines = cart.items();
        long[] discounts = distribute(lines, coupon, i -> lines.get(i).couponEligible(),
                i -> gross(lines.get(i)));
        long[] used = distribute(lines, points, i -> true,
                i -> gross(lines.get(i)) - discounts[i]);
        return java.util.stream.IntStream.range(0, lines.size())
                .mapToObj(i -> new Allocated(lines.get(i), Math.toIntExact(discounts[i]), Math.toIntExact(used[i])))
                .toList();
    }

    private static long gross(CheckoutCart.Line line) {
        return (long) line.amount() * line.quantity();
    }

    private static long[] distribute(List<CheckoutCart.Line> lines, long amount,
            IntPredicate eligible, IntToLongFunction capacity) {
        int size = lines.size();
        long[] result = new long[size];
        var candidates = java.util.stream.IntStream.range(0, size).boxed()
                .filter(i -> eligible.test(i)).sorted(Comparator
                        .<Integer>comparingLong(i -> gross(lines.get(i))).reversed()
                        .thenComparingLong(i -> lines.get(i).cartItemId())).toList();
        long base = candidates.stream().mapToLong(i -> capacity.applyAsLong(i)).reduce(0L, Math::addExact);
        if (amount < 0 || amount > base) throw new IllegalArgumentException("Allocation exceeds eligible total");
        if (amount == 0) return result;
        long remaining = amount;
        for (int i : candidates) {
            result[i] = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(capacity.applyAsLong(i)))
                    .divide(BigInteger.valueOf(base)).longValueExact();
            remaining -= result[i];
        }
        for (int i : candidates) {
            long extra = Math.min(remaining, capacity.applyAsLong(i) - result[i]);
            result[i] += extra;
            remaining -= extra;
            if (remaining == 0) break;
        }
        if (remaining != 0) throw new IllegalStateException("Unallocated remainder");
        return result;
    }
}
