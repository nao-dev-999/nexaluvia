package com.nexaluvia.api.filter;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.security.SessionPrincipal.Realm;
import com.nexaluvia.api.security.ratelimit.RateLimitUnavailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

class RateLimitFilterTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final List<String> keys = new ArrayList<>();
    private final List<Integer> capacities = new ArrayList<>();
    private final AtomicInteger downstream = new AtomicInteger();
    private long wait;
    private boolean offline;
    private boolean defect;
    private final RateLimitFilter filter = new RateLimitFilter((key, capacity) -> {
        keys.add(key);
        capacities.add(capacity);
        if (defect) throw new IllegalStateException("unexpected");
        if (offline) throw new RateLimitUnavailableException(new IllegalStateException("offline"));
        return wait;
    }, new FilterErrorResponseWriter(mapper, ApiMessageTestSupport.responses()));

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test
    void anonymousQuotaIsSharedAcrossRoutesAndEquivalentIpv6Spellings() throws Exception {
        request("GET", "/v1/categories", "2001:db8::1");
        request("GET", "/v1/products", "2001:0db8:0:0:0:0:0:1");
        assertEquals(keys.getFirst(), keys.getLast());
        assertEquals(List.of(300, 300), capacities);
        assertEquals(2, downstream.get());
    }

    @Test
    void verifiedMembersAndAdminsHaveDistinctQuotasIndependentOfIpAndApi() throws Exception {
        signIn(new SessionPrincipal(9, Realm.MEMBER, null, 1));
        request("GET", "/v1/categories", "203.0.113.2");
        request("GET", "/v1/members/me", "203.0.113.3");
        signIn(new SessionPrincipal(9, Realm.ADMIN, "10", 1));
        request("GET", "/v1/admin/products", "203.0.113.2");
        assertEquals(List.of("api:rate-limit:v1:general:member:9", "api:rate-limit:v1:general:member:9",
                "api:rate-limit:v1:general:admin:9"), keys);
    }

    @Test
    void loginUsesSeparateTenRequestIpQuotaEvenWithAuthenticatedSession() throws Exception {
        signIn(new SessionPrincipal(9, Realm.ADMIN, "10", 1));
        request("POST", "/v1/auth/login", "203.0.113.4");
        request("GET", "/v1/categories", "203.0.113.4");
        assertEquals(List.of(10, 300), capacities);
        assertEquals(List.of("api:rate-limit:v1:login:ip:203.0.113.4",
                "api:rate-limit:v1:general:admin:9"), keys);
    }

    @Test
    void invalidMissingOrDuplicateIpIsAnInternalErrorBeforeBackend() throws Exception {
        for (String[] values : List.of(new String[]{}, new String[]{"not-ip"},
                new String[]{"203.0.113.1", "203.0.113.2"}, new String[]{"203.0.113.256"})) {
            var response = request("GET", "/v1/categories", values);
            assertEquals(500, response.getStatus());
            assertEquals("E0007", mapper.readTree(response.getContentAsString()).get("code").asText());
        }
        assertTrue(keys.isEmpty());
        assertEquals(0, downstream.get());
    }

    @Test
    void rateLimitedResponseHas429RetryAfterNoStoreAndTraceId() throws Exception {
        wait = 27;
        var response = request("GET", "/v1/categories", "203.0.113.5");
        assertEquals(429, response.getStatus());
        assertEquals("27", response.getHeader("Retry-After"));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        var json = mapper.readTree(response.getContentAsString());
        assertEquals("E0006", json.get("code").asText());
        assertEquals(response.getHeader("X-Trace-Id"), json.get("traceId").asText());
        assertEquals(0, downstream.get());
    }

    @Test
    void redisFailureContinuesWithoutRetryAfter() throws Exception {
        offline = true;
        var response = request("GET", "/v1/categories", "203.0.113.5");
        assertEquals(200, response.getStatus());
        assertNull(response.getHeader("Retry-After"));
        assertEquals(1, downstream.get());
    }

    @Test
    void unexpectedBackendDefectDoesNotFailOpen() throws Exception {
        defect = true;
        var response = request("GET", "/v1/categories", "203.0.113.5");
        assertEquals(500, response.getStatus());
        assertEquals("E0007", mapper.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(0, downstream.get());
    }

    @Test
    void healthWebhookAndUnknownRouteDoNotUseBackend() throws Exception {
        request("GET", "/health");
        request("POST", "/v1/webhooks/payment");
        request("GET", "/unknown");
        assertTrue(keys.isEmpty());
        assertEquals(3, downstream.get());
    }

    private MockHttpServletResponse request(String method, String path, String... ips) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        for (String ip : ips) request.addHeader("X-Client-Ip", ip);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> downstream.incrementAndGet());
        return response;
    }

    private static void signIn(SessionPrincipal principal) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities()));
    }
}
