package com.nexaluvia.api.security;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "NEXALUVIA_TEST_REDIS", matches = "true")
class RedisSessionIntegrationTest {
    @Test void roundTripIndexRevocationAndReplay() {
        var factory = new LettuceConnectionFactory("127.0.0.1", 6379);
        factory.afterPropertiesSet();
        factory.start();
        try {
            var serializer = new SessionJsonSerializer();
            var template = new RedisTemplate<String, Object>();
            template.setConnectionFactory(factory);
            template.setDefaultSerializer(serializer);
            template.setKeySerializer(new StringRedisSerializer());
            template.setHashKeySerializer(new StringRedisSerializer());
            template.afterPropertiesSet();
            var repo = new RedisIndexedSessionRepository(template);
            repo.setRedisKeyNamespace("test:auth:" + UUID.randomUUID());
            repo.setDefaultSerializer(serializer);
            repo.setFlushMode(RedisSessionConfiguration.class.getAnnotation(EnableRedisIndexedHttpSession.class).flushMode());
            long id = java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            var member = new SessionPrincipal(id, SessionPrincipal.Realm.MEMBER, null, 100);
            var admin = new SessionPrincipal(id, SessionPrincipal.Realm.ADMIN, "10", 100);
            var memberSession = repo.createSession();
            memberSession.setMaxInactiveInterval(Duration.ofDays(30));
            memberSession.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, member.getName());
            memberSession.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                    new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(member, null, member.authorities())));
            repo.save(memberSession);
            var adminSession = repo.createSession();
            adminSession.setMaxInactiveInterval(Duration.ofMinutes(30));
            adminSession.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, admin.getName());
            adminSession.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                    new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.authorities())));
            repo.save(adminSession);
            try {
                var loaded = repo.findById(memberSession.getId());
                assertNotNull(loaded);
                assertEquals(Duration.ofDays(30), loaded.getMaxInactiveInterval());
                SecurityContext context = loaded.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
                assertEquals(member, context.getAuthentication().getPrincipal());
                assertEquals(Duration.ofMinutes(30), repo.findById(adminSession.getId()).getMaxInactiveInterval());
                assertTrue(repo.findByPrincipalName(member.getName()).containsKey(memberSession.getId()));
                new AuthSessionService(repo).revokeAll(SessionPrincipal.Realm.MEMBER, id);
                assertNull(repo.findById(memberSession.getId()));
                assertNotNull(repo.findById(adminSession.getId()));
            } finally {
                repo.deleteById(memberSession.getId());
                repo.deleteById(adminSession.getId());
            }

            var strings = new StringRedisTemplate(factory);
            var replay = new RedisMfaReplayStore(strings);
            String fingerprint = UUID.randomUUID().toString();
            try {
                assertTrue(replay.claim(id, fingerprint, Duration.ofSeconds(90)));
                assertFalse(replay.claim(id, fingerprint, Duration.ofSeconds(90)));
                Long ttl = strings.getExpire("api:mfa:used:" + id + ":" + fingerprint);
                assertNotNull(ttl);
                assertTrue(ttl > 0 && ttl <= 90);
            } finally {
                strings.delete("api:mfa:used:" + id + ":" + fingerprint);
            }
        } finally {
            factory.destroy();
        }
    }
}
