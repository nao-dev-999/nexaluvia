package com.nexaluvia.core.testsupport;

import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LogTestSupport {

    private LogTestSupport() {
    }

    public static Map<String, Object> fields(
            ILoggingEvent event) {

        Map<String, Object> fields =
                new LinkedHashMap<>();

        var pairs = event.getKeyValuePairs();

        if (pairs != null) {
            pairs.forEach(pair ->
                    fields.put(pair.key, pair.value));
        }

        return fields;
    }
}