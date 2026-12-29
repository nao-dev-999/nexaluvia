package com.nexaluvia.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.HttpSessionIdResolver;
import com.nexaluvia.api.security.SessionPrincipal.Realm;

/** Distinct cookies for the two BFF sites. Never fall back to a cookie from the other realm. */
public final class RealmSessionIdResolver implements HttpSessionIdResolver {
    private static final String LOGIN_REALM = RealmSessionIdResolver.class.getName() + ".loginRealm";
    private final CookieHttpSessionIdResolver member = resolver("sessionId", "Lax");
    private final CookieHttpSessionIdResolver admin = resolver("adminSessionId", "Strict");

    private static CookieHttpSessionIdResolver resolver(String name, String sameSite) {
        var serializer = new DefaultCookieSerializer();
        serializer.setCookieName(name);
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(true);
        serializer.setUseBase64Encoding(false);
        serializer.setSameSite(sameSite);
        var result = new CookieHttpSessionIdResolver();
        result.setCookieSerializer(serializer);
        return result;
    }

    /** Only call after validated AP0023 authentication, including the trusted admin BFF check. */
    public static void selectForLogin(HttpServletRequest request, Realm realm) {
        request.setAttribute(LOGIN_REALM, java.util.Objects.requireNonNull(realm));
    }

    private static String path(HttpServletRequest request) {
        var path = request.getServletPath();
        return path.isEmpty() ? request.getRequestURI().substring(request.getContextPath().length()) : path;
    }

    public Realm realm(HttpServletRequest request) {
        String path = path(request);
        if (path.equals("/v1/webhooks") || path.startsWith("/v1/webhooks/") || path.equals("/health")) return null;
        if (path.equals("/v1/admin") || path.startsWith("/v1/admin/")) return Realm.ADMIN;
        if (path.equals("/v1/auth/login") && request.getAttribute(LOGIN_REALM) instanceof Realm selected) return selected;
        if (List.of("/v1/categories", "/v1/auth/logout", "/v1/auth/refresh", "/v1/auth/login").contains(path)) {
            var admins = admin.resolveSessionIds(request);
            var members = member.resolveSessionIds(request);
            // AP0003 explicitly prefers the administrator cookie. Shared auth routes must not
            // accidentally choose a realm when both BFF cookies are forwarded.
            if (path.equals("/v1/categories") && !admins.isEmpty()) return Realm.ADMIN;
            if (!admins.isEmpty() && !members.isEmpty()) return null;
            if (!admins.isEmpty()) return Realm.ADMIN;
        }
        return Realm.MEMBER;
    }

    private CookieHttpSessionIdResolver resolver(Realm realm) {
        return realm == Realm.ADMIN ? admin : member;
    }

    @Override
    public List<String> resolveSessionIds(HttpServletRequest request) {
        Realm realm = realm(request);
        if (realm == null) return List.of();
        var ids = resolver(realm).resolveSessionIds(request);
        return ids.size() == 1 && ids.getFirst().matches("[A-Za-z0-9_-]{1,64}") ? ids : List.of();
    }

    @Override
    public void setSessionId(HttpServletRequest request, HttpServletResponse response, String id) {
        Realm realm = realm(request);
        if (realm == null) throw new IllegalStateException("Session realm unavailable");
        resolver(realm).setSessionId(request, response, id);
    }

    @Override
    public void expireSession(HttpServletRequest request, HttpServletResponse response) {
        Realm realm = realm(request);
        if (realm != null) resolver(realm).expireSession(request, response);
    }
}
