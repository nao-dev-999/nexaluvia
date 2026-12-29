package test.nexaluvia.ecapi.core.component;

import java.time.Instant;
import java.time.temporal.TemporalAccessor;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.context.annotation.Bean;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Explicitly import alongside the application JPA configuration.
 * Not component-scanned before JPA is configured. The existing AuditedEntity listener
 * sets audit columns automatically during persistence.
 */
@EnableJpaAuditing(auditorAwareRef = "operationAuditor", dateTimeProviderRef = "operationAuditTime")
public class OperationAuditContext {
    private record Stamp(String actor, Instant time) {}
    private static final ThreadLocal<Stamp> CURRENT = new ThreadLocal<>();

    @Bean
    AuditorAware<String> operationAuditor() {
        return () -> Optional.ofNullable(CURRENT.get()).map(Stamp::actor);
    }

    @Bean
    DateTimeProvider operationAuditTime() {
        return () -> Optional.ofNullable(CURRENT.get()).map(Stamp::time).map(TemporalAccessor.class::cast);
    }

    public static <T> T asAdmin(long id, Instant time, Supplier<T> work) {
        if (id <= 0) throw new IllegalArgumentException("Invalid administrator ID");
        return asActor("admin:" + id, time, work);
    }

    /** Actor and time are supplied by the trusted caller, never directly by a request body. */
    public static <T> T asActor(String actor, Instant time, Supplier<T> work) {
        if (actor == null || !actor.matches("(member|admin):[1-9][0-9]{0,18}|guest|AP0019|BT[0-9]{4}")) {
            throw new IllegalArgumentException("Invalid audit actor");
        }
        var previous = CURRENT.get();
        CURRENT.set(new Stamp(actor, java.util.Objects.requireNonNull(time)));
        try {
            return work.get();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
