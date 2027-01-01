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

            // 呼び出し開始時のコンテキストを維持する。
            if (context.traceId() != null
                    && !context.traceId().equals(MDC.get("traceId"))) {
                builder.addKeyValue("traceId", context.traceId());
            }

            if (context.apiId() != null
                    && !context.apiId().equals(MDC.get("apiId"))) {
                builder.addKeyValue("apiId", context.apiId());
            }

            fields.forEach((key, value) ->
                    builder.addKeyValue(key, value));

            builder.log("external".equals(type)
                    ? "外部サービス呼び出し"
                    : "DBアクセス");

        } catch (RuntimeException ignored) {
            // A logging failure must not change the operation's result.
        }
    }

    private IntegrationLog() {}
}
