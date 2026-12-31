package com.nexaluvia.api.filter;

import java.io.IOException;
import java.util.concurrent.Semaphore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.nexaluvia.api.exception.ApiErrorCode;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/** One shared limit per API task, independent of the security chain. */
public final class ConcurrencyLimitFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger("nexaluvia.app");
    private final Semaphore slots;
    private final FilterErrorResponseWriter errors;

    public ConcurrencyLimitFilter(Semaphore slots, FilterErrorResponseWriter errors) {
        this.slots = slots;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "/health".equals(request.getServletPath()) || "/health".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!slots.tryAcquire()) {
            LOG.warn("{\"logType\":\"app\",\"level\":\"WARN\",\"metric\":\"ConcurrencyLimitExceededCount\",\"value\":1}");
            errors.write(request, response, ApiErrorCode.UNAVAILABLE);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            slots.release();
        }
    }
}
