package com.nexaluvia.api.security;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import tools.jackson.databind.json.JsonMapper;

/** Stable, explicitly allowlisted JSON schema. Never enable arbitrary polymorphic deserialization. */
public final class SessionJsonSerializer implements RedisSerializer<Object> {
    private final JsonMapper mapper = JsonMapper.builder().build();

    private record Stored(String type, String text, Long number, SessionPrincipal principal, Map<String, Stored> entries) {}

    @Override
    public byte[] serialize(Object value) throws SerializationException {
        if (value == null) return new byte[0];
        try {
            return mapper.writeValueAsBytes(encode(value, true));
        } catch (RuntimeException ex) {
            throw unsupported();
        }
    }

    private Stored encode(Object value, boolean allowMap) {
        if (value == null) return new Stored("null", null, null, null, null);
        if (value instanceof String text) return new Stored("string", text, null, null, null);
        if (value instanceof Long number) return new Stored("long", null, number, null, null);
        if (value instanceof Integer number) return new Stored("int", null, number.longValue(), null, null);
        if (value instanceof SecurityContext context && context.getAuthentication() != null
                && context.getAuthentication().isAuthenticated()
                && context.getAuthentication().getPrincipal() instanceof SessionPrincipal principal) {
            if (context.getAuthentication().getCredentials() != null) throw unsupported();
            return new Stored("security-context", null, null, principal, null);
        }
        // Spring Session publishes a map of session fields for session-created events.
        // Allow exactly one map level, with only the same scalar/identity values.
        if (allowMap && value instanceof Map<?, ?> map && map.size() <= 64) {
            var entries = new LinkedHashMap<String, Stored>();
            map.forEach((key, entry) -> {
                if (!(key instanceof String name) || name.length() > 256) throw unsupported();
                entries.put(name, encode(entry, false));
            });
            return new Stored("event", null, null, null, entries);
        }
        throw unsupported();
    }

    @Override
    public Object deserialize(byte[] bytes) throws SerializationException {
        if (bytes == null || bytes.length == 0) return null;
        try {
            return decode(mapper.readValue(bytes, Stored.class), true);
        } catch (RuntimeException ex) {
            throw unsupported();
        }
    }

    private Object decode(Stored stored, boolean allowMap) {
        return switch (stored.type()) {
            case "null" -> null;
            case "string" -> java.util.Objects.requireNonNull(stored.text());
            case "long" -> java.util.Objects.requireNonNull(stored.number());
            case "int" -> Math.toIntExact(stored.number());
            case "security-context" -> {
                var principal = java.util.Objects.requireNonNull(stored.principal());
                yield new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                        principal, null, principal.authorities()));
            }
            case "event" -> {
                if (!allowMap || stored.entries() == null || stored.entries().size() > 64) throw unsupported();
                var map = new LinkedHashMap<String, Object>();
                stored.entries().forEach((key, entry) -> {
                    if (key.length() > 256) throw unsupported();
                    map.put(key, decode(entry, false));
                });
                yield map;
            }
            default -> throw unsupported();
        };
    }

    private static SerializationException unsupported() {
        return new SerializationException("Unsupported session data");
    }
}
