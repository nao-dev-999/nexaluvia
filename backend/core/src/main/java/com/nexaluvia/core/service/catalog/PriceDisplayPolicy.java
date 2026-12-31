package com.nexaluvia.core.service.catalog;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** BR-002 and BR-054: effective price and eligibility of the regular-price comparison. */
public final class PriceDisplayPolicy {
    public record Period(String code, int amount, Instant start, Instant end) {
        boolean contains(Instant at) {
            return !at.isBefore(start) && (end == null || at.isBefore(end));
        }
    }

    public record Effective(int amount, Integer regularAmount) {}

    private static final Duration TWO_WEEKS = Duration.ofDays(14);
    private static final Duration EIGHT_WEEKS = Duration.ofDays(56);
    private static final String REGULAR = "10";
    private static final String SALE = "20";

    private PriceDisplayPolicy() {}

    public static Effective effective(List<Period> history, Instant publishedAt, Instant now) {
        Period regular = active(history, REGULAR, now);
        Period sale = active(history, SALE, now);
        if (sale == null) return regular == null ? null : new Effective(regular.amount(), null);
        Integer comparison = regular != null && eligible(history, publishedAt, sale.start(), regular.amount())
                ? regular.amount() : null;
        return new Effective(sale.amount(), comparison);
    }

    private static Period active(List<Period> history, String code, Instant at) {
        return history.stream().filter(p -> code.equals(p.code()) && p.contains(at))
                .max(java.util.Comparator.comparing(Period::start)).orElse(null);
    }

    public static boolean eligible(List<Period> history, Instant publishedAt, Instant saleStart, int amount) {
        if (publishedAt == null || !publishedAt.isBefore(saleStart)) return false;
        Instant start = saleStart.minus(EIGHT_WEEKS);
        if (publishedAt.isAfter(start)) start = publishedAt;
        // Partition at every price transition. Count the union of regular-price intervals,
        // not elapsed time during overlapping sale intervals.
        var boundaries = new TreeSet<Instant>();
        boundaries.add(start);
        boundaries.add(saleStart);
        for (var p : history) {
            if (p.start().isAfter(start) && p.start().isBefore(saleStart)) boundaries.add(p.start());
            if (p.end() != null && p.end().isAfter(start) && p.end().isBefore(saleStart)) boundaries.add(p.end());
        }
        var points = new ArrayList<>(boundaries);
        Duration sold = Duration.ZERO;
        Instant last = null;
        for (int i = 0; i + 1 < points.size(); i++) {
            Instant from = points.get(i);
            var regular = active(history, REGULAR, from);
            if (regular != null && regular.amount() == amount && active(history, SALE, from) == null) {
                last = points.get(i + 1);
                sold = sold.plus(Duration.between(from, last));
            }
        }
        return sold.compareTo(TWO_WEEKS) >= 0
                && sold.multipliedBy(2).compareTo(Duration.between(start, saleStart)) > 0
                && last != null && Duration.between(last, saleStart).compareTo(TWO_WEEKS) < 0;
    }
}
