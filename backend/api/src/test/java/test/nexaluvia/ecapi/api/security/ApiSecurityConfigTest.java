package test.nexaluvia.ecapi.api.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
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
import test.nexaluvia.ecapi.api.exception.ApiInputExceptionHandler;
import tools.jackson.databind.json.JsonMapper;

class ApiSecurityConfigTest {

    private static final String TRACE = "0123456789abcdef0123456789abcdef";
    private final JsonMapper mapper = JsonMapper.builder().build();
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(WebConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void close() {
        context.close();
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
        assertError(result, 401, "E-0002");
        assertNull(result.getRequest().getSession(false));
        assertEquals(200, mvc.perform(get("/v1/members/me").session(session("ROLE_MEMBER")))
                .andReturn().getResponse().getStatus());
    }

    @Test
    void adminUrlRejectsMemberAndMemberUrlRejectsAdmin() throws Exception {
        assertError(mvc.perform(get("/v1/admin/products").session(session("ROLE_MEMBER")))
                .andReturn(), 403, "E-0003");
        assertError(mvc.perform(get("/v1/members/me").session(session("ROLE_PRODUCT_MANAGER")))
                .andReturn(), 403, "E-0003");
    }

    @Test
    void adminMethodSecurityCanNarrowUrlAuthorization() throws Exception {
        assertEquals(200, mvc.perform(get("/v1/admin/products").session(session("ROLE_PRODUCT_MANAGER")))
                .andReturn().getResponse().getStatus());
        assertError(mvc.perform(get("/v1/admin/products").session(session("ROLE_SUPPORT")))
                .andReturn(), 403, "E-0003");
    }

    @Test
    void sharedAuthRouteAcceptsMemberAndAdministrator() throws Exception {
        assertEquals(200, mvc.perform(post("/v1/auth/logout").session(session("ROLE_MEMBER")))
                .andReturn().getResponse().getStatus());
        assertEquals(200, mvc.perform(post("/v1/auth/logout").session(session("ROLE_SYSTEM_ADMIN")))
                .andReturn().getResponse().getStatus());
        assertError(mvc.perform(post("/v1/auth/logout")).andReturn(), 401, "E-0002");
    }

    @Test
    void unknownPathIs404BeforeAuthentication() throws Exception {
        assertError(mvc.perform(get("/v1/admin/unknown")).andReturn(), 404, "E-0004");
        assertError(mvc.perform(get("/v1/admin/unknown").session(session("ROLE_MEMBER")))
                .andReturn(), 404, "E-0004");
    }

    @Test
    void wrongHttpMethodDoesNotBecomeAnAuthorizedRoute() throws Exception {
        assertError(mvc.perform(post("/v1/admin/products")).andReturn(), 404, "E-0004");
    }

    @Test
    void webhookDoesNotUseMemberOrAdminSessionAndIsClosedUntilSignatureVerification() throws Exception {
        assertError(mvc.perform(post("/v1/webhooks/payment")).andReturn(), 401, "E-0002");
        assertError(mvc.perform(post("/v1/webhooks/payment").session(session("ROLE_SYSTEM_ADMIN")))
                .andReturn(), 401, "E-0002");
        assertError(mvc.perform(post("/v1/webhooks/unknown")).andReturn(), 404, "E-0004");
    }

    @Test
    void knownButNotImplementedPublicRouteUsesCommon404() throws Exception {
        assertError(mvc.perform(get("/v1/products")).andReturn(), 404, "E-0004");
    }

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
        assertEquals(code, json.get("code").asText());
        assertEquals(response.getHeader("X-Trace-Id"), json.get("traceId").asText());
        assertTrue(json.get("traceId").asText().matches("[a-z0-9]{32}"));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertTrue(json.get("fields").isEmpty());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(ApiSecurityConfig.class)
    static class WebConfig {
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean ApiInputExceptionHandler apiInputExceptionHandler() { return new ApiInputExceptionHandler(); }
        @Bean FixtureController fixtureController() { return new FixtureController(); }
    }

    @RestController
    public static class FixtureController {
        @GetMapping("/v1/categories") public String categories() { return "categories"; }
        @GetMapping("/v1/members/me") public String member() { return "member"; }
        @GetMapping("/v1/admin/products")
        @PreAuthorize("hasAuthority('ROLE_PRODUCT_MANAGER')")
        public String adminProducts() { return "products"; }
        @PostMapping("/v1/auth/logout") public String logout() { return "logout fixture"; }
        @PostMapping("/v1/webhooks/payment") public String webhook() { return "must not be reached"; }
    }
}
