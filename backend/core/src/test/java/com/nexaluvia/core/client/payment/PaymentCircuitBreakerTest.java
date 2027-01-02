package com.nexaluvia.core.client.payment;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class PaymentCircuitBreakerTest {
    @Test void observesWithoutAcquiringAndAllowsSingleProbeOnlyAfterThirtySeconds() {
        var time = new AtomicLong();
        var breaker = new PaymentCircuitBreaker(time::get, Duration.ofSeconds(30), 5);
        var stale = breaker.acquire().orElseThrow();
        for (int i = 0; i < 4; i++) {
            breaker.failed(breaker.acquire().orElseThrow());
            assertTrue(breaker.available());
        }
        breaker.failed(breaker.acquire().orElseThrow());
        breaker.completed(stale); // An earlier concurrent response cannot prematurely close the circuit.
        assertFalse(breaker.available());
        assertTrue(breaker.acquire().isEmpty());
        time.set(Duration.ofSeconds(30).toNanos() - 1);
        assertFalse(breaker.available());
        time.incrementAndGet();
        assertTrue(breaker.available());
        assertTrue(breaker.available()); // AP0014 does not consume the probe.
        var probe = breaker.acquire().orElseThrow();
        assertTrue(probe.probe());
        assertFalse(breaker.available());
        assertTrue(breaker.acquire().isEmpty());
        breaker.failed(probe);
        assertFalse(breaker.available());
        time.addAndGet(Duration.ofSeconds(30).toNanos());
        breaker.completed(breaker.acquire().orElseThrow());
        assertTrue(breaker.available());
        assertFalse(breaker.acquire().orElseThrow().probe());
    }
}
