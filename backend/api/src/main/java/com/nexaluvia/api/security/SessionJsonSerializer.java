package com.nexaluvia.api.security;

import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import tools.jackson.databind.json.JsonMapper;

/** Stable, explicitly allowlisted JSON schema. Never enable arbitrary polymorphic deserialization. */
public final class SessionJsonSerializer implements RedisSerializer<Object> {
    private final JsonMapper mapper = JsonMapper.builder().build();

    private record Stored(String type, String text, Long number, SessionPrincipal principal) {}

    @Override
    public byte[] serialize(Object value) throws SerializationException {
        if (value == null) return new byte[0];
        Stored stored;
        if (value instanceof String text) stored = new Stored("string", text, null, null);
        else if (value instanceof Long number) stored = new Stored("long", null, number, null);
        else if (value instanceof Integer number) stored = new Stored("int", null, number.longValue(), null);
        else if (value instanceof SecurityContext context && context.getAuthentication() != null
                && context.getAuthentication().isAuthenticated()
                && context.getAuthentication().getPrincipal() instanceof SessionPrincipal principal) {
            if (context.getAuthentication().getCredentials() != null) throw unsupported();
            stored = new Stored("security-context", null, null, principal);
        } else throw unsupported();
        try {
            return mapper.writeValueAsBytes(stored);
        } catch (RuntimeException ex) {
            throw unsupported();
        }
    }

    @Override
    public Object deserialize(byte[] bytes) throws SerializationException {
        if (bytes == null || bytes.length == 0) return null;
        try {
            Stored stored = mapper.readValue(bytes, Stored.class);
            return switch (stored.type()) {
                case "string" -> java.util.Objects.requireNonNull(stored.text());
                case "long" -> java.util.Objects.requireNonNull(stored.number());
                case "int" -> Math.toIntExact(stored.number());
                case "security-context" -> {
                    var principal = java.util.Objects.requireNonNull(stored.principal());
                    yield new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                            principal, null, principal.authorities()));
                }
                default -> throw unsupported();
            };
        } catch (RuntimeException ex) {
            throw unsupported();
        }
    }

    private static SerializationException unsupported() {
        return new SerializationException("Unsupported session data");
    }
}
