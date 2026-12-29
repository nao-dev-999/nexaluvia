package com.nexaluvia.api.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.data.redis.serializer.SerializationException;
import static org.junit.jupiter.api.Assertions.*;
import static com.nexaluvia.api.security.SessionPrincipal.Realm.*;

class SessionComponentsTest {
    @Test void cookiesAreIsolated() {
        var resolver = new RealmSessionIdResolver();
        var request = new MockHttpServletRequest("GET", "/v1/admin/products");
        request.setCookies(new Cookie("sessionId", "member-id"), new Cookie("adminSessionId", "admin-id"));
        assertEquals(java.util.List.of("admin-id"), resolver.resolveSessionIds(request));
        var response = new MockHttpServletResponse();
        resolver.setSessionId(request, response, "new-id");
        String header = response.getHeader("Set-Cookie");
        assertTrue(header.startsWith("adminSessionId=new-id"));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("SameSite=Strict"));
        request.setCookies(new Cookie("sessionId", "member-id"));
        assertTrue(resolver.resolveSessionIds(request).isEmpty());
    }

    @Test void sharedAuthRejectsAmbiguousCookies() {
        var request = new MockHttpServletRequest("POST", "/v1/auth/logout");
        request.setCookies(new Cookie("sessionId", "member-id"), new Cookie("adminSessionId", "admin-id"));
        assertTrue(new RealmSessionIdResolver().resolveSessionIds(request).isEmpty());
    }

    @Test void jsonRoundTripAndAllowlist() {
        var serializer = new SessionJsonSerializer();
        var principal = new SessionPrincipal(123L, ADMIN, "10", 123L);
        var context = new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.authorities()));
        var stored = (SecurityContext) serializer.deserialize(serializer.serialize(context));
        assertEquals(principal, stored.getAuthentication().getPrincipal());
        assertNull(stored.getAuthentication().getCredentials());
        assertEquals(123L, serializer.deserialize(serializer.serialize(123L)));
        assertEquals(1800, serializer.deserialize(serializer.serialize(1800)));
        assertEquals(java.util.Map.of("creationTime", 123L),
                serializer.deserialize(serializer.serialize(java.util.Map.of("creationTime", 123L))));
        assertThrows(SerializationException.class, () -> serializer.serialize(new Object()));
        assertThrows(SerializationException.class, () -> serializer.serialize(java.util.Map.of("x", new Object())));
    }
}
