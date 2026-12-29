package test.nexaluvia.ecapi.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import test.nexaluvia.ecapi.api.security.ApiSecurityRoutes.Access;

class ApiSecurityRoutesTest {

    @Test
    void currentContractsAndHealthHaveUniqueMethodsAndPaths() {
        var routes = ApiSecurityRoutes.all();
        assertEquals(60, routes.size());
        var keys = new HashSet<String>();
        for (var route : routes) {
            assertTrue(keys.add(route.method() + " " + route.path()));
        }
    }

    @Test
    void systemApiIdsHaveFourDigitsAndAreUnique() {
        var ids = new HashSet<String>();
        for (var route : ApiSecurityRoutes.all()) {
            if ("HEALTH".equals(route.apiId())) continue;
            assertTrue(route.apiId().matches("AP[0-9]{4}"), route.apiId());
            assertTrue(ids.add(route.apiId()), route.apiId());
        }
        assertEquals(59, ids.size());
    }

    @Test
    void categoryIsPublicButCategoryMutationIsAdministrative() {
        var get = new MockHttpServletRequest("GET", "/v1/categories");
        var post = new MockHttpServletRequest("POST", "/v1/admin/categories");
        assertTrue(matches(Access.PUBLIC, get));
        assertFalse(matches(Access.MEMBER, post));
        assertTrue(matches(Access.ADMIN, post));
    }

    @Test
    void memberDataAndWebhookAreSeparate() {
        assertTrue(matches(Access.MEMBER,
                new MockHttpServletRequest("GET", "/v1/members/me")));
        assertTrue(matches(Access.WEBHOOK,
                new MockHttpServletRequest("POST", "/v1/webhooks/payment")));
        assertFalse(matches(Access.PUBLIC,
                new MockHttpServletRequest("POST", "/v1/webhooks/payment")));
    }

    @Test
    void absentAndRetiredRoutesAreNotAllowed() {
        var retired = new MockHttpServletRequest("POST", "/v1/admin/products");
        var unknown = new MockHttpServletRequest("GET", "/v1/not-defined");
        assertFalse(ApiSecurityRoutes.all().stream().anyMatch(route -> route.matcher().matches(retired)));
        assertFalse(ApiSecurityRoutes.all().stream().anyMatch(route -> route.matcher().matches(unknown)));
    }

    private boolean matches(Access access, MockHttpServletRequest request) {
        return java.util.Arrays.stream(ApiSecurityRoutes.matchers(access))
                .anyMatch(matcher -> matcher.matches(request));
    }
}
