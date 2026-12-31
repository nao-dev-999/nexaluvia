package com.nexaluvia.api.service.catalog;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.repository.CategoryRow;
import com.nexaluvia.core.service.CategoryQueryService;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

class CategoryReadServiceTest {
    private static final CategoryRow ACTIVE = new CategoryRow(1L, null, "衣類", 1, true, 3);
    private static final CategoryRow INACTIVE = new CategoryRow(2L, 1L, "非公開", 2, false, 4);
    private final FakeRedis redis = new FakeRedis();
    private final FakeQuery query = new FakeQuery();
    private final CategoryCache cache = new CategoryCache(redis, JsonMapper.builder().build());
    private final CategoryReadService service = new CategoryReadService(query, cache);

    @Test
    void cacheMissReadsCustomerDataAndStoresItForFiveMinutesThenHitAvoidsDatabase() {
        var first = service.findCategories(false);
        assertEquals(1, first.size());
        assertEquals("衣類", first.getFirst().name());
        assertNull(first.getFirst().parentId());
        assertEquals(Duration.ofMinutes(5), redis.ttl);
        assertEquals(CategoryCache.KEY, redis.key);
        assertEquals(first, service.findCategories(false));
        assertEquals(1, query.customerReads);
        assertEquals(0, query.adminReads);
        assertEquals(1, redis.writes);
    }

    @Test
    void administratorBypassesCacheEvenWhenItHasCustomerDataAndDoesNotOverwriteIt() {
        service.findCategories(false);
        String cached = redis.value;
        int reads = redis.reads;
        var result = service.findCategories(true);
        assertEquals(2, result.size());
        assertFalse(result.getLast().active());
        assertEquals(1, query.adminReads);
        assertEquals(reads, redis.reads);
        assertEquals(1, redis.writes);
        assertEquals(cached, redis.value);
    }

    @Test
    void emptyResultIsCached() {
        query.customerRows = List.of();
        assertEquals(List.of(), service.findCategories(false));
        assertEquals(List.of(), service.findCategories(false));
        assertEquals(1, query.customerReads);
    }

    @Test
    void redisReadAndWriteFailureFallsBackToDatabase() {
        redis.fail = true;
        assertEquals(1, service.findCategories(false).size());
        assertEquals(1, query.customerReads);
        assertEquals(1, redis.writes);
    }

    @Test
    void corruptOrInactiveCacheEntryIsNotReturned() {
        redis.value = "invalid-json";
        assertEquals(1, service.findCategories(false).size());
        redis.value = """
                {"items":[{"categoryId":2,"parentId":1,"name":"非公開","sortNo":2,"active":false,"version":4}]}
                """;
        assertEquals(1, service.findCategories(false).size());
        assertEquals(2, query.customerReads);
    }

    @Test
    void databaseFailureIsNotTreatedAsCacheFailureOrCached() {
        query.customerFailure = true;
        assertThrows(IllegalStateException.class, () -> service.findCategories(false));
        assertEquals(0, redis.writes);
        query.customerFailure = false;
        assertEquals(1, service.findCategories(false).size());
    }

    private static final class FakeQuery extends CategoryQueryService {
        int customerReads;
        int adminReads;
        boolean customerFailure;
        List<CategoryRow> customerRows = List.of(ACTIVE);

        FakeQuery() { super(null); }

        @Override public List<CategoryRow> findForCustomer() {
            customerReads++;
            if (customerFailure) throw new IllegalStateException("database unavailable");
            return customerRows;
        }

        @Override public List<CategoryRow> findForAdmin() {
            adminReads++;
            return List.of(ACTIVE, INACTIVE);
        }
    }

    private static final class FakeRedis extends StringRedisTemplate {
        String key;
        String value;
        Duration ttl;
        int reads;
        int writes;
        boolean fail;

        @Override
        @SuppressWarnings("unchecked")
        public ValueOperations<String, String> opsForValue() {
            return (ValueOperations<String, String>) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ValueOperations.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "get" -> {
                                reads++;
                                if (fail) throw new RedisConnectionFailureException("offline");
                                assertEquals(CategoryCache.KEY, args[0]);
                                return value;
                            }
                            case "set" -> {
                                writes++;
                                if (fail) throw new RedisConnectionFailureException("offline");
                                key = (String) args[0];
                                value = (String) args[1];
                                ttl = (Duration) args[2];
                                return null;
                            }
                            default -> throw new UnsupportedOperationException(method.getName());
                        }
                    });
        }
    }
}
