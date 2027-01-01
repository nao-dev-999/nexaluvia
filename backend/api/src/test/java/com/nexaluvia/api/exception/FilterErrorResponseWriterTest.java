package com.nexaluvia.api.exception;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import com.nexaluvia.api.filter.RequestTracingFilter;
import tools.jackson.databind.json.JsonMapper;

class FilterErrorResponseWriterTest {

    private final FilterErrorResponseWriter writer = new FilterErrorResponseWriter(JsonMapper.builder().build(), ApiMessageTestSupport.responses());

    @Test
    void unauthenticatedResponseUsesCommonEnvelopeAndTrace() throws Exception {
        var request = new MockHttpServletRequest("GET", "/v1/members/me");
        String trace = "a".repeat(32);
        request.addHeader(RequestTracingFilter.HEADER, trace);
        request.addHeader("Authorization", "test-secret");
        var response = new MockHttpServletResponse();

        writer.write(request, response, ApiErrorCode.UNAUTHENTICATED);

        assertEquals(401, response.getStatus());
        assertEquals(trace, response.getHeader(RequestTracingFilter.HEADER));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertTrue(response.getContentAsString().contains("\"code\":\"E0002\""));
        assertTrue(response.getContentAsString().contains("\"fields\":[]"));
        assertFalse(response.getContentAsString().contains("test-secret"));
    }

    @Test
    void forbiddenResponseGeneratesTraceWhenAbsent() throws Exception {
        var request = new MockHttpServletRequest("GET", "/v1/admin/products");
        var response = new MockHttpServletResponse();

        writer.write(request, response, ApiErrorCode.FORBIDDEN);

        assertEquals(403, response.getStatus());
        assertTrue(response.getHeader(RequestTracingFilter.HEADER).matches("[a-z0-9]{32}"));
        assertTrue(response.getContentAsString().contains("\"code\":\"E0003\""));
    }
}
