
package com.nexaluvia.core.component;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.slf4j.MDC;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/** JDBC execution logging. Wrap each application DataSource before giving it to JPA.
 * Only a masked diagnostic form of application-authored SQL is emitted. */
public final class SqlLoggingDataSource extends DelegatingDataSource {

    private static final Pattern VERB = Pattern.compile(
            "(?is)^\\s*(?:/\\*.*?\\*/\\s*|--[^\\r\\n]*(?:\\r?\\n|$)\\s*)*(SELECT|INSERT|UPDATE|DELETE)\\b");

    private static final long SLOW_MS = 1000;

    public SqlLoggingDataSource(DataSource delegate) {
        super(delegate);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return wrapConnection(super.getConnection());
    }

    @Override
    public Connection getConnection(
            String username, String password) throws SQLException {

        return wrapConnection(
                super.getConnection(username, password));
    }

    private Connection wrapConnection(Connection delegate) {

        return (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {

                    Object result = invoke(delegate, method, args);

                    return switch (method.getName()) {
                        case "prepareStatement",
                             "prepareCall",
                             "createStatement" ->
                                wrapStatement(
                                        (Connection) proxy,
                                        (Statement) result,
                                        args != null
                                                && args.length > 0
                                                && args[0] instanceof String sql
                                                ? details(sql)
                                                : null);
                        default -> result;
                    };
                });
    }

    private Statement wrapStatement(
            Connection connection,
            Statement delegate,
            SqlDetails preparedSql) {

        Class<?> type =
                delegate instanceof CallableStatement
                        ? CallableStatement.class
                        : delegate instanceof PreparedStatement
                        ? PreparedStatement.class
                        : Statement.class;

        class Handler implements java.lang.reflect.InvocationHandler {

            private Execution current;
            private ResultSet wrapped;
            private ResultSet raw;

            @Override
            public Object invoke(
                    Object proxy,
                    Method method,
                    Object[] args) throws Throwable {

                String name = method.getName();

                if (name.equals("getConnection")) {
                    return connection;
                }

                if (name.equals("close")
                        || name.equals("getMoreResults")) {

                    try {
                        return SqlLoggingDataSource.invoke(
                                delegate, method, args);
                    } finally {
                        finishPending();
                    }
                }

                if (name.equals("getResultSet")) {

                    ResultSet result = (ResultSet)
                            SqlLoggingDataSource.invoke(
                                    delegate, method, args);

                    return result == null || current == null
                            ? result
                            : wrapResult((Statement) proxy, result);
                }

                if (!isExecution(name)) {
                    return SqlLoggingDataSource.invoke(
                            delegate, method, args);
                }

                finishPending();

                SqlDetails sqlDetails =
                        preparedSql != null
                                ? preparedSql
                                : args != null
                                && args.length > 0
                                && args[0] instanceof String sql
                                ? details(sql)
                                : null;

                Execution execution = new Execution(sqlDetails);

                Object result;

                try {
                    result = SqlLoggingDataSource.invoke(
                            delegate, method, args);
                } catch (Throwable error) {
                    execution.finish(null, error);
                    throw error;
                }

                execution.executionFinished();

                if (result instanceof ResultSet rows) {
                    execution.hasResultSet = true;
                    current = execution;
                    return wrapResult((Statement) proxy, rows);
                }

                if (result instanceof Boolean hasRows && hasRows) {
                    execution.hasResultSet = true;
                    current = execution;
                    return result;
                }

                Long count = result instanceof Number number
                        ? nonnegative(number.longValue())
                        : null;

                if (result instanceof Boolean) {
                    try {
                        count = nonnegative(
                                delegate.getLargeUpdateCount());
                    } catch (SQLException | RuntimeException ignored) {
                        // Do not change an already successful
                        // execute() result for log metadata.
                    }
                }

                if (result instanceof int[] counts) {
                    count = sum(java.util.Arrays.stream(counts)
                            .asLongStream()
                            .toArray());

                } else if (result instanceof long[] counts) {
                    count = sum(counts);
                }

                execution.finish(count, null);

                return result;
            }

            private ResultSet wrapResult(
                    Statement statement,
                    ResultSet result) {

                if (result == raw && wrapped != null) {
                    return wrapped;
                }

                raw = result;

                Execution execution = current;

                wrapped = (ResultSet) Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[]{ResultSet.class},
                        (proxy, method, args) -> {

                            String name = method.getName();

                            if (name.equals("getStatement")) {
                                return statement;
                            }

                            try {
                                Object value;

                                if (name.equals("close")) {

                                    value = SqlLoggingDataSource.invoke(
                                            result, method, args);

                                } else {

                                    long fetchStart = System.nanoTime();

                                    try {
                                        value = SqlLoggingDataSource.invoke(
                                                result, method, args);
                                    } finally {
                                        execution.fetchNanos +=
                                                System.nanoTime()
                                                        - fetchStart;
                                    }
                                }

                                if (name.equals("next")) {

                                    if (Boolean.TRUE.equals(value)) {
                                        execution.rows++;
                                    } else {
                                        execution.finish(
                                                execution.rows, null);
                                    }

                                } else if (name.equals("close")) {
                                    execution.finish(
                                            execution.rows, null);
                                }

                                return value;

                            } catch (Throwable error) {
                                execution.finish(null, error);
                                throw error;
                            }
                        });

                return wrapped;
            }

            private void finishPending() {

                if (current != null) {
                    current.finish(
                            wrapped == null ? null : current.rows,
                            null);
                }

                current = null;
                wrapped = null;
                raw = null;
            }
        }

        return (Statement) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{type},
                new Handler());
    }

    private static boolean isExecution(String name) {

        return switch (name) {
            case "execute",
                 "executeQuery",
                 "executeUpdate",
                 "executeLargeUpdate",
                 "executeBatch",
                 "executeLargeBatch" -> true;
            default -> false;
        };
    }

    private record SqlDetails(String operation, String sql) {}

    private static SqlDetails details(String sql) {
        return new SqlDetails(
                verb(sql),
                SqlLogText.mask(sql));
    }

    private static String verb(String sql) {

        var match = VERB.matcher(sql);

        return match.find()
                ? match.group(1).toUpperCase(Locale.ROOT)
                : null;
    }

    private static Long nonnegative(long count) {
        return count < 0 ? null : count;
    }

    private static Long sum(long[] counts) {

        long total = 0;

        for (long count : counts) {

            if (count < 0 || total > Long.MAX_VALUE - count) {
                return null;
            }

            total += count;
        }

        return total;
    }

    private static Object invoke(
            Object target,
            Method method,
            Object[] args) throws Throwable {

        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException ex) {
            throw ex.getCause();
        }
    }

    private static final class Execution {

        private final SqlDetails sqlDetails;
        private final Long sqlSequence = SqlLogSequence.next();
        private final String sqlId = MDC.get(RepositorySqlContext.KEY);

        private final IntegrationLog.Context context =
                IntegrationLog.Context.capture();

        private final long start = System.nanoTime();

        private long elapsedMs = -1;
        private long fetchNanos;
        private boolean hasResultSet;
        private long rows;
        private boolean logged;

        private Execution(SqlDetails sqlDetails) {
            this.sqlDetails = sqlDetails;
        }

        void executionFinished() {
            elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - start);
        }

        void finish(Long count, Throwable error) {

            if (logged) {
                return;
            }

            logged = true;

            if (elapsedMs < 0) {
                executionFinished();
            }

            var fields = new LinkedHashMap<String, Object>();

            fields.put("sqlId", sqlId);
            fields.put("sql",
                    sqlDetails == null ? null : sqlDetails.sql());
            fields.put("sqlSequence", sqlSequence);
            fields.put("operation",
                    sqlDetails == null ? null : sqlDetails.operation());
            fields.put("rows", count);
            fields.put("result",
                    error == null ? "success" : "failure");

            fields.put("sqlState",
                    error instanceof SQLException sql
                            && sql.getSQLState() != null
                            && sql.getSQLState().matches("[0-9A-Z]{5}")
                            ? sql.getSQLState()
                            : null);

            fields.put("elapsedMs", elapsedMs);

            fields.put("fetchElapsedMs",
                    hasResultSet
                            ? TimeUnit.NANOSECONDS.toMillis(fetchNanos)
                            : null);

            IntegrationLog.Level level =
                    error != null
                            ? IntegrationLog.Level.ERROR
                            : elapsedMs >= SLOW_MS
                            ? IntegrationLog.Level.WARN
                            : IntegrationLog.Level.INFO;

            IntegrationLog.emit(
                    IntegrationLog.DB_LOGGER,
                    "db",
                    level,
                    context,
                    fields);
        }
    }
}
