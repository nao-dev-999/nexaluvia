package com.nexaluvia.api.filter;

import com.nexaluvia.api.config.StructuredApiLog;
import com.nexaluvia.api.exception.ApiErrorCode;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import com.nexaluvia.api.security.ApiSecurityRoutes;
import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.security.ratelimit.RateLimitBackend;
import com.nexaluvia.api.security.ratelimit.RateLimitUnavailableException;
import com.nexaluvia.core.component.ApplicationWarningLog;
import com.nexaluvia.core.component.ApplicationWarningLog.ContinuedFailure;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Common per-minute limits, after session realm verification and before authorization. */
public final class RateLimitFilter extends OncePerRequestFilter {
    private static final String PREFIX = "api:rate-limit:v1:";
    private static final int STANDARD_CAPACITY = 300;
    private static final int LOGIN_CAPACITY = 10;

    private final RateLimitBackend backend;
    private final FilterErrorResponseWriter errors;

    public RateLimitFilter(RateLimitBackend backend, FilterErrorResponseWriter errors) {
        this.backend = backend;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return ApiSecurityRoutes.all().stream().noneMatch(route -> !"HEALTH".equals(route.apiId())
                && !"AP0019".equals(route.apiId()) && route.matcher().matches(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var ips = Collections.list(request.getHeaders("X-Client-Ip"));
        String ip = ips.size() == 1 ? ClientIpAddress.canonical(ips.getFirst()) : null;
        if (ip == null) {
            StructuredApiLog.serverError(getClass().getSimpleName(), ApiErrorCode.INTERNAL_ERROR.code(),
                    new IllegalArgumentException("Missing or invalid trusted client IP"));
            errors.write(request, response, ApiErrorCode.INTERNAL_ERROR);
            return;
        }

        boolean login = ApiSecurityRoutes.all().stream().anyMatch(route ->
                "AP0023".equals(route.apiId()) && route.matcher().matches(request));
        String key = login ? PREFIX + "login:ip:" + ip : PREFIX + "general:" + identity(ip);
        long wait;
        try {
            wait = backend.retryAfterSeconds(key, login ? LOGIN_CAPACITY : STANDARD_CAPACITY);
        } catch (RateLimitUnavailableException failure) {
            ApplicationWarningLog.continuedAfterFailure(getClass(), ContinuedFailure.ELASTICACHE, failure);
            chain.doFilter(request, response);
            return;
        } catch (RuntimeException failure) {
            StructuredApiLog.serverError(getClass().getSimpleName(), ApiErrorCode.INTERNAL_ERROR.code(), failure);
            errors.write(request, response, ApiErrorCode.INTERNAL_ERROR);
            return;
        }
        if (wait > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait));
            errors.write(request, response, ApiErrorCode.RATE_LIMITED);
            return;
        }
        chain.doFilter(request, response);
    }

    private static String identity(String ip) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof SessionPrincipal principal) {
            return (principal.administrator() ? "admin:" : "member:") + principal.id();
        }
        return "ip:" + ip;
    }
}
