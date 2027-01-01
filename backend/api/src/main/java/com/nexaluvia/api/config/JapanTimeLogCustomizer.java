package com.nexaluvia.api.config;

import ch.qos.logback.classic.spi.ILoggingEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/** Keep the log timestamp contract independent of the host/JVM time zone. */
public final class JapanTimeLogCustomizer implements StructuredLoggingJsonMembersCustomizer<ILoggingEvent> {
    private static final DateTimeFormatter TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneId.of("Asia/Tokyo"));

    @Override
    public void customize(JsonWriter.Members<ILoggingEvent> members) {
        members.add("time", event -> TIME.format(event.getInstant()));
    }
}
