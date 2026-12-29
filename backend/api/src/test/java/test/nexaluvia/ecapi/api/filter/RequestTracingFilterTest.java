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
import test.nexaluvia.ecapi.core.component.SqlLogSequence;

class RequestTracingFilterTest {

    @Test
    void preservesValidTraceAndClearsMdcAfterRequest() throws Exception {
        String trace = "abcdefghijklmnopqrstuvwxyz123456";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestTracingFilter.HEADER, trace);
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestTracingFilter().doFilter(request, response, (req, res) -> {
            assertEquals(trace, MDC.get("traceId"));
            assertEquals(1L, SqlLogSequence.next());
            assertEquals(2L, SqlLogSequence.next());
        });
        assertNull(SqlLogSequence.next());

        var second = new MockHttpServletRequest();
        second.addHeader(RequestTracingFilter.HEADER, trace);
        new RequestTracingFilter().doFilter(second, new MockHttpServletResponse(), (req, res) ->
                assertEquals(1L, SqlLogSequence.next()));
        assertNull(SqlLogSequence.next());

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
                        assertEquals(1L, SqlLogSequence.next());
                        throw new ServletException("test");
                    }));
            assertNull(SqlLogSequence.next());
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
