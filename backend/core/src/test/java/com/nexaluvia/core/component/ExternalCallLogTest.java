package com.nexaluvia.core.component;

import static com.nexaluvia.core.component.ExternalCallLog.Operation.*;
import static com.nexaluvia.core.component.ExternalCallLog.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.net.SocketTimeoutException;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import com.nexaluvia.core.testsupport.LogTestSupport;

class ExternalCallLogTest {
    private static final String ORDER = "2701050000001237";
    private final Logger logger = (Logger) LoggerFactory.getLogger(IntegrationLog.EXTERNAL_LOGGER);
    private final ListAppender<ILoggingEvent> logs = LogTestSupport.appender();

    @BeforeEach
    void setup() {
        logs.start();
        logger.addAppender(logs);
        MDC.put("traceId", "a".repeat(32));
        MDC.put("apiId", "AP0015");
    }

    @AfterEach
    void close() {
        MDC.remove("traceId");
        MDC.remove("apiId");
        logger.detachAppender(logs);
        logs.stop();
    }

    @Test
    void paymentLogsStartBeforeCallAndEndWithSafeMetadata() {
        var attempt = new ExternalCallLog.Attempt(AUTHORIZE, ORDER, ORDER + "-auth", 0);
        var result = ExternalCallLog.execute(attempt, Set.of(), false, () -> {
            assertEquals(1, logs.list.size());
            assertEquals("start", log(0).get("event").asString());
            assertTrue(log(0).get("result").isNull());
            return new ExternalCallLog.Reply<>("fixture-private-body", SUCCESS, 200, null, "tr_fixture", false);
        });
        assertEquals("fixture-private-body", result.value());
        assertEquals(2, logs.list.size());
        var end = log(1);
        assertEquals("external", end.get("logType").asString());
        assertEquals("a".repeat(32), end.get("traceId").asString());
        assertEquals("AP0015", end.get("apiId").asString());
        assertEquals("IF0001", end.get("system").asString());
        assertEquals("end", end.get("event").asString());
        assertEquals("success", end.get("result").asString());
        assertEquals("INFO", end.get("level").asString());
        assertEquals("tr_fixture", end.get("transactionId").asString());
        assertEquals(ORDER + "-auth", end.get("requestKey").asString());
        assertFalse(end.toString().contains("fixture-private-body"));
    }

    @Test
    void endLogUsesCapturedContextAndRestoresCurrentMdc() {
        ExternalCallLog.execute(new ExternalCallLog.Attempt(AUTHORIZE, ORDER, ORDER + "-auth", 0),
                Set.of(), false, () -> {
                    MDC.put("traceId", "b".repeat(32));
                    MDC.put("apiId", "AP0003");
                    return new ExternalCallLog.Reply<>(null, SUCCESS, 200, null, null, false);
                });
        assertEquals(2, logs.list.size());
        assertEquals("a".repeat(32), log(1).get("traceId").asString());
        assertEquals("AP0015", log(1).get("apiId").asString());
        assertEquals("b".repeat(32), MDC.get("traceId"));
        assertEquals("AP0003", MDC.get("apiId"));
        assertTrue(logs.list.get(1).getKeyValuePairs().stream()
                .noneMatch(pair -> "traceId".equals(pair.key) || "apiId".equals(pair.key)));
    }

    @Test
    void timeoutAndRetryAreSeparateAttemptsAndOriginalExceptionIsPreserved() {
        var error = new IllegalStateException("fixture-private-error", new SocketTimeoutException("fixture-detail"));
        var first = new ExternalCallLog.Attempt(AUTHORIZE, ORDER, ORDER + "-auth", 0);
        assertSame(error, assertThrows(IllegalStateException.class,
                () -> ExternalCallLog.execute(first, Set.of(), true, () -> { throw error; })));
        assertEquals("timeout", log(1).get("result").asString());
        assertEquals("WARN", log(1).get("level").asString());
        assertTrue(log(1).get("externalStatus").isNull());
        assertEquals(0, log(1).get("retry").asInt());
        var second = new ExternalCallLog.Attempt(AUTHORIZE, ORDER, ORDER + "-auth", 1);
        assertThrows(IllegalStateException.class,
                () -> ExternalCallLog.execute(second, Set.of(), false, () -> { throw error; }));
        assertEquals("ERROR", log(3).get("level").asString());
        assertEquals(1, log(3).get("retry").asInt());
        assertFalse(log(3).toString().contains("fixture-private-error"));
    }

    @Test
    void nonPaymentHasEndOnlyAndDoesNotExposeUnapprovedCodeOrTransaction() {
        ExternalCallLog.execute(new ExternalCallLog.Attempt(SHIPMENT_LOOKUP, ORDER, null, 0),
                Set.of("DECLINED"), false,
                () -> new ExternalCallLog.Reply<>(null, FAILURE, 502, "fixture-unknown", "tr_fixture", false));
        assertEquals(1, logs.list.size());
        assertEquals("end", log(0).get("event").asString());
        assertEquals("IF0002", log(0).get("system").asString());
        assertEquals("ERROR", log(0).get("level").asString());
        assertTrue(log(0).get("externalCode").isNull());
        assertTrue(log(0).get("transactionId").isNull());
    }

    @Test
    void expectedDeclineIsInfoAndApprovedCodeIsRecorded() {
        ExternalCallLog.execute(new ExternalCallLog.Attempt(REFUND, ORDER, ORDER + "-refund-42", 0),
                Set.of("DECLINED"), false,
                () -> new ExternalCallLog.Reply<>(null, DECLINED, 400, "DECLINED", null, false));
        assertEquals("failure", log(1).get("result").asString());
        assertEquals("INFO", log(1).get("level").asString());
        assertEquals("DECLINED", log(1).get("externalCode").asString());
        assertThrows(IllegalArgumentException.class,
                () -> new ExternalCallLog.Attempt(AUTHORIZE, ORDER, "fixture-private-key", 0));
    }

    private tools.jackson.databind.JsonNode log(int index) {
        return LogTestSupport.json(logs.list.get(index));
    }
}
