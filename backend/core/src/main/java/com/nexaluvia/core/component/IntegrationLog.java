package com.nexaluvia.core.component;

import java.util.Map;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

public final class IntegrationLog {

    public static final String DB_LOGGER = "nexaluvia.db";
    public static final String EXTERNAL_LOGGER = "nexaluvia.external";

    enum Level {
        INFO, WARN, ERROR
    }

    record Context(String traceId, String apiId) {

        static Context capture() {
            return new Context(
                    MDC.get("traceId"),
                    MDC.get("apiId"));
        }
    }

    static void emit(
            String loggerName,
            String type,
            Level level,
            Context context,
            Map<String, Object> fields) {

        try {
            var logger = LoggerFactory.getLogger(loggerName);

            var builder = switch (level) {
                case INFO -> logger.atInfo();
                case WARN -> logger.atWarn();
                case ERROR -> logger.atError();
            };

            builder.addKeyValue("logType", type);

            // Use the captured context, not duplicate JSON keys from MDC and fluent pairs.
            var previous = Context.capture();
            try {
                setContext(context);
                fields.forEach((key, value) -> {
                    if (!"message".equals(key)) {
                        builder.addKeyValue(key, value);
                    }
                });
                String message = switch (type) {
                    case "app" -> (String) fields.get("message");
                    case "external" -> "外部サービス呼び出し";
                    default -> "DBアクセス";
                };
                builder.log(message);
            } finally {
                setContext(previous);
            }

        } catch (RuntimeException ignored) {
            // A logging failure must not change the operation's result.
        }
    }

    private static void setContext(Context context) {
        setMdc("traceId", context.traceId());
        setMdc("apiId", context.apiId());
    }

    private static void setMdc(String key, String value) {
        if (value == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, value);
        }
    }

    private IntegrationLog() {}
}
