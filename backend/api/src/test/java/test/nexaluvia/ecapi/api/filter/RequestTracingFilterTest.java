package test.nexaluvia.ecapi.api.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestTracingFilterTest {

    @Test
    void preservesValidTraceAndClearsMdcAfterRequest() throws Exception {
        String trace = "abcdefghijklmnopqrstuvwxyz123456";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestTracingFilter.HEADER, trace);
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestTracingFilter().doFilter(request, response, (req, res) ->
                assertEquals(trace, MDC.get("traceId")));

        assertEquals(trace, response.getHeader(RequestTracingFilter.HEADER));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void regeneratesInvalidTraceAndRestoresPreviousMdcOnFailure() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestTracingFilter.HEADER, "INVALID");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MDC.put("traceId", "prior");
        MDC.put("other", "preserved");
        try {
            assertThrows(ServletException.class, () ->
                    new RequestTracingFilter().doFilter(request, response, (req, res) -> {
                        String traceId = MDC.get("traceId");
                        assertTrue(traceId.matches("[a-z0-9]{32}"));
                        assertEquals(traceId, response.getHeader(RequestTracingFilter.HEADER));
                        throw new ServletException("test");
                    }));
            assertEquals("prior", MDC.get("traceId"));
            assertEquals("preserved", MDC.get("other"));
        } finally {
            MDC.remove("traceId");
            MDC.remove("other");
        }
    }

    @Test
    void generatesTraceWhenHeaderAbsentAndReusesItForSameRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        String traceId = RequestTracingFilter.resolveTraceId(request);
        assertTrue(traceId.matches("[a-z0-9]{32}"));
        assertEquals(traceId, RequestTracingFilter.resolveTraceId(request));
    }
}
