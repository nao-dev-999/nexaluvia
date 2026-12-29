package com.nexaluvia.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import com.nexaluvia.api.exception.ApiErrorCode;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;

/** A session ID copied into the other realm's cookie must not authenticate. */
final class SessionRealmFilter extends OncePerRequestFilter {
    private final RealmSessionIdResolver resolver = new RealmSessionIdResolver();
    private final FilterErrorResponseWriter errors;
    SessionRealmFilter(FilterErrorResponseWriter errors) { this.errors = errors; }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SessionPrincipal principal
                && resolver.realm(request) != principal.realm()) {
            SecurityContextHolder.clearContext();
            errors.write(request, response, ApiErrorCode.UNAUTHENTICATED);
            return;
        }
        chain.doFilter(request, response);
    }
}
