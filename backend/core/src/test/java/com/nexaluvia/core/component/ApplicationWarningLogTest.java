package com.nexaluvia.core.component;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

class ApplicationWarningLogTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(BusinessAppLog.LOGGER);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setup() {
        logs.start();
        logger.addAppender(logs);
        MDC.put("traceId", "a".repeat(32));
        MDC.put("apiId", "AP0021");
    }

    @AfterEach
    void close() {
        MDC.remove("traceId");
        MDC.remove("apiId");
        logger.detachAppender(logs);
        logs.stop();
    }

    @Test
    void continuedFailuresUseFixedMessagesAndNeverSerializeExceptionValues() {
        var error = new IllegalStateException("fixture-private-value",
                new IllegalArgumentException("fixture-private-cause"));
        for (var event : ApplicationWarningLog.ContinuedFailure.values()) {
            ApplicationWarningLog.continuedAfterFailure(getClass(), event, error);
        }
        assertEquals(3, logs.list.size());
        for (var entry : logs.list) {
            var json = mapper.readTree(entry.getFormattedMessage());
            assertEquals(Level.WARN, entry.getLevel());
            assertEquals("WARN", json.get("level").asString());
            assertEquals("app", json.get("logType").asString());
            assertEquals("AP0021", json.get("apiId").asString());
            assertEquals("a".repeat(32), json.get("traceId").asString());
            assertTrue(json.get("time").asString().endsWith("+09:00"));
            assertEquals(getClass().getSimpleName(), json.get("logger").asString());
            assertEquals(IllegalStateException.class.getName(), json.get("error").get("type").asString());
            assertFalse(json.get("error").get("stackTrace").isEmpty());
            assertTrue(json.get("code").isNull());
            assertTrue(json.get("target").isNull());
            assertFalse(json.toString().contains("fixture-private"));
        }
    }

    @Test
    void standardAndLongTargetsHaveStrictBoundaries() {
        for (String id : new String[]{"AP0003", "AP0041", "AP0062", "AP0019"}) {
            assertThreshold(id, 1);
        }
        for (String id : new String[]{"AP0015", "AP0017", "AP0051", "AP0052", "AP0063"}) {
            assertThreshold(id, 3);
        }
        ApplicationWarningLog.responseTime(getClass(), null, Long.MAX_VALUE);
        ApplicationWarningLog.responseTime(getClass(), "HEALTH", Long.MAX_VALUE);
        ApplicationWarningLog.responseTime(getClass(), "AP-003", Long.MAX_VALUE);
        ApplicationWarningLog.responseTime(getClass(), "AP003", Long.MAX_VALUE);
        assertTrue(logs.list.isEmpty());
    }

    private void assertThreshold(String id, long seconds) {
        MDC.put("apiId", id);
        long limit = TimeUnit.SECONDS.toNanos(seconds);
        ApplicationWarningLog.responseTime(getClass(), id, limit - 1);
        ApplicationWarningLog.responseTime(getClass(), id, limit);
        assertTrue(logs.list.isEmpty());
        ApplicationWarningLog.responseTime(getClass(), id, limit + 1);
        assertEquals(1, logs.list.size());
        var json = mapper.readTree(logs.list.getFirst().getFormattedMessage());
        assertEquals("WARN", json.get("level").asString());
        assertEquals(id, json.get("apiId").asString());
        assertTrue(json.get("error").isNull());
        logs.list.clear();
    }
}
