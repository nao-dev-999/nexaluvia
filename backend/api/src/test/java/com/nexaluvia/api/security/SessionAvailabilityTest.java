package com.nexaluvia.api.security;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.exception.ApiErrorResponses;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import com.nexaluvia.api.security.ratelimit.RateLimitBackend;
import jakarta.servlet.http.Cookie;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;
import org.springframework.session.web.http.SessionRepositoryFilter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

class SessionAvailabilityTest {
    private static final String TRACE = "0123456789abcdef0123456789abcdef";
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final FakeSessions sessions = new FakeSessions();
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private FixtureController controller;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        ApiMessageTestSupport.configure(context);
        context.register(WebConfig.class);
        context.refresh();
        controller = context.getBean(FixtureController.class);
        var sessionFilter = new SessionRepositoryFilter<>(sessions);
        sessionFilter.setHttpSessionIdResolver(new RealmSessionIdResolver());
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(sessionFilter).apply(springSecurity())
                .defaultRequest(get("/").header("X-Client-Ip", "203.0.113.5").header("X-Trace-Id", TRACE))
                .build();
    }

    @AfterEach void close() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    void memberCookieAndRedisFailureRejectEvenPublicCategoryApi() throws Exception {
        sessions.offline = true;
        var result = mvc.perform(get("/v1/categories").cookie(new Cookie("sessionId", "member1"))).andReturn();
        assertUnavailable(result);
        assertEquals(1, sessions.lookups);
        assertEquals(0, controller.calls.get());
        assertEquals(0, sessions.saves);
        assertNull(result.getResponse().getHeader("Set-Cookie"));
    }

    @Test
    void administratorCookieFailureDoesNotFallBackToMemberOrAnonymous() throws Exception {
        sessions.offline = true;
        assertUnavailable(mvc.perform(get("/v1/categories").cookie(new Cookie("sessionId", "member1"),
                new Cookie("adminSessionId", "admin1"))).andReturn());
        assertEquals("admin1", sessions.lastLookup);
        assertEquals(1, sessions.lookups);
        assertEquals(0, controller.calls.get());
    }

    @Test
    void protectedMemberAndAdminRoutesReturn503RatherThan401OnLookupFailure() throws Exception {
        sessions.offline = true;
        assertUnavailable(mvc.perform(get("/v1/members/me").cookie(new Cookie("sessionId", "member1"))).andReturn());
        assertUnavailable(mvc.perform(get("/v1/admin/products")
                .cookie(new Cookie("adminSessionId", "admin1"))).andReturn());
        assertEquals(2, sessions.lookups);
        assertEquals(0, controller.calls.get());
    }

    @Test
    void noSelectedCookieDoesNotTouchRedisAndPreservesGuestAndAuthorizationRules() throws Exception {
        sessions.offline = true;
        var guest = mvc.perform(get("/v1/categories").cookie(new Cookie("cartId", "cart1"))).andReturn();
        assertEquals(200, guest.getResponse().getStatus());
        assertEquals("guest", guest.getResponse().getContentAsString());
        assertEquals(401, mvc.perform(get("/v1/members/me")).andReturn().getResponse().getStatus());
        assertEquals(401, mvc.perform(get("/v1/admin/products").cookie(new Cookie("sessionId", "member1")))
                .andReturn().getResponse().getStatus());
        assertEquals(0, sessions.lookups);
        assertEquals(0, sessions.saves);
    }

    @Test
    void expiredSessionWithHealthyRedisIsNotAnOutage() throws Exception {
        assertEquals("guest", mvc.perform(get("/v1/categories").cookie(new Cookie("sessionId", "expired")))
                .andReturn().getResponse().getContentAsString());
        assertEquals(401, mvc.perform(get("/v1/members/me").cookie(new Cookie("sessionId", "expired")))
                .andReturn().getResponse().getStatus());
        assertEquals(2, sessions.lookups);
        assertEquals(0, sessions.saves);
    }

    @Test
    void validSessionsAndWrongRealmHaveExistingSecurityBehavior() throws Exception {
        sessions.add("member1", new SessionPrincipal(9, SessionPrincipal.Realm.MEMBER, null, 1));
        sessions.add("admin1", new SessionPrincipal(9, SessionPrincipal.Realm.ADMIN, "10", 1));
        assertEquals("member:9", mvc.perform(get("/v1/categories").cookie(new Cookie("sessionId", "member1")))
                .andReturn().getResponse().getContentAsString());
        assertEquals("admin:9", mvc.perform(get("/v1/categories").cookie(new Cookie("sessionId", "member1"),
                new Cookie("adminSessionId", "admin1"))).andReturn().getResponse().getContentAsString());
        assertEquals(401, mvc.perform(get("/v1/categories").cookie(new Cookie("sessionId", "admin1")))
                .andReturn().getResponse().getStatus());
    }

    @Test
    void healthWebhookAndUnknownRouteDoNotLookUpSessions() throws Exception {
        sessions.offline = true;
        var cookie = new Cookie("sessionId", "member1");
        assertEquals(200, mvc.perform(get("/health").cookie(cookie)).andReturn().getResponse().getStatus());
        assertEquals(401, mvc.perform(post("/v1/webhooks/payment").cookie(cookie)).andReturn().getResponse().getStatus());
        assertEquals(404, mvc.perform(get("/unknown").cookie(cookie)).andReturn().getResponse().getStatus());
        assertEquals(0, sessions.lookups);
    }

    @Test
    void noCookieDeferredContextFailureIsNotRetriedByDownstream() throws Exception {
        var resolutions = new AtomicInteger();
        SecurityContextHolder.setDeferredContext(() -> {
            resolutions.incrementAndGet();
            throw new RedisConnectionFailureException("offline");
        });
        var request = new MockHttpServletRequest("GET", "/v1/categories");
        var response = new MockHttpServletResponse();
        new SessionRealmFilter(new FilterErrorResponseWriter(mapper, ApiMessageTestSupport.responses())).doFilter(request, response, (req, res) ->
                assertNull(SecurityContextHolder.getContext().getAuthentication()));
        assertEquals(1, resolutions.get());
        assertEquals(200, response.getStatus());
    }

    private void assertUnavailable(MvcResult result) throws Exception {
        var response = result.getResponse();
        assertEquals(503, response.getStatus(), response.getContentAsString());
        var json = mapper.readTree(response.getContentAsString());
        assertEquals("E0008", json.get("code").asText());
        assertEquals(TRACE, json.get("traceId").asText());
        assertEquals(TRACE, response.getHeader("X-Trace-Id"));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertTrue(json.get("fields").isEmpty());
        assertFalse(response.getContentAsString().contains("offline"));
    }

    private static final class FakeSessions implements SessionRepository<MapSession> {
        private final Map<String, MapSession> entries = new HashMap<>();
        boolean offline;
        int lookups;
        int saves;
        String lastLookup;

        void add(String id, SessionPrincipal principal) {
            var session = new MapSession(id);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                    new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                            principal, null, principal.authorities())));
            entries.put(id, session);
        }

        @Override public MapSession createSession() { throw new AssertionError("No new session expected"); }
        @Override public void save(MapSession session) { saves++; entries.put(session.getId(), session); }
        @Override public MapSession findById(String id) {
            lookups++;
            lastLookup = id;
            if (offline) throw new RedisConnectionFailureException("offline");
            return entries.get(id);
        }
        @Override public void deleteById(String id) { entries.remove(id); }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(ApiSecurityConfig.class)
    static class WebConfig {
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean ApiInputExceptionHandler apiInputExceptionHandler(ApiErrorResponses responses) {
            return new ApiInputExceptionHandler(responses);
        }
        @Bean @Primary RateLimitBackend fakeLimiter() { return (key, capacity) -> 0; }
        @Bean FixtureController fixtureController() { return new FixtureController(); }
    }

    @RestController
    public static class FixtureController {
        final AtomicInteger calls = new AtomicInteger();

        @GetMapping({"/v1/categories", "/v1/members/me", "/v1/admin/products"})
        public String identity(Authentication auth) {
            calls.incrementAndGet();
            return auth == null ? "guest" : auth.getName();
        }

        @GetMapping("/health") public String health() { return "ok"; }
    }
}
