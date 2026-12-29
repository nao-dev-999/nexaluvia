package test.nexaluvia.ecapi.api.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;
import test.nexaluvia.ecapi.api.exception.ApiErrorCode;
import test.nexaluvia.ecapi.api.exception.FilterErrorResponseWriter;
import test.nexaluvia.ecapi.api.security.ApiSecurityRoutes;

/** Rejects unknown method/path combinations before authentication or authorization. */
public final class KnownRouteFilter extends OncePerRequestFilter {

    private final FilterErrorResponseWriter errors;

    public KnownRouteFilter(FilterErrorResponseWriter errors) {
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        if (ApiSecurityRoutes.all().stream().noneMatch(route -> route.matcher().matches(request))) {
            errors.write(request, response, ApiErrorCode.NOT_FOUND);
            return;
        }
        chain.doFilter(request, response);
    }
}
