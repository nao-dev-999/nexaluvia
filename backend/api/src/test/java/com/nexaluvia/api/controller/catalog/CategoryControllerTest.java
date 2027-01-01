package com.nexaluvia.api.controller.catalog;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.nexaluvia.api.contract.OpenApiContractAssertions;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.security.ApiSecurityConfig;
import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.security.SessionPrincipal.Realm;
import com.nexaluvia.api.service.catalog.CategoryReadService;
import com.nexaluvia.api.service.catalog.CategoryView;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessResourceFailureException;
import com.nexaluvia.api.security.ratelimit.RateLimitBackend;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

class CategoryControllerTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private StubService service;
    private OpenApiContractAssertions contract;

    @BeforeEach
    void setUp() throws Exception {
        contract = new OpenApiContractAssertions();
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().setActiveProfiles("database");
        ApiMessageTestSupport.configure(context);
        context.register(WebConfig.class);
        context.refresh();
        service = context.getBean(StubService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void close() { context.close(); }

    @Test
    void anonymousGetsExactJsonContractWithNullParentAndNoStore() throws Exception {
        var result = mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        contract.assertResponse("AP0003", result);
        assertEquals("no-store", result.getResponse().getHeader("Cache-Control"));
        assertNotNull(result.getResponse().getHeader("X-Trace-Id"));
        assertEquals(mapper.readTree("""
                {"items":[{"categoryId":1,"parentId":null,"name":"衣類","sortNo":1,"isActive":true,"version":3}]}
                """), mapper.readTree(result.getResponse().getContentAsString()));
        assertFalse(service.administrator);
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void validMemberAndUnrecognizedAdminCookieDoNotExposeAdminData() throws Exception {
        var member = new SessionPrincipal(1L, Realm.MEMBER, null, 1L);
        assertEquals(200, mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")
                .session(session(member)).cookie(new Cookie("sessionId", "member1")))
                .andReturn().getResponse().getStatus());
        assertFalse(service.administrator);
        assertEquals(200, mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")
                .cookie(new Cookie("adminSessionId", "expired"))).andReturn().getResponse().getStatus());
        assertFalse(service.administrator);
    }

    @Test
    void allAuthenticatedAdminRolesCanReadInactiveCategories() throws Exception {
        for (String role : List.of("10", "20", "30", "40")) {
            var principal = new SessionPrincipal(1L, Realm.ADMIN, role, 1L);
            var result = mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")
                    .session(session(principal)).cookie(new Cookie("adminSessionId", "admin1"),
                            new Cookie("sessionId", "member1"))).andReturn();
            assertEquals(200, result.getResponse().getStatus());
            contract.assertResponse("AP0003", result);
            assertTrue(service.administrator);
            assertFalse(mapper.readTree(result.getResponse().getContentAsString())
                    .get("items").get(1).get("isActive").asBoolean());
        }
    }

    @Test
    void emptyResultHasItemsArray() throws Exception {
        service.empty = true;
        var result = mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        contract.assertResponse("AP0003", result);
        assertEquals(mapper.readTree("{\"items\":[]}"), mapper.readTree(result.getResponse().getContentAsString()));
    }

    @Test
    void missingInvalidAndAmbiguousClientIpAreInternalErrors() throws Exception {
        for (var request : List.of(get("/v1/categories"),
                get("/v1/categories").header("X-Client-Ip", "not-an-ip"),
                get("/v1/categories").header("X-Client-Ip", "203.0.113.5", "203.0.113.6"))) {
            var result = mvc.perform(request).andReturn();
            assertEquals(500, result.getResponse().getStatus());
            contract.assertResponse("AP0003", result);
            assertEquals("E0007", mapper.readTree(result.getResponse().getContentAsString()).get("code").asString());
        }
        assertEquals(0, service.calls);
    }

    @Test
    void rateLimitedResponseMatchesContract() throws Exception {
        service.retrySeconds = 5;
        var result = mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")).andReturn();
        assertEquals(429, result.getResponse().getStatus());
        assertEquals("5", result.getResponse().getHeader("Retry-After"));
        assertEquals("E0006", mapper.readTree(result.getResponse().getContentAsString()).get("code").asString());
        contract.assertResponse("AP0003", result);
        assertEquals(0, service.calls);
    }

    @Test
    void databaseUnavailableResponseMatchesContract() throws Exception {
        service.unavailable = true;
        var result = mvc.perform(get("/v1/categories").header("X-Client-Ip", "203.0.113.5")).andReturn();
        assertEquals(503, result.getResponse().getStatus());
        assertEquals("E0008", mapper.readTree(result.getResponse().getContentAsString()).get("code").asString());
        contract.assertResponse("AP0003", result);
    }

    private MockHttpSession session(SessionPrincipal principal) {
        var session = new MockHttpSession(context.getServletContext());
        var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(auth));
        return session;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({ApiSecurityConfig.class, ApiInputExceptionHandler.class, CategoryController.class})
    static class WebConfig {
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean @Primary RateLimitBackend testRateLimiter(StubService service) { return (key, capacity) -> service.retrySeconds; }
        @Bean StubService categoryReadService() { return new StubService(); }
    }

    private static final class StubService extends CategoryReadService {
        boolean administrator;
        boolean empty;
        boolean unavailable;
        long retrySeconds;
        int calls;

        StubService() { super(null, null); }

        @Override public List<CategoryView> findCategories(boolean admin) {
            calls++;
            administrator = admin;
            if (unavailable) throw new DataAccessResourceFailureException("test database unavailable");
            if (empty) return List.of();
            var active = new CategoryView(1L, null, "衣類", 1, true, 3);
            return admin ? List.of(active, new CategoryView(2L, 1L, "非公開", 2, false, 4))
                    : List.of(active);
        }
    }
}
