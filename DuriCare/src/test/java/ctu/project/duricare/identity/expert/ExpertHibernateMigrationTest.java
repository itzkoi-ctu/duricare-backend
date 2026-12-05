package ctu.project.duricare.identity.expert;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers the actual Hibernate-first path, not a hand-written approximation of its schema.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {"spring.profiles.active=local",
        "spring.jpa.hibernate.ddl-auto=validate", "jwt.allow-ephemeral-key=true", "admin.seed-enabled=false",
        "knowledge.ingest-on-startup=false", "iotlab.enabled=false", "agentic-alert.initial-delay-ms=86400000",
        "refresh-token-cleanup.initial-delay-ms=86400000", "iotlab.run-log-prune-initial-delay-ms=86400000",
        "spring.ai.vectorstore.qdrant.initialize-schema=false"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExpertHibernateMigrationTest {
    // This test deliberately constructs a bare Hibernate fixture, never a deployable configuration.
    static final String SCHEMA = "test_be001_hibernate_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void schema(DynamicPropertyRegistry registry) throws Exception {
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute("CREATE SCHEMA " + SCHEMA);
        }
        HistoricalJpaFixture.model(SCHEMA, true);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
    }

    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;
    @MockitoBean
    AgentChatService chat;
    @MockitoBean
    WeatherService weather;
    @MockitoBean
    VectorStore vectorStore;
    @MockitoBean
    QdrantClient qdrant;

    @Test
    void explicitUpgradeAfterHibernateCreatesTablesIsRepeatableAndAddsMissingGuards() throws Exception {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_trigger WHERE tgrelid=?::regclass AND NOT tgisinternal",
                Long.class, SCHEMA + ".expert_profile")).isZero();
        String upgrade = new String(
                Objects.requireNonNull(getClass().getResourceAsStream("/db/expert-phase1a.sql")).readAllBytes(),
                StandardCharsets.UTF_8).replace("__SCHEMA__", SCHEMA);
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute(upgrade);
            statement.execute(upgrade);
        }
        // This invariant concerns the three EXPERT guards, not other modules in the current model fixture.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND t.tgname IN ('expert_profile_account_guard','expert_account_role_guard','expert_audit_append_only') AND NOT t.tgisinternal AND t.tgenabled='O'",
                Long.class, SCHEMA)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE n.nspname=? AND c.contype='f' AND c.conrelid IN (?::regclass,?::regclass) AND c.convalidated",
                Long.class, SCHEMA, SCHEMA + ".expert_profile", SCHEMA + ".expert_status_audit")).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT has_table_privilege('anon',?,'SELECT,INSERT,UPDATE,DELETE')",
                Boolean.class, SCHEMA + ".expert_profile")).isFalse();
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (!SCHEMA.matches("test_be001_hibernate_[a-f0-9]{32}")) {
            throw new IllegalStateException("Unsafe fixture schema");
        }
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }
}
