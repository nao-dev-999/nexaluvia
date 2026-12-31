package com.nexaluvia.api.security.ratelimit;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

@EnabledIfEnvironmentVariable(named = "NEXALUVIA_TEST_REDIS", matches = "true")
class RedisRateLimiterIntegrationTest {
    @Test
    void independentApiInstancesShareRedisQuotaAndExpireKeys() throws Exception {
        var firstFactory = factory();
        var secondFactory = factory();
        String key = "test:rate-limit:" + UUID.randomUUID();
        String separate = key + ":other";
        String concurrent = key + ":concurrent";
        var strings = new StringRedisTemplate(firstFactory);
        try (var first = limiter(firstFactory); var second = limiter(secondFactory)) {
            // Avoid a real minute rollover while testing the shared limit.
            long remaining = 60_000 - Math.floorMod(Instant.now().toEpochMilli(), 60_000);
            if (remaining < 5_000) Thread.sleep(Duration.ofMillis(remaining + 100));
            for (int i = 0; i < 10; i++) {
                assertEquals(0, (i % 2 == 0 ? first : second).retryAfterSeconds(key, 10));
            }
            long wait = second.retryAfterSeconds(key, 10);
            assertTrue(wait >= 1 && wait <= 60);
            assertTrue(first.retryAfterSeconds(key, 10) > 0);
            assertEquals(0, second.retryAfterSeconds(separate, 10));
            Long ttl = strings.getExpire(key);
            assertNotNull(ttl);
            assertTrue(ttl > 0 && ttl <= 120);

            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var tasks = new ArrayList<Callable<Long>>();
                for (int i = 0; i < 10; i++) {
                    var instance = i % 2 == 0 ? first : second;
                    tasks.add(() -> instance.retryAfterSeconds(concurrent, 5));
                }
                int allowed = 0;
                for (var future : executor.invokeAll(tasks)) {
                    if (future.get() == 0) allowed++;
                }
                assertEquals(5, allowed);
            }
        } finally {
            strings.delete(key);
            strings.delete(separate);
            strings.delete(concurrent);
            secondFactory.destroy();
            firstFactory.destroy();
        }
    }

    private static LettuceConnectionFactory factory() {
        var result = new LettuceConnectionFactory("127.0.0.1", 6379);
        result.afterPropertiesSet();
        result.start();
        try (var connection = result.getConnection()) {
            assertEquals("PONG", connection.ping());
        }
        return result;
    }

    private static RedisRateLimiter limiter(RedisConnectionFactory connectionFactory) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("redis", connectionFactory);
        return new RedisRateLimiter(beans.getBeanProvider(RedisConnectionFactory.class));
    }
}
