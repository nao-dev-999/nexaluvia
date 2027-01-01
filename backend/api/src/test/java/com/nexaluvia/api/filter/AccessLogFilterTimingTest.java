package com.nexaluvia.api.filter;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import com.nexaluvia.api.config.StructuredApiLog;
import tools.jackson.databind.json.JsonMapper;

class AccessLogFilterTimingTest {
    @Test
    void slowResponseWritesAccessAndWarningWithSameContextAndRestoresMdc() throws Exception {
        var accessLogger = (Logger) LoggerFactory.getLogger(StructuredApiLog.ACCESS_LOGGER);
        var appLogger = (Logger) LoggerFactory.getLogger(StructuredApiLog.APP_LOGGER);
        var access = new ListAppender<ILoggingEvent>();
        var app = new ListAppender<ILoggingEvent>();
        access.start();
        app.start();
        accessLogger.addAppender(access);
        appLogger.addAppender(app);
        MDC.put("traceId", "b".repeat(32));
        MDC.put("apiId", "outer");
        try {
            var time = new AtomicLong();
            var filter = new AccessLogFilter(time::get);
            var request = new MockHttpServletRequest("GET", "/v1/categories");
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> time.set(1_500_000_000L));
            assertEquals(200, response.getStatus());
            assertEquals("outer", MDC.get("apiId"));
            assertEquals(1, access.list.size());
            assertEquals(1, app.list.size());
            var mapper = JsonMapper.builder().build();
            var a = logFields(access.list.getFirst());
            var w = logFields(app.list.getFirst());
            assertEquals("AP0003", a.get("apiId"));
            assertEquals(a.get("apiId"), w.get("apiId"));
            assertEquals(a.get("traceId"), w.get("traceId"));
            assertEquals(1500, a.get("elapsedMs"));
            assertEquals("WARN", w.get("level"));
        } finally {
            MDC.remove("traceId");
            MDC.remove("apiId");
            accessLogger.detachAppender(access);
            appLogger.detachAppender(app);
            access.stop();
            app.stop();
        }
    }

    private static Map<String, Object> logFields(ILoggingEvent event) {

        Map<String, Object> fields = new LinkedHashMap<>();

        fields.put("level", event.getLevel().toString());
        fields.put("message", event.getFormattedMessage());
        fields.put("loggerName", event.getLoggerName());

        fields.putAll(event.getMDCPropertyMap());

        if (event.getKeyValuePairs() != null) {
            event.getKeyValuePairs().forEach(
                    pair -> fields.put(pair.key, pair.value));
        }

        return fields;
    }
}
