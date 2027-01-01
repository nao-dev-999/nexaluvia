package com.nexaluvia.api.filter;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import java.util.concurrent.Semaphore;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class AvailabilityFiltersTest {
    private final FilterErrorResponseWriter errors = new FilterErrorResponseWriter(JsonMapper.builder().build(), ApiMessageTestSupport.responses());

    @Test
    void rejectsOverloadAndNeverCountsHealth() throws Exception {
        var slots = new Semaphore(0);
        var filter = new ConcurrencyLimitFilter(slots, errors);
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v1/products"), response,
                (req, res) -> fail("Overload passed"));
        assertEquals(503, response.getStatus());
        assertTrue(response.getContentAsString().contains("E0008"));
        filter.doFilter(new MockHttpServletRequest("GET", "/health"), new MockHttpServletResponse(),
                (req, res) -> assertEquals(0, slots.availablePermits()));
        slots.release();
        assertThrows(ServletException.class, () -> filter.doFilter(new MockHttpServletRequest("GET", "/v1/products"),
                new MockHttpServletResponse(), (req, res) -> { throw new ServletException("test"); }));
        assertEquals(1, slots.availablePermits());
    }

    @Test
    void maintenanceStopsCustomerOnlyAndFailsOpenOnRedisError() throws Exception {
        var filter = new ScreenMaintenanceFilter(() -> true, errors);
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v1/categories"), response,
                (req, res) -> fail("Maintenance passed"));
        assertEquals(503, response.getStatus());
        assertEquals("30", response.getHeader("Retry-After"));
        for (String path : new String[]{"/health", "/v1/admin/products", "/v1/webhooks/payment"}) {
            var excluded = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET", path), excluded,
                    (req, res) -> excluded.setStatus(204));
            assertEquals(204, excluded.getStatus());
        }
        var failed = new ScreenMaintenanceFilter(() -> { throw new IllegalStateException("private"); }, errors);
        var passed = new MockHttpServletResponse();
        failed.doFilter(new MockHttpServletRequest("GET", "/v1/categories"), passed,
                (req, res) -> passed.setStatus(204));
        assertEquals(204, passed.getStatus());
    }
}
