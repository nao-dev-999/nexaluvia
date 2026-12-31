package com.nexaluvia.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.nexaluvia.api.config.StructuredApiLog;
import com.nexaluvia.core.component.ApplicationWarningLog;
import com.nexaluvia.core.component.ApplicationWarningLog.ContinuedFailure;
import org.springframework.web.filter.OncePerRequestFilter;
import com.nexaluvia.api.exception.ApiErrorCode;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;

/** Resolve the lazy session before authorization, without treating a Redis outage as a guest login. */
final class SessionRealmFilter extends OncePerRequestFilter {
    private final RealmSessionIdResolver resolver = new RealmSessionIdResolver();
    private final FilterErrorResponseWriter errors;
    SessionRealmFilter(FilterErrorResponseWriter errors) { this.errors = errors; }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        Authentication auth;
        try {
            // HttpSessionSecurityContextRepository loads the Spring Session lazily here.
            // With immediate flushing, failure to extend its expiration is also detected here.
            auth = SecurityContextHolder.getContext().getAuthentication();
        } catch (DataAccessException failure) {
            SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
            if (!resolver.resolveSessionIds(request).isEmpty()) {
                StructuredApiLog.serverError(getClass().getSimpleName(), ApiErrorCode.UNAVAILABLE.code(), failure);
                errors.write(request, response, ApiErrorCode.UNAVAILABLE);
                return;
            }
            // No selected session ID means no authenticated identity can be recovered.
            // Keep a concrete empty context so subsequent filters do not retry the failed supplier.
            ApplicationWarningLog.continuedAfterFailure(getClass(), ContinuedFailure.ELASTICACHE, failure);
            auth = null;
        }
        if (auth != null && auth.getPrincipal() instanceof SessionPrincipal principal
                && resolver.realm(request) != principal.realm()) {
            SecurityContextHolder.clearContext();
            errors.write(request, response, ApiErrorCode.UNAUTHENTICATED);
            return;
        }
        chain.doFilter(request, response);
    }
}
