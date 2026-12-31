package com.nexaluvia.api.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.session.FlushMode;
import org.springframework.session.data.redis.config.ConfigureRedisAction;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;
import org.springframework.session.web.http.HttpSessionIdResolver;

/** Explicit opt-in; deployment supplies TLS and Redis connection settings. */
@Configuration(proxyBeanMethods = false)
@Profile("redis-session")
// Refresh the expiration during session resolution, not after a business operation
// has already produced its response. AuthSessionService also sees mutation failures.
@EnableRedisIndexedHttpSession(redisNamespace = "api:session", flushMode = FlushMode.IMMEDIATE)
public class RedisSessionConfiguration {
    @Bean ConfigureRedisAction configureRedisAction() { return ConfigureRedisAction.NO_OP; }

    @Bean HttpSessionIdResolver httpSessionIdResolver() { return new RealmSessionIdResolver(); }

    @Bean RedisSerializer<Object> springSessionDefaultRedisSerializer() { return new SessionJsonSerializer(); }

    @Bean AuthSessionService authSessionService(RedisIndexedSessionRepository sessions) {
        return new AuthSessionService(sessions);
    }
}
