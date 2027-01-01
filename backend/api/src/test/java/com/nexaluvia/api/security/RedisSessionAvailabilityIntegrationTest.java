package com.nexaluvia.api.security;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import jakarta.servlet.http.Cookie;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;
import org.springframework.session.web.http.SessionRepositoryFilter;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "NEXALUVIA_TEST_REDIS", matches = "true")
class RedisSessionAvailabilityIntegrationTest {
    @Test
    void realRedisLookupAndExpirationRefreshFailuresStopBeforeBusinessCode() throws Exception {
        var factory = new LettuceConnectionFactory("127.0.0.1", 6379);
        factory.afterPropertiesSet();
        factory.start();
        var offline = new AtomicBoolean();
        var failAfterLookup = new AtomicBoolean();
        try {
            // Real Redis reads and writes while online; interrupt the connection at a deterministic boundary.
            var faultFactory = (RedisConnectionFactory) Proxy.newProxyInstance(
                    RedisConnectionFactory.class.getClassLoader(), new Class<?>[]{RedisConnectionFactory.class},
                    (proxy, method, args) -> {
                        if (offline.get() && method.getName().equals("getConnection")) {
                            throw new RedisConnectionFailureException("injected Redis connection failure");
                        }
                        try {
                            return method.invoke(factory, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
            var serializer = new SessionJsonSerializer();
            var template = new RedisTemplate<String, Object>();
            template.setConnectionFactory(faultFactory);
            template.setDefaultSerializer(serializer);
            template.setKeySerializer(new StringRedisSerializer());
            template.setHashKeySerializer(new StringRedisSerializer());
            template.afterPropertiesSet();
            var repo = new RedisIndexedSessionRepository(template);
            repo.setRedisKeyNamespace("test:auth:availability:" + UUID.randomUUID());
            repo.setDefaultSerializer(serializer);
            repo.setFlushMode(RedisSessionConfiguration.class.getAnnotation(EnableRedisIndexedHttpSession.class).flushMode());
            var adapter = new SessionRepository<RedisIndexedSessionRepository.RedisSession>() {
                @Override public RedisIndexedSessionRepository.RedisSession createSession() { return repo.createSession(); }
                @Override public void save(RedisIndexedSessionRepository.RedisSession session) { repo.save(session); }
                @Override public RedisIndexedSessionRepository.RedisSession findById(String id) {
                    var session = repo.findById(id);
                    if (session != null && failAfterLookup.get()) offline.set(true);
                    return session;
                }
                @Override public void deleteById(String id) { repo.deleteById(id); }
            };
            var session = repo.createSession();
            var principal = new SessionPrincipal(123, SessionPrincipal.Realm.MEMBER, null, 1);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                    new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                            principal, null, principal.authorities())));
            session.setLastAccessedTime(Instant.now().minusSeconds(30));
            repo.save(session);
            var id = session.getId();
            var calls = new AtomicInteger();
            try {
                offline.set(true);
                assertUnavailable(request(adapter, id, calls));
                assertEquals(0, calls.get());

                offline.set(false);
                failAfterLookup.set(true);
                assertUnavailable(request(adapter, id, calls));
                assertTrue(offline.get());
                assertEquals(0, calls.get());

                failAfterLookup.set(false);
                offline.set(false);
                var before = repo.findById(id).getLastAccessedTime();
                assertEquals(200, request(adapter, id, calls).getStatus());
                assertEquals(1, calls.get());
                assertTrue(repo.findById(id).getLastAccessedTime().isAfter(before));
            } finally {
                offline.set(false);
                failAfterLookup.set(false);
                repo.deleteById(id);
            }
        } finally {
            factory.destroy();
        }
    }

    private MockHttpServletResponse request(SessionRepository<RedisIndexedSessionRepository.RedisSession> repo,
            String id, AtomicInteger calls) throws Exception {
        var spring = new SessionRepositoryFilter<>(repo);
        spring.setHttpSessionIdResolver(new RealmSessionIdResolver());
        var security = new SecurityContextHolderFilter(new HttpSessionSecurityContextRepository());
        var realm = new SessionRealmFilter(new FilterErrorResponseWriter(JsonMapper.builder().build(), ApiMessageTestSupport.responses()));
        var req = new MockHttpServletRequest("GET", "/v1/categories");
        req.setServletPath("/v1/categories");
        req.setCookies(new Cookie("sessionId", id));
        var res = new MockHttpServletResponse();
        spring.doFilter(req, res, (r, s) -> security.doFilter(r, s, (rr, ss) ->
                realm.doFilter(rr, ss, (rrr, sss) -> {
                    assertEquals("member:123", SecurityContextHolder.getContext().getAuthentication().getName());
                    calls.incrementAndGet();
                })));
        return res;
    }

    private void assertUnavailable(MockHttpServletResponse response) throws Exception {
        assertEquals(503, response.getStatus(), response.getContentAsString());
        assertEquals("E0008", JsonMapper.builder().build().readTree(response.getContentAsString()).get("code").asText());
        assertFalse(response.getContentAsString().contains("injected"));
    }
}
