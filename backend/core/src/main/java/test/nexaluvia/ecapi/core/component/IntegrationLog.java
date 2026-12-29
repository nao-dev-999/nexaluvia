package test.nexaluvia.ecapi.core.component;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

/** Structured log transport shared by DB and external clients. */
public final class IntegrationLog {
    public static final String DB_LOGGER = "nexaluvia.db";
    public static final String EXTERNAL_LOGGER = "nexaluvia.external";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX");

    enum Level { INFO, WARN, ERROR }

    record Context(String traceId, String apiId) {
        static Context capture() {
            return new Context(MDC.get("traceId"), MDC.get("apiId"));
        }
    }

    static void emit(String loggerName, String type, Level level, Context context, Map<String, Object> fields) {
        try {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("logType", type);
            record.put("time", ZonedDateTime.now(JAPAN).format(TIME));
            record.put("level", level.name());
            record.put("traceId", context.traceId());
            record.put("apiId", context.apiId());
            record.putAll(fields);
            var logger = LoggerFactory.getLogger(loggerName);
            String json = MAPPER.writeValueAsString(record);
            switch (level) {
                case INFO -> logger.info(json);
                case WARN -> logger.warn(json);
                case ERROR -> logger.error(json);
            }
        } catch (RuntimeException ignored) {
            // A logging failure must not change the operation's result.
        }
    }

    private IntegrationLog() {}
}
