package test.nexaluvia.ecapi.api.filter;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import test.nexaluvia.ecapi.api.config.StructuredApiLog;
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
            var a = mapper.readTree(access.list.getFirst().getFormattedMessage());
            var w = mapper.readTree(app.list.getFirst().getFormattedMessage());
            assertEquals("AP0003", a.get("apiId").asText());
            assertEquals(a.get("apiId"), w.get("apiId"));
            assertEquals(a.get("traceId"), w.get("traceId"));
            assertEquals(1500, a.get("elapsedMs").asInt());
            assertEquals("WARN", w.get("level").asText());
        } finally {
            MDC.remove("traceId");
            MDC.remove("apiId");
            accessLogger.detachAppender(access);
            appLogger.detachAppender(app);
            access.stop();
            app.stop();
        }
    }
}
