package test.nexaluvia.ecapi.api.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;
import test.nexaluvia.ecapi.api.config.StructuredApiLog;
import test.nexaluvia.ecapi.api.exception.ApiErrorCode;
import test.nexaluvia.ecapi.api.exception.ApiErrorResponses;
import test.nexaluvia.ecapi.api.security.ApiSecurityRoutes;
import test.nexaluvia.ecapi.core.component.ApplicationWarningLog;

public final class AccessLogFilter extends OncePerRequestFilter {
    private static final Set<String> METHODS =
            Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "TRACE", "CONNECT");

    private final LongSupplier nanoTime;

    public AccessLogFilter() { this(System::nanoTime); }

    AccessLogFilter(LongSupplier nanoTime) { this.nanoTime = nanoTime; }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "GET".equals(request.getMethod())
                && "/health".equals(request.getServletPath().isEmpty()
                        ? request.getRequestURI() : request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        long start = nanoTime.getAsLong();
        var route = ApiSecurityRoutes.all().stream()
                .filter(candidate -> candidate.matcher().matches(request)).findFirst().orElse(null);
        String previousApiId = MDC.get("apiId");
        if (route == null) MDC.remove("apiId");
        else MDC.put("apiId", route.apiId());
        boolean escaped = false;
        try {
            chain.doFilter(request, response);
        } catch (ServletException | IOException | RuntimeException ex) {
            escaped = true;
            if (!response.isCommitted()) {
                StructuredApiLog.serverError(getClass().getSimpleName(), ApiErrorCode.INTERNAL_ERROR.code(), ex);
            }
            throw ex;
        } finally {
            try {
                int status = escaped && !response.isCommitted() ? 500 : response.getStatus();
                String code = ApiErrorResponses.recordedCode(request);
                long elapsedNanos = nanoTime.getAsLong() - start;
                StructuredApiLog.access(
                        METHODS.contains(request.getMethod()) ? request.getMethod() : null,
                        route == null ? null : route.path(), status, status >= 400 ? code : null,
                        LoginUserLogFilter.loggedUser(request), clientIp(request.getHeader("X-Client-Ip")),
                        TimeUnit.NANOSECONDS.toMillis(elapsedNanos));
                if (route != null) {
                    ApplicationWarningLog.responseTime(getClass(), route.apiId(), elapsedNanos);
                }
            } finally {
                if (previousApiId == null) MDC.remove("apiId");
                else MDC.put("apiId", previousApiId);
            }
        }
    }

    // Only IP literals are allowed. Never emit arbitrary header text or resolve a hostname.
    private static String clientIp(String value) {
        if (value == null || value.length() > 45) return null;
        if (value.indexOf(':') >= 0 && value.matches("[0-9a-fA-F:.]+")) {
            try {
                InetAddress.getByName(value);
                return value;
            } catch (UnknownHostException ignored) {
                return null;
            }
        }
        if (!value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return null;
        for (String octet : value.split("\\.")) {
            if (Integer.parseInt(octet) > 255 || (octet.length() > 1 && octet.startsWith("0"))) return null;
        }
        return value;
    }
}
