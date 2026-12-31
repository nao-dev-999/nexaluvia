package com.nexaluvia.api.service.catalog;

import com.nexaluvia.core.component.ApplicationWarningLog;
import com.nexaluvia.core.component.ApplicationWarningLog.ContinuedFailure;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Cache of customer-visible data only. Redis failures do not prevent a database read. */
@Component
@Profile("database")
public class CategoryCache {
    static final String KEY = "api:catalog:categories:customer:v1";
    static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redis;
    private final JsonMapper mapper;

    public CategoryCache(StringRedisTemplate redis, JsonMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    public Optional<List<CategoryView>> get() {
        try {
            String value = redis.opsForValue().get(KEY);
            if (value == null) return Optional.empty();
            CacheEntry entry = mapper.readValue(value, CacheEntry.class);
            if (entry == null || entry.items() == null
                    || entry.items().stream().anyMatch(item -> item == null || !item.active())) {
                return Optional.empty();
            }
            return Optional.of(List.copyOf(entry.items()));
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
            return Optional.empty();
        }
    }

    public void put(List<CategoryView> items) {
        try {
            redis.opsForValue().set(KEY, mapper.writeValueAsString(new CacheEntry(items)), TTL);
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
        }
    }

    private static void warn(RuntimeException failure) {
        ApplicationWarningLog.continuedAfterFailure(CategoryCache.class, ContinuedFailure.ELASTICACHE, failure);
    }

    private record CacheEntry(List<CategoryView> items) {}
}
