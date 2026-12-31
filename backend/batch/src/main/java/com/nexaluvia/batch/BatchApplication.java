package com.nexaluvia.batch;

import com.nexaluvia.batch.archive.ArchiveOptions;
import com.nexaluvia.batch.archive.LogArchiveJob;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.nexaluvia.core.CoreModule;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import tools.jackson.databind.json.JsonMapper;

@SpringBootApplication(scanBasePackageClasses = {BatchApplication.class, CoreModule.class})
public class BatchApplication {

    private static final Logger LOG = LoggerFactory.getLogger(BatchApplication.class);

    public static void main(String[] args) {
        System.exit(execute(args));
    }

    private static int execute(String[] args) {
        ArchiveOptions options;
        try {
            options = ArchiveOptions.parse(args, LocalDate.now(ArchiveOptions.JST));
        } catch (IllegalArgumentException ex) {
            LOG.error("B0005 invalid or unsupported batch arguments");
            return 9;
        }
        LOG.info("B0001 BT0018 start");
        try {
            if ("true".equals(System.getenv("NEXALUVIA_LOCAL_BATCH"))) {
                return executeLocal(options);
            }
            String environment = required("NEXALUVIA_ENV");
            if (!java.util.Set.of("dev", "test", "stg", "prod").contains(environment)) {
                throw new IllegalArgumentException("Invalid environment");
            }
            var awsConfig = ClientOverrideConfiguration.builder().apiCallTimeout(Duration.ofMinutes(5))
                    .apiCallAttemptTimeout(Duration.ofMinutes(2)).build();
            try (var db = connect(awsConfig);
                    var logs = CloudWatchLogsClient.builder().overrideConfiguration(awsConfig).build();
                    var s3 = S3Client.builder().overrideConfiguration(awsConfig).build()) {
                return new LogArchiveJob(logs, s3, environment, required("NEXALUVIA_LOGS_BUCKET"),
                        required("NEXALUVIA_OPLOGS_BUCKET"), options).run(db);
            }
        } catch (Exception ex) {
            LOG.error("B0009 BT0018 failed: {}", ex.getClass().getSimpleName());
            return 9;
        }
    }

    private static int executeLocal(ArchiveOptions options) throws SQLException {
        var endpoint = URI.create("http://localstack:4566");
        // Dummy emulator credentials, never the default AWS credential provider chain.
        var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"));
        var config = ClientOverrideConfiguration.builder().apiCallTimeout(Duration.ofSeconds(30))
                .apiCallAttemptTimeout(Duration.ofSeconds(10)).build();
        try (var db = DriverManager.getConnection("jdbc:postgresql://postgres:5432/nexaluvia?sslmode=disable",
                    "ec_migration", required("LOCAL_DB_PASSWORD"));
                var logs = CloudWatchLogsClient.builder().endpointOverride(endpoint).region(Region.AP_NORTHEAST_1)
                    .credentialsProvider(credentials).overrideConfiguration(config).build();
                var s3 = S3Client.builder().endpointOverride(endpoint).region(Region.AP_NORTHEAST_1)
                    .credentialsProvider(credentials).forcePathStyle(true).overrideConfiguration(config).build()) {
            return new LogArchiveJob(logs, s3, "local", "nexaluvia-local-logs", "nexaluvia-local-oplogs", options)
                    .run(db);
        }
    }

    private static Connection connect(ClientOverrideConfiguration awsConfig) throws SQLException {
        String host = required("NEXALUVIA_DATABASE_HOST");
        String dbName = required("NEXALUVIA_BATCH_DB_NAME");
        String username = required("NEXALUVIA_BATCH_DB_USER");
        String arn = required("NEXALUVIA_BATCH_DB_SECRET_ARN");
        if (!host.matches("[A-Za-z0-9.-]+") || !dbName.matches("[A-Za-z0-9_]+")
                || !arn.matches("arn:aws:secretsmanager:ap-northeast-1:[0-9]{12}:secret:[A-Za-z0-9/_+=.@-]+")) {
            throw new IllegalArgumentException("Invalid database configuration");
        }
        String url = "jdbc:postgresql://" + host + ":5432/" + dbName
                + "?sslmode=verify-full&sslrootcert=/opt/certs/global-bundle.pem&connectTimeout=10";
        try (var secrets = SecretsManagerClient.builder().overrideConfiguration(awsConfig).build()) {
            for (int attempt = 0; attempt < 2; attempt++) {
                var response = secrets.getSecretValue(b -> b.secretId(arn).versionStage("AWSCURRENT"));
                var secret = JsonMapper.builder().build().readTree(response.secretString());
                if (!host.equals(secret.path("host").asText()) || !dbName.equals(secret.path("dbname").asText())
                        || !username.equals(secret.path("username").asText())
                        || !"postgres".equals(secret.path("engine").asText())
                        || secret.path("port").asInt(5432) != 5432 || secret.path("password").asText().isBlank()) {
                    throw new IllegalArgumentException("Invalid database secret");
                }
                try {
                    return DriverManager.getConnection(url, username, secret.path("password").asText());
                } catch (SQLException ex) {
                    if (attempt == 1 || !"28P01".equals(ex.getSQLState())) {
                        throw ex;
                    }
                    // Rotation may have completed between reading the secret and opening a connection.
                }
            }
        }
        throw new SQLException("Database connection failed");
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing batch configuration");
        }
        return value;
    }
}
