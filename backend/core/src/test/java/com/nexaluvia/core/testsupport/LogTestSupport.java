package com.nexaluvia.core.testsupport;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Inspect the structured event before encoding; the API tests verify actual console JSON. */
public final class LogTestSupport {
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private LogTestSupport() {}

    public static ListAppender<ILoggingEvent> appender() {
        return new ListAppender<>() {
            @Override
            protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                super.append(event);
            }
        };
    }

    public static Map<String, Object> fields(ILoggingEvent event) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("level", event.getLevel().toString());
        fields.put("message", event.getFormattedMessage());
        fields.putAll(event.getMDCPropertyMap());
        var pairs = event.getKeyValuePairs();
        if (pairs != null) {
            pairs.forEach(pair -> fields.put(pair.key, pair.value));
        }
        return fields;
    }

    public static JsonNode json(ILoggingEvent event) {
        return MAPPER.readTree(MAPPER.writeValueAsString(fields(event)));
    }
}
