package com.nexaluvia.api.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import com.nexaluvia.api.filter.RequestTracingFilter;
import tools.jackson.databind.json.JsonMapper;

/** Uses the same envelope and message catalog as MVC errors. */
public final class FilterErrorResponseWriter {

    private final JsonMapper mapper;
    private final ApiErrorResponses responses;

    public FilterErrorResponseWriter(JsonMapper mapper, ApiErrorResponses responses) {
        this.mapper = mapper;
        this.responses = responses;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ApiErrorCode error)
            throws IOException {
        String traceId = RequestTracingFilter.resolveTraceId(request);
        ApiErrorResponse body = responses.create(error, traceId, List.of());
        ApiErrorResponses.recordCode(request, error);
        response.setStatus(error.status());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader(RequestTracingFilter.HEADER, traceId);
        response.getWriter().write(mapper.writeValueAsString(body));
    }
}
