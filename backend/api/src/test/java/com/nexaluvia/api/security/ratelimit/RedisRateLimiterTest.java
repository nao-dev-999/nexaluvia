package com.nexaluvia.api.security.ratelimit;

import static org.junit.jupiter.api.Assertions.*;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class RedisRateLimiterTest {
    @Test
    void fixedMinuteAllowsExactlyCapacityAndResetsAtNextMinute() {
        Instant start = Instant.parse("2026-12-31T00:00:45Z");
        AtomicLong nanos = new AtomicLong(TimeUnit.MILLISECONDS.toNanos(start.toEpochMilli()));
        var clock = new TimeMeter() {
            @Override public long currentTimeNanos() { return nanos.get(); }
            @Override public boolean isWallClockBased() { return true; }
        };
        for (int capacity : new int[]{10, 300}) {
            nanos.set(TimeUnit.MILLISECONDS.toNanos(start.toEpochMilli()));
            var bucket = Bucket.builder().withCustomTimePrecision(clock)
                    .addLimit(RedisRateLimiter.configuration(capacity, start).getBandwidths()[0]).build();
            assertTrue(bucket.tryConsume(capacity));
            assertEquals(15, RedisRateLimiter.retryAfter(bucket.tryConsumeAndReturnRemaining(1)));
            nanos.addAndGet(Duration.ofSeconds(14).toNanos() + 1);
            assertEquals(1, RedisRateLimiter.retryAfter(bucket.tryConsumeAndReturnRemaining(1)));
            nanos.addAndGet(Duration.ofSeconds(1).toNanos());
            assertTrue(bucket.tryConsume(capacity));
            assertFalse(bucket.tryConsume(1));
        }
    }

    @Test
    void retryAfterRoundsUpRatherThanReturningZero() {
        assertEquals(2, RedisRateLimiter.retryAfter(
                ConsumptionProbe.rejected(0, Duration.ofMillis(1001).toNanos(), 0)));
        assertEquals(0, RedisRateLimiter.retryAfter(ConsumptionProbe.consumed(0, 0)));
    }

    @Test
    void timeoutIncludesConnectionAcquisitionAndInterruptsWorker() throws Exception {
        try (var limiter = new RedisRateLimiter(null)) {
            var interrupted = new CountDownLatch(1);
            assertTimeoutPreemptively(Duration.ofSeconds(2), () ->
                    assertThrows(RateLimitUnavailableException.class, () -> limiter.withinBudget(() -> {
                        try {
                            Thread.sleep(Duration.ofSeconds(10));
                            return 0L;
                        } catch (InterruptedException failure) {
                            interrupted.countDown();
                            throw failure;
                        }
                    })));
            assertTrue(interrupted.await(1, TimeUnit.SECONDS));
            assertEquals(0L, limiter.withinBudget(() -> 0L));
        }
    }
}
