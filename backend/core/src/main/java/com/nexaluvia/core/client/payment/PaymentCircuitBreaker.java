package com.nexaluvia.core.client.payment;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;

/** One circuit per API process for IF0001. AP0014 only observes; the future payment client acquires permits. */
public final class PaymentCircuitBreaker {
    public record Permit(long generation, boolean probe) {}
    private final LongSupplier nanoTime;
    private final long waitNanos;
    private final int threshold;
    private long generation;
    private long openUntil;
    private int failures;
    private boolean open;
    private boolean probing;

    public PaymentCircuitBreaker() {
        this(System::nanoTime, Duration.ofSeconds(30), 5);
    }

    public PaymentCircuitBreaker(LongSupplier nanoTime, Duration wait, int threshold) {
        if (threshold <= 0 || wait.isNegative() || wait.isZero()) {
            throw new IllegalArgumentException("Invalid circuit settings");
        }
        this.nanoTime = nanoTime;
        this.waitNanos = wait.toNanos();
        this.threshold = threshold;
    }

    public synchronized boolean available() {
        return !open || (!probing && nanoTime.getAsLong() - openUntil >= 0);
    }

    public synchronized Optional<Permit> acquire() {
        if (!available()) return Optional.empty();
        if (open) probing = true;
        return Optional.of(new Permit(generation, open));
    }

    /** Call for a valid remote response (including a non-failure HTTP 4xx). */
    public synchronized void completed(Permit permit) {
        if (permit.generation() != generation || (open && !permit.probe())) return;
        if (permit.probe()) generation++;
        failures = 0;
        open = false;
        probing = false;
    }

    /** Call for a transport error or HTTP 5xx, not for HTTP 4xx. */
    public synchronized void failed(Permit permit) {
        if (permit.generation() != generation || (open && !permit.probe())) return;
        if (permit.probe() || ++failures >= threshold) {
            generation++;
            open = true;
            probing = false;
            openUntil = nanoTime.getAsLong() + waitNanos;
        }
    }
}
