package com.nexaluvia.api.security;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import com.nexaluvia.api.config.StructuredApiLog;
import com.nexaluvia.api.filter.LoginUserLogFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import com.nexaluvia.api.security.ratelimit.RateLimitBackend;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.exception.ApiErrorResponses;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;

class ApiSecurityConfigTest {

    private static final String TRACE = "0123456789abcdef0123456789abcdef";
    private final JsonMapper mapper = JsonMapper.builder().build();
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private TestRateLimiter rateLimiter;
    private final ListAppender<ILoggingEvent> access = new ListAppender<>();
    private final ListAppender<ILoggingEvent> app = new ListAppender<>();

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        ApiMessageTestSupport.configure(context);
        org.springframework.test.context.support.TestPropertySourceUtils.addInlinedPropertiesToEnvironment(
                context, "nexaluvia.api.max-concurrent-requests=2");
        context.register(WebConfig.class);
        context.refresh();
        rateLimiter = context.getBean(TestRateLimiter.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
                .defaultRequest(get("/").header("X-Client-Ip", "203.0.113.5")).build();
        access.start();
        app.start();
        ((Logger) LoggerFactory.getLogger(StructuredApiLog.ACCESS_LOGGER)).addAppender(access);
        ((Logger) LoggerFactory.getLogger(StructuredApiLog.APP_LOGGER)).addAppender(app);
    }

    @AfterEach
    void close() {
        ((Logger) LoggerFactory.getLogger(StructuredApiLog.ACCESS_LOGGER)).detachAppender(access);
        ((Logger) LoggerFactory.getLogger(StructuredApiLog.APP_LOGGER)).detachAppender(app);
        access.stop();
        app.stop();
        context.close();
    }

    @Test
    void configuredConcurrencyLimitIsSharedByApiAndWebhookChains() throws Exception {
        var slots = context.getBean("apiRequestSlots", java.util.concurrent.Semaphore.class);
        assertEquals(2, slots.availablePermits());
        assertThrows(IllegalArgumentException.class, () -> new ApiSecurityConfig().apiRequestSlots(0));
        assertTrue(slots.tryAcquire(2));
        try {
            var api = mvc.perform(get("/v1/categories")).andReturn();
            assertEquals(503, api.getResponse().getStatus());
            assertEquals("E0008", mapper.readTree(api.getResponse().getContentAsString()).path("code").asString());
            var webhook = mvc.perform(post("/v1/webhooks/payment")).andReturn();
            assertEquals(503, webhook.getResponse().getStatus());
            assertEquals("E0008", mapper.readTree(webhook.getResponse().getContentAsString()).path("code").asString());
            assertEquals(200, mvc.perform(get("/health")).andReturn().getResponse().getStatus());
        } finally {
            slots.release(2);
        }
        assertEquals(200, mvc.perform(get("/v1/categories")).andReturn().getResponse().getStatus());
    }

    @Test
    void publicRouteAllowsAnonymousWithoutSession() throws Exception {
        var result = mvc.perform(get("/v1/categories").header("X-Trace-Id", TRACE)).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        assertEquals("categories", result.getResponse().getContentAsString());
        assertEquals(TRACE, result.getResponse().getHeader("X-Trace-Id"));
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void memberRouteRequiresExistingAuthenticatedSession() throws Exception {
        var result = mvc.perform(get("/v1/members/me")).andReturn();
        assertError(result, 401, "E0002");
        assertNull(result.getRequest().getSession(false));
        assertEquals(200, mvc.perform(get("/v1/members/me").session(session("ROLE_MEMBER")))
                .andReturn().getResponse().getStatus());
    }

    @Test
    void adminUrlRejectsMemberAndMemberUrlRejectsAdmin() throws Exception {
        assertError(mvc.perform(get("/v1/admin/products").session(session("ROLE_MEMBER")))
                .andReturn(), 403, "E0003");
        assertError(mvc.perform(get("/v1/members/me").session(session("ROLE_PRODUCT_MANAGER")))
                .andReturn(), 403, "E0003");
    }

    @Test
    void adminMethodSecurityCanNarrowUrlAuthorization() throws Exception {
        assertEquals(200, mvc.perform(get("/v1/admin/products").session(session("ROLE_PRODUCT_MANAGER")))
                .andReturn().getResponse().getStatus());
        assertError(mvc.perform(get("/v1/admin/products").session(session("ROLE_SUPPORT")))
                .andReturn(), 403, "E0003");
    }

    @Test
    void sharedAuthRouteAcceptsMemberAndAdministrator() throws Exception {
        assertEquals(200, mvc.perform(post("/v1/auth/logout").session(session("ROLE_MEMBER")))
                .andReturn().getResponse().getStatus());
        assertEquals(200, mvc.perform(post("/v1/auth/logout").session(session("ROLE_SYSTEM_ADMIN")))
                .andReturn().getResponse().getStatus());
        assertError(mvc.perform(post("/v1/auth/logout")).andReturn(), 401, "E0002");
    }

    @Test
    void unknownPathIs404BeforeAuthentication() throws Exception {
        assertError(mvc.perform(get("/v1/admin/unknown")).andReturn(), 404, "E0004");
        assertError(mvc.perform(get("/v1/admin/unknown").session(session("ROLE_MEMBER")))
                .andReturn(), 404, "E0004");
    }

    @Test
    void wrongHttpMethodDoesNotBecomeAnAuthorizedRoute() throws Exception {
        assertError(mvc.perform(post("/v1/admin/products")).andReturn(), 404, "E0004");
    }

    @Test
    void webhookDoesNotUseMemberOrAdminSessionAndIsClosedUntilSignatureVerification() throws Exception {
        assertError(mvc.perform(post("/v1/webhooks/payment")).andReturn(), 401, "E0002");
        assertError(mvc.perform(post("/v1/webhooks/payment").session(session("ROLE_SYSTEM_ADMIN")))
                .andReturn(), 401, "E0002");
        assertError(mvc.perform(post("/v1/webhooks/unknown")).andReturn(), 404, "E0004");
    }

    @Test
    void rateLimitRunsBeforeAuthorizationAndPreservesErrorContract() throws Exception {
        rateLimiter.waitSeconds = 19;
        var result = mvc.perform(get("/v1/members/me")).andReturn();
        assertError(result, 429, "E0006");
        assertEquals("19", result.getResponse().getHeader("Retry-After"));
        assertEquals("api:rate-limit:v1:general:ip:203.0.113.5", rateLimiter.lastKey);
        assertEquals(300, rateLimiter.lastCapacity);
        assertEquals(1, access.list.size());
        assertEquals("E0006", logFields(access.list.getFirst()).get("code"));
    }

    @Test
    void healthWebhookAndUnknownRouteDoNotConsumeQuota() throws Exception {
        rateLimiter.waitSeconds = 19;
        assertEquals(200, mvc.perform(get("/health")).andReturn().getResponse().getStatus());
        assertError(mvc.perform(post("/v1/webhooks/payment")).andReturn(), 401, "E0002");
        assertError(mvc.perform(get("/v1/private-path")).andReturn(), 404, "E0004");
        assertNull(rateLimiter.lastKey);
    }

    @Test
    void knownButNotImplementedPublicRouteUsesCommon404() throws Exception {
        assertError(mvc.perform(get("/v1/products")).andReturn(), 404, "E0004");
    }

    @Test
    void accessLogCoversSuccessDenialAndUnknownPathWithoutInputValues() throws Exception {
        MDC.put("apiId", "outer");
        try {
            mvc.perform(get("/v1/categories").queryParam("q", "private-search")
                    .header("X-Trace-Id", TRACE).header("X-Client-Ip", "203.0.113.10")
                    .header("Cookie", "sessionId=private-cookie")).andReturn();
            assertEquals("outer", MDC.get("apiId"));
            mvc.perform(get("/v1/members/me")).andReturn();
            mvc.perform(get("/v1/private-path").header("X-Client-Ip", "private-header")).andReturn();
            assertEquals(3, access.list.size());
            var success = logFields(access.list.getFirst());
            assertEquals("access", success.get("logType"));
            assertEquals("AP0003", success.get("apiId"));
            assertEquals("/v1/categories", success.get("path"));
            assertEquals(TRACE, success.get("traceId"));
            assertEquals(200, success.get("status"));
            assertEquals("203.0.113.10", success.get("clientIp"));
            assertNull(success.get("code"));
            assertFalse(success.toString().contains("private"));
            assertEquals("INFO", success.get("level"));
            var denied = logFields(access.list.get(1));
            assertEquals(401, denied.get("status"));
            assertEquals("E0002", denied.get("code"));
            var unknown = logFields(access.list.get(2));
            assertEquals("E0004", unknown.get("code"));
            assertNull(unknown.get("path"));
            assertNull(unknown.get("clientIp"));
            assertFalse(unknown.toString().contains("private"));
        } finally {
            MDC.remove("apiId");
        }
    }

    @Test
    void serverErrorAndAccessLogShareTraceAndDoNotExposeExceptionOrPathValues() throws Exception {
        var result = mvc.perform(get("/v1/products/private-id").header("X-Trace-Id", TRACE))
                .andReturn();
        assertError(result, 500, "E0007");
        assertEquals(1, access.list.size());
        assertEquals(1, app.list.size());
        var a = logFields(access.list.getFirst());
        var e = logFields(app.list.getFirst());
        assertEquals("/v1/products/{id}", a.get("path"));
        assertEquals("E0007", a.get("code"));
        assertEquals("app", e.get("logType"));
        assertEquals("ERROR", e.get("level"));
        assertEquals("AP0002", e.get("apiId"));
        assertEquals(TRACE, e.get("traceId"));
        assertEquals("E0007", e.get("code"));
        assertEquals(IllegalStateException.class.getName(), ((Map<?, ?>) e.get("error")).get("type"));
        assertFalse(a.toString().contains("private-id"));
        assertFalse(e.toString().contains("private-exception"));
        assertNull(MDC.get("apiId"));
    }

    @Test
    void healthHasTraceButNoAccessLog() throws Exception {
        var response = mvc.perform(get("/health")).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertNotNull(response.getHeader("X-Trace-Id"));
        assertTrue(access.list.isEmpty());
    }

    @Test
    void typedIdentityIsLoggedButArbitraryPrincipalIsNot() throws Exception {
        var session = session("ROLE_MEMBER");
        var auth = UsernamePasswordAuthenticationToken.authenticated(
                new Identity(12345, false), null, AuthorityUtils.createAuthorityList("ROLE_MEMBER"));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(auth));
        mvc.perform(get("/v1/members/me").session(session)).andReturn();
        mvc.perform(get("/v1/members/me").session(session("ROLE_MEMBER"))).andReturn();
        assertEquals("member:12345",
                access.list.get(0).getKeyValuePairs().stream()
                        .filter(pair -> "user".equals(pair.key))
                        .findFirst()
                        .orElseThrow()
                        .value);
        assertNull(logFields(access.list.get(1)).get("user"));
        assertNull(MDC.get("user"));
    }

    record Identity(long logUserId, boolean administrator) implements LoginUserLogFilter.LogIdentity {}

    private MockHttpSession session(String authority) {
        var session = new MockHttpSession(context.getServletContext());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "test-user", null, AuthorityUtils.createAuthorityList(authority));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(authentication));
        return session;
    }

    private void assertError(MvcResult result, int status, String code) throws Exception {
        var response = result.getResponse();
        assertEquals(status, response.getStatus(), response.getContentAsString());
        var json = mapper.readTree(response.getContentAsString());
        assertEquals(code, json.get("code").asString());
        assertEquals(response.getHeader("X-Trace-Id"), json.get("traceId").asString());
        assertTrue(json.get("traceId").asString().matches("[a-z0-9]{32}"));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertTrue(json.get("fields").isEmpty());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(ApiSecurityConfig.class)
    static class WebConfig {
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean ApiInputExceptionHandler apiInputExceptionHandler(ApiErrorResponses responses) {
            return new ApiInputExceptionHandler(responses);
        }
        @Bean @Primary TestRateLimiter testRateLimiter() { return new TestRateLimiter(); }
        @Bean FixtureController fixtureController() { return new FixtureController(); }
    }

    static class TestRateLimiter implements RateLimitBackend {
        long waitSeconds;
        String lastKey;
        int lastCapacity;

        @Override public long retryAfterSeconds(String key, int capacity) {
            lastKey = key;
            lastCapacity = capacity;
            return waitSeconds;
        }
    }

    @RestController
    public static class FixtureController {
        @GetMapping("/v1/categories") public String categories() { return "categories"; }
        @GetMapping("/health") public String health() { return "ok"; }
        @GetMapping("/v1/products/{id}") public String error() {
            throw new IllegalStateException("private-exception");
        }
        @GetMapping("/v1/members/me") public String member() { return "member"; }
        @GetMapping("/v1/admin/products")
        @PreAuthorize("hasAuthority('ROLE_PRODUCT_MANAGER')")
        public String adminProducts() { return "products"; }
        @PostMapping("/v1/auth/logout") public String logout() { return "logout fixture"; }
        @PostMapping("/v1/webhooks/payment") public String webhook() { return "must not be reached"; }
    }

    private static Map<String, Object> logFields(ILoggingEvent event) {

        Map<String, Object> fields = new LinkedHashMap<>();

        fields.put("level", event.getLevel().toString());
        fields.put("message", event.getFormattedMessage());
        fields.put("loggerName", event.getLoggerName());

        fields.putAll(event.getMDCPropertyMap());

        if (event.getKeyValuePairs() != null) {
            event.getKeyValuePairs().forEach(
                    pair -> fields.put(pair.key, pair.value));
        }

        return fields;
    }
}
