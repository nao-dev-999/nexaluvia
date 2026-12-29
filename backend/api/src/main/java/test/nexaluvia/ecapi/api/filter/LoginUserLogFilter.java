package test.nexaluvia.ecapi.api.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Never use Authentication#getName or an arbitrary principal string as a log identifier. */
public final class LoginUserLogFilter extends OncePerRequestFilter {
    private static final String ATTRIBUTE = LoginUserLogFilter.class.getName() + ".user";

    // The future session principal can implement this contract using its verified database ID.
    public interface LogIdentity {
        long logUserId();
        boolean administrator();
    }

    public static String loggedUser(HttpServletRequest request) {
        return request.getAttribute(ATTRIBUTE) instanceof String user ? user : null;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "GET".equals(request.getMethod())
                && "/health".equals(request.getServletPath().isEmpty()
                        ? request.getRequestURI() : request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String previous = MDC.get("user");
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        String user = null;
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof LogIdentity identity && identity.logUserId() > 0) {
            user = (identity.administrator() ? "admin:" : "member:") + identity.logUserId();
        }
        if (user == null) MDC.remove("user");
        else {
            request.setAttribute(ATTRIBUTE, user);
            MDC.put("user", user);
        }
        try {
            chain.doFilter(request, response);
        } finally {
            if (previous == null) MDC.remove("user");
            else MDC.put("user", previous);
        }
    }
}
