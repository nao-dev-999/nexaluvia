package test.nexaluvia.ecapi.core.component;

/** A synchronous request's SQL execution order, independent of the supplied trace ID. */
public final class SqlLogSequence implements AutoCloseable {
    private static final ThreadLocal<SqlLogSequence> CURRENT = new ThreadLocal<>();
    private final SqlLogSequence previous;
    private long sequence;

    private SqlLogSequence(SqlLogSequence previous) {
        this.previous = previous;
    }

    public static SqlLogSequence open() {
        var scope = new SqlLogSequence(CURRENT.get());
        CURRENT.set(scope);
        return scope;
    }

    /** Outside an explicit request scope no sequence is assigned. */
    public static Long next() {
        var scope = CURRENT.get();
        return scope == null ? null : ++scope.sequence;
    }

    @Override
    public void close() {
        if (CURRENT.get() == this) {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
