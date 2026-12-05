package ctu.project.duricare.testing;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.postgresql.PGConnection;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Executes before Spring/JPA or any fixture connection. No fallback to the dev datasource.
 */
public class TestDatabaseGuard
        implements
            ExecutionCondition,
            ApplicationContextInitializer<ConfigurableApplicationContext> {
    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        if (System.getenv("IOTLAB_TEST_DB_URL") == null || System.getenv("IOTLAB_TEST_DB_URL").isBlank()) {
            String reason = "SKIP database integration: IOTLAB_TEST_DB_URL is not configured; shared dev DB is forbidden";
            if (context.getTestMethod().isEmpty()) {
                System.out.println(reason);
            }
            return ConditionEvaluationResult.disabled(reason);
        }
        validateConfigured();
        return ConditionEvaluationResult.enabled("Separate test datasource validated");
    }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        validateConfigured();
        String configuredDev = context.getEnvironment().getProperty("spring.datasource.url");
        rejectDevUrl(System.getenv("IOTLAB_TEST_DB_URL"), configuredDev);
        TestPropertyValues.of("spring.datasource.url=" + System.getenv("IOTLAB_TEST_DB_URL"),
                "spring.datasource.username=" + required("IOTLAB_TEST_DB_USERNAME"),
                "spring.datasource.password=" + required("IOTLAB_TEST_DB_PASSWORD"),
                "spring.datasource.driver-class-name=org.postgresql.Driver", "admin.seed-enabled=false",
                "knowledge.ingest-on-startup=false", "agentic-alert.initial-delay-ms=86400000",
                "refresh-token-cleanup.initial-delay-ms=86400000", "iotlab.health-notify=false",
                "iotlab.poll-interval-ms=86400000", "iotlab.run-log-prune-initial-delay-ms=86400000",
                "spring.ai.vectorstore.qdrant.initialize-schema=false").applyTo(context.getEnvironment());
    }

    public static Connection connection() throws SQLException {
        validateConfigured();
        var connection = DriverManager.getConnection(System.getenv("IOTLAB_TEST_DB_URL"),
                required("IOTLAB_TEST_DB_USERNAME"), required("IOTLAB_TEST_DB_PASSWORD"));
        connection.unwrap(PGConnection.class).setPrepareThreshold(0);
        return connection;
    }

    public static void validateConfigured() {
        String test = required("IOTLAB_TEST_DB_URL");
        databaseIdentity(test);
        rejectDevUrl(test, System.getenv("DB_URL"));
        rejectDevUrl(test, System.getenv("SPRING_DATASOURCE_URL"));
        rejectDevUrl(test, System.getProperty("spring.datasource.url"));
        // spring-dotenv may supply dev settings even when the process has no DB_URL.
        Path dotenv = Path.of(".env");
        if (Files.exists(dotenv)) {
            try {
                for (String line : Files.readAllLines(dotenv)) {
                    if (line.stripLeading().matches("(?:DB_URL|SPRING_DATASOURCE_URL)\\s*=.*")) {
                        String value = line.substring(line.indexOf('=') + 1).strip();
                        if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                                || (value.startsWith("'") && value.endsWith("'")))) {
                            value = value.substring(1, value.length() - 1);
                        }
                        rejectDevUrl(test, value);
                    }
                }
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot validate dev datasource exclusion");
            }
        }
    }

    public static void rejectDevUrl(String test, String dev) {
        if (dev != null && !dev.isBlank() && databaseIdentity(test).equals(databaseIdentity(dev))) {
            throw new IllegalStateException(
                    "TEST_DATABASE_IS_DEV: test datasource must be a separate database; no connection was opened");
        }
    }

    private static String databaseIdentity(String jdbc) {
        try {
            if (!jdbc.startsWith("jdbc:postgresql://")) {
                throw new IllegalArgumentException();
            }
            URI uri = URI.create(jdbc.substring(5));
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (Set.of("localhost", "127.0.0.1", "[::1]").contains(host)) {
                host = "loopback";
            }
            if (uri.getPath() == null || uri.getPath().length() < 2) {
                throw new IllegalArgumentException();
            }
            return host + ":" + (uri.getPort() < 0 ? 5432 : uri.getPort()) + uri.getPath().replaceAll("/+$", "");
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Invalid PostgreSQL datasource URL; details redacted");
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing separate test setting " + name);
        }
        return value;
    }
}
