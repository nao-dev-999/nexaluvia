package com.nexaluvia.api.security.ratelimit;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisException;
import io.lettuce.core.api.async.RedisAsyncCommands;
import io.lettuce.core.cluster.api.async.RedisAdvancedClusterAsyncCommands;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionFactory;

/** Bucket4j CAS over the existing Spring-managed Lettuce connection, shared across API instances. */
public final class RedisRateLimiter implements RateLimitBackend, AutoCloseable {
    static final Duration TIMEOUT = Duration.ofMillis(500);
    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final int MAX_IN_FLIGHT = 200;

    private final ObjectProvider<RedisConnectionFactory> redis;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(0, MAX_IN_FLIGHT, 1,
            TimeUnit.SECONDS, new SynchronousQueue<>(),
            Thread.ofVirtual().name("api-rate-limit-", 0).factory());

    public RedisRateLimiter(ObjectProvider<RedisConnectionFactory> redis) {
        this.redis = redis;
    }

    @Override
    public long retryAfterSeconds(String key, int capacity) {
        return withinBudget(() -> consume(key, capacity));
    }

    // The deadline also includes initial Redis connection acquisition, not just CAS commands.
    long withinBudget(Callable<Long> work) {
        Future<Long> pending;
        try {
            pending = workers.submit(work);
        } catch (RejectedExecutionException failure) {
            throw new RateLimitUnavailableException(failure);
        }
        try {
            return pending.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException failure) {
            pending.cancel(true);
            throw new RateLimitUnavailableException(failure);
        } catch (InterruptedException failure) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new RateLimitUnavailableException(failure);
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Error error) throw error;
            if (cause instanceof DataAccessException || cause instanceof RedisException
                    || cause instanceof io.github.bucket4j.TimeoutException
                    || cause instanceof io.github.bucket4j.BucketExceptions.BucketExecutionException
                    || cause instanceof BeansException) {
                throw new RateLimitUnavailableException(cause);
            }
            if (cause instanceof RuntimeException unexpected) throw unexpected;
            throw new IllegalStateException("Unexpected rate-limit execution failure", cause);
        }
    }

    @SuppressWarnings("unchecked")
    private long consume(String key, int capacity) {
        try (var connection = redis.getObject().getConnection()) {
            Object nativeConnection = connection.getNativeConnection();
            Bucket4jLettuce.LettuceBasedProxyManagerBuilder<byte[]> builder;
            if (nativeConnection instanceof RedisAdvancedClusterAsyncCommands<?, ?> cluster) {
                builder = Bucket4jLettuce.casBasedBuilder(
                        (RedisAdvancedClusterAsyncCommands<byte[], byte[]>) cluster);
            } else if (nativeConnection instanceof RedisAsyncCommands<?, ?> standalone) {
                builder = Bucket4jLettuce.casBasedBuilder(
                        (RedisAsyncCommands<byte[], byte[]>) standalone);
            } else {
                throw new IllegalStateException("Rate limiting requires the Lettuce Redis adapter");
            }
            var manager = builder.requestTimeout(TIMEOUT)
                    .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(MINUTE))
                    .build();
            var bucket = manager.getProxy(key.getBytes(StandardCharsets.UTF_8),
                    () -> configuration(capacity, Instant.now()));
            return retryAfter(bucket.tryConsumeAndReturnRemaining(1));
        }
    }

    static BucketConfiguration configuration(int capacity, Instant now) {
        Instant nextMinute = now.truncatedTo(ChronoUnit.MINUTES).plus(MINUTE);
        return BucketConfiguration.builder()
                .addLimit(limit -> limit.capacity(capacity).refillIntervallyAligned(capacity, MINUTE, nextMinute))
                .build();
    }

    static long retryAfter(ConsumptionProbe probe) {
        if (probe.isConsumed()) return 0;
        return Math.max(1, Math.ceilDiv(probe.getNanosToWaitForRefill(), TimeUnit.SECONDS.toNanos(1)));
    }

    @Override
    public void close() {
        workers.shutdownNow();
    }
}
