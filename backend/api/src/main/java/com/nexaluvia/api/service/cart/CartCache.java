package com.nexaluvia.api.service.cart;

import com.nexaluvia.core.component.ApplicationWarningLog;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.cart.CartSnapshot;
import java.time.Duration;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("database")
public class CartCache {
    private static final Duration TTL = Duration.ofHours(1);
    private final StringRedisTemplate redis;
    private final JsonMapper mapper;

    public CartCache(StringRedisTemplate redis, JsonMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    static String key(CartOwner owner) {
        if (owner.memberId() != null) return "api:cart:member:" + owner.memberId() + ":v1";
        if (owner.guestCartId() != null) return "api:cart:guest:" + owner.guestCartId() + ":v1";
        throw new IllegalArgumentException("Cart owner required");
    }

    public Optional<CartSnapshot> get(CartOwner owner) {
        try {
            String raw = redis.opsForValue().get(key(owner));
            if (raw == null) return Optional.empty();
            var snapshot = mapper.readValue(raw, CartSnapshot.class);
            if (snapshot == null || snapshot.cartId() == null || snapshot.version() < 1
                    || snapshot.items().stream().anyMatch(i -> i.cartItemId() <= 0 || i.skuId() <= 0
                            || i.quantity() < 1 || i.quantity() > 99)) return Optional.empty();
            return Optional.of(snapshot);
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
            return Optional.empty();
        }
    }

    public void put(CartOwner owner, CartSnapshot snapshot) {
        try {
            redis.opsForValue().set(key(owner), mapper.writeValueAsString(snapshot), TTL);
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
        }
    }

    public void invalidate(CartOwner owner) {
        try {
            redis.delete(key(owner));
        } catch (DataAccessException failure) {
            warn(failure);
        }
    }

    private static void warn(RuntimeException failure) {
        ApplicationWarningLog.continuedAfterFailure(CartCache.class,
                ApplicationWarningLog.ContinuedFailure.ELASTICACHE, failure);
    }
}
