package com.nexaluvia.api.security;

import com.nexaluvia.core.client.MfaReplayStore;
import com.nexaluvia.core.exception.BusinessException;
import java.time.Duration;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

public final class RedisMfaReplayStore implements MfaReplayStore {
    private final StringRedisTemplate redis;
    public RedisMfaReplayStore(StringRedisTemplate redis) { this.redis = Objects.requireNonNull(redis); }

    @Override public boolean claim(long adminId, String fingerprint, Duration ttl) {
        try {
            Boolean result = redis.opsForValue().setIfAbsent(
                    "api:mfa:used:" + adminId + ":" + fingerprint, "1", ttl);
            if (result == null) throw new BusinessException("E0008");
            return result;
        } catch (DataAccessException failure) {
            throw new BusinessException("E0008");
        }
    }
}
