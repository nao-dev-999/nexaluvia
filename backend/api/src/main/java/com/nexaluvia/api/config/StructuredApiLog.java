package com.nexaluvia.api.config;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

/** Explicitly selected fields only; never serialize request bodies, entities or exceptions. */
public final class StructuredApiLog {
    public static final String ACCESS_LOGGER = "nexaluvia.access";
    public static final String APP_LOGGER = "nexaluvia.app";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX");
    private static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");

    private StructuredApiLog() {}

    private static Map<String, Object> common(String type) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("logType", type);
        record.put("time", ZonedDateTime.now(JAPAN).format(TIME));
        record.put("traceId", MDC.get("traceId"));
        record.put("apiId", MDC.get("apiId"));
        return record;
    }

    public static void access(String method, String path, int status, String code,
            String user, String clientIp, long elapsedMs) {
        try {
            var record = common("access");
            record.put("method", method);
            record.put("path", path);
            record.put("status", status);
            record.put("code", code);
            record.put("user", user);
            // Business targets are supplied only by future API implementations, not raw URL values.
            record.put("target", null);
            record.put("clientIp", clientIp);
            record.put("elapsedMs", elapsedMs);
            emit(LoggerFactory.getLogger(ACCESS_LOGGER), record, false);
        } catch (RuntimeException ignored) {
            // Logging failure must not change the response or interrupt business processing.
        }
    }

    public static void cartRead(int itemCount, long elapsedMs) {
        try {
            var record = common("app");
            record.put("level", "INFO");
            record.put("logger", "CartController");
            record.put("message", "カートを取得した");
            record.put("code", null);
            record.put("target", null);
            record.put("error", null);
            record.put("itemCount", itemCount);
            record.put("elapsedMs", elapsedMs);
            emit(LoggerFactory.getLogger(APP_LOGGER), record, false);
        } catch (RuntimeException ignored) {
            // Logging must not change the API response.
        }
    }

    public static void serverError(String logger, String code, Throwable error) {
        try {
            var record = common("app");
            record.put("level", "ERROR");
            record.put("logger", logger);
            record.put("message", "API処理でエラーが発生した");
            record.put("code", code);
            record.put("target", null);
            record.put("error", Map.of("type", error.getClass().getName(), "stackTrace",
                    Arrays.stream(error.getStackTrace()).map(StackTraceElement::toString).toList()));
            emit(LoggerFactory.getLogger(APP_LOGGER), record, true);
        } catch (RuntimeException ignored) {
            // Neither log serialization nor output failure changes the original exception response.
        }
    }

    private static void emit(Logger logger, Map<String, Object> record, boolean error) {
        String json = MAPPER.writeValueAsString(record);
        if (error) {
            logger.error(json);
        } else {
            logger.info(json);
        }
    }
}
