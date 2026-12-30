package com.nexaluvia.batch.archive;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilterLogEventsRequest;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import tools.jackson.databind.json.JsonMapper;

/** BT0018: one session owns the advisory lock; never delete source data. */
public final class LogArchiveJob {

    private static final Logger LOG = LoggerFactory.getLogger(LogArchiveJob.class);
    private static final List<String> GROUPS = List.of("www/access", "www/app", "admin/access", "admin/app",
            "api/access", "api/app", "api/external", "api/db", "batch/app", "batch/external", "batch/db", "aurora/postgresql");
    private final CloudWatchLogsClient logs;
    private final S3Client s3;
    private final String environment;
    private final String logsBucket;
    private final String operationBucket;
    private final ArchiveOptions options;
    private final Instant deadline;
    private final JsonMapper json = JsonMapper.builder().build();

    public LogArchiveJob(CloudWatchLogsClient logs, S3Client s3, String environment,
            String logsBucket, String operationBucket, ArchiveOptions options) {
        this.logs = logs;
        this.s3 = s3;
        this.environment = environment;
        this.logsBucket = logsBucket;
        this.operationBucket = operationBucket;
        this.options = options;
        this.deadline = Instant.now().plusSeconds(options.timeoutMinutes() * 60L);
    }

    public int run(Connection db) throws SQLException {
        db.setAutoCommit(true);
        if (!lock(db)) {
            LOG.info("B0004 BT0018 already running");
            return 0;
        }
        long runId = begin(db);
        int processed = 0;
        int result = 9;
        try {
            for (String group : GROUPS) {
                String source = group.equals("aurora/postgresql")
                        ? "/aws/rds/cluster/ec-" + environment + "/postgresql"
                        : "/ec/" + environment + "/" + group;
                processed = Math.addExact(processed, archive(logsBucket, group, writer -> cloudWatch(source, writer)));
            }
            processed = Math.addExact(processed, archive(operationBucket, "operation", writer -> operationLogs(db, writer)));
            result = 0;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            LOG.error("B0009 BT0018 interrupted");
        } catch (SQLException ex) {
            LOG.error("B0006 BT0018 database failure: {}", ex.getSQLState());
        } catch (Exception ex) {
            // Do not print potentially sensitive log content, SQL values, or object names.
            LOG.error("B0009 BT0018 archive failed: {}", ex.getClass().getSimpleName());
        } finally {
            finish(db, runId, processed, result);
        }
        LOG.info("B0002 BT0018 ended, code={}, count={}", result, processed);
        return result;
    }

    private boolean lock(Connection db) throws SQLException {
        try (var ps = db.prepareStatement("SELECT pg_try_advisory_lock(hashtext(?))")) {
            ps.setString(1, "BT0018");
            try (var rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private long begin(Connection db) throws SQLException {
        db.setAutoCommit(false);
        try (var stale = db.prepareStatement("""
                UPDATE ec.batch_runs SET status_code='90', ended_at=CURRENT_TIMESTAMP,
                version=version+1, updated_at=CURRENT_TIMESTAMP, updated_by='BT0018'
                WHERE batch_id='BT0018' AND status_code='10'
                """);
                var start = db.prepareStatement("""
                INSERT INTO ec.batch_runs(batch_id,started_at,status_code,created_by,updated_by)
                VALUES('BT0018',CURRENT_TIMESTAMP,'10','BT0018','BT0018') RETURNING run_id
                """)) {
            stale.executeUpdate();
            try (var rs = start.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);
                db.commit();
                return id;
            }
        } catch (SQLException ex) {
            db.rollback();
            throw ex;
        } finally {
            db.setAutoCommit(true);
        }
    }

    private void finish(Connection db, long runId, int count, int result) throws SQLException {
        try (var ps = db.prepareStatement("""
                UPDATE ec.batch_runs SET status_code=?, ended_at=CURRENT_TIMESTAMP, processed_count=?,
                error_count=?, version=version+1, updated_at=CURRENT_TIMESTAMP, updated_by='BT0018'
                WHERE run_id=? AND status_code='10'
                """)) {
            ps.setString(1, result == 0 ? "20" : "90");
            ps.setInt(2, count);
            ps.setInt(3, result == 0 ? 0 : 1);
            ps.setLong(4, runId);
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Batch history was not updated");
            }
        }
        // Closing the owning connection also releases this session-level lock on failure.
        try (var ps = db.prepareStatement("SELECT pg_advisory_unlock(hashtext(?))")) {
            ps.setString(1, "BT0018");
            ps.executeQuery().close();
        }
    }

    private void checkDeadline() throws IOException {
        if (!Instant.now().isBefore(deadline)) {
            throw new IOException("Archive deadline exceeded");
        }
    }

    private int cloudWatch(String group, BufferedWriter writer) throws IOException {
        long start = options.targetDate().atStartOfDay(ArchiveOptions.JST).toInstant().toEpochMilli();
        long end = options.targetDate().plusDays(1).atStartOfDay(ArchiveOptions.JST).toInstant().toEpochMilli();
        int count = 0;
        var request = FilterLogEventsRequest.builder().logGroupName(group).startTime(start).endTime(end - 1).build();
        for (var page : logs.filterLogEventsPaginator(request)) {
            checkDeadline();
            for (var event : page.events()) {
                // Preserve original event text (including embedded newlines) in one reversible JSON record.
                writer.write(json.writeValueAsString(Map.of("timestamp", event.timestamp(),
                        "logStreamName", event.logStreamName(), "message", event.message())));
                writer.newLine();
                count = Math.incrementExact(count);
            }
        }
        return count;
    }

    private int operationLogs(Connection db, BufferedWriter writer) throws SQLException, IOException {
        db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        db.setAutoCommit(false);
        try (var count = db.prepareStatement("SELECT count(*) FROM ec.operation_logs WHERE operated_at>=? AND operated_at<?");
                var rows = db.prepareStatement("""
                SELECT row_to_json(o)::text FROM ec.operation_logs o
                WHERE operated_at>=? AND operated_at<? ORDER BY operation_log_id
                """)) {
            for (var statement : List.of(count, rows)) {
                statement.setObject(1, OffsetDateTime.of(options.targetDate().atStartOfDay(), java.time.ZoneOffset.ofHours(9)));
                statement.setObject(2, OffsetDateTime.of(options.targetDate().plusDays(1).atStartOfDay(), java.time.ZoneOffset.ofHours(9)));
                statement.setQueryTimeout(options.timeoutMinutes() * 60);
            }
            rows.setFetchSize(1000);
            int expected;
            try (var rs = count.executeQuery()) {
                rs.next();
                expected = Math.toIntExact(rs.getLong(1));
            }
            int written = 0;
            try (var rs = rows.executeQuery()) {
                while (rs.next()) {
                    checkDeadline();
                    writer.write(rs.getString(1));
                    writer.newLine();
                    written = Math.incrementExact(written);
                }
            }
            if (written != expected) {
                throw new IOException("Operation log source count mismatch");
            }
            db.commit();
            return written;
        } catch (SQLException | IOException | RuntimeException ex) {
            db.rollback();
            throw ex;
        } finally {
            db.setAutoCommit(true);
        }
    }

    @FunctionalInterface
    private interface Exporter {
        int write(BufferedWriter writer) throws SQLException, IOException;
    }

    private int archive(String bucket, String prefix, Exporter exporter) throws IOException, SQLException, InterruptedException {
        String key = prefix + "/" + options.datePath() + "/logs.jsonl.gz";
        for (int attempt = 0; attempt < 2; attempt++) {
            checkDeadline();
            Path file = Files.createTempFile("bt0018-", ".gz");
            try {
                int expected;
                try (var writer = new BufferedWriter(new OutputStreamWriter(
                        new GZIPOutputStream(Files.newOutputStream(file)), StandardCharsets.UTF_8))) {
                    expected = exporter.write(writer);
                }
                s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key)
                        .contentType("application/gzip").build(), RequestBody.fromFile(file));
                try (var remote = s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
                        var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(remote), StandardCharsets.UTF_8))) {
                    long actual = 0;
                    while (reader.readLine() != null) {
                        checkDeadline();
                        actual++;
                    }
                    if (expected == actual) {
                        return expected;
                    }
                }
            } finally {
                Files.deleteIfExists(file);
            }
            if (attempt == 0) {
                Thread.sleep(30_000);
            }
        }
        LOG.error("B1801 BT0018 archive count mismatch");
        throw new IOException("Archive count mismatch");
    }
}
