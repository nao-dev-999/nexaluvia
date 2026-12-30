package com.nexaluvia.api.filter;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.nexaluvia.api.exception.ApiErrorCode;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import com.nexaluvia.api.security.ApiSecurityRoutes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

public final class ScreenMaintenanceFilter extends OncePerRequestFilter {
    public static final String KEY = "ec:maintenance:enabled";
    private static final Logger LOG = LoggerFactory.getLogger("nexaluvia.app");
    private final BooleanSupplier maintenance;
    private final FilterErrorResponseWriter errors;

    public ScreenMaintenanceFilter(BooleanSupplier maintenance, FilterErrorResponseWriter errors) {
        this.maintenance = maintenance;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return ApiSecurityRoutes.all().stream().noneMatch(route -> !"HEALTH".equals(route.apiId())
                && (route.access() == ApiSecurityRoutes.Access.PUBLIC || route.access() == ApiSecurityRoutes.Access.MEMBER)
                && route.matcher().matches(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean enabled = false;
        try {
            enabled = maintenance.getAsBoolean();
        } catch (RuntimeException ex) {
            // Fail open only for this availability flag, not authentication or authorization.
            LOG.warn("{\"logType\":\"app\",\"level\":\"WARN\",\"event\":\"screen_maintenance_flag_unavailable\"}");
        }
        if (enabled) {
            response.setHeader("Retry-After", "30");
            errors.write(request, response, ApiErrorCode.UNAVAILABLE);
            return;
        }
        chain.doFilter(request, response);
    }
}
