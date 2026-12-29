package test.nexaluvia.ecapi.api.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;
import test.nexaluvia.ecapi.core.component.SqlLogSequence;

/** Created explicitly by the security configuration; never auto-registered as a component. */
public final class RequestTracingFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Trace-Id";
    private static final String ATTRIBUTE = RequestTracingFilter.class.getName() + ".traceId";
    private static final String MDC_KEY = "traceId";
    private static final Pattern VALID_TRACE_ID = Pattern.compile("[a-z0-9]{32}");

    public static String resolveTraceId(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof String traceId) {
            return traceId;
        }
        String supplied = request.getHeader(HEADER);
        String traceId = supplied != null && VALID_TRACE_ID.matcher(supplied).matches()
                ? supplied
                : UUID.randomUUID().toString().replace("-", "");
        request.setAttribute(ATTRIBUTE, traceId);
        return traceId;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String traceId = resolveTraceId(request);
        String previousTraceId = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, traceId);
        try (var sqlSequence = SqlLogSequence.open()) {
            response.setHeader(HEADER, traceId);
            chain.doFilter(request, response);
        } finally {
            if (previousTraceId == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previousTraceId);
            }
        }
    }
}
