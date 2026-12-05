package ctu.project.duricare.knowledge.governance;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Actual bare-Hibernate tables, not tables created by the SQL script before Hibernate starts.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {"spring.profiles.active=local",
        "spring.jpa.hibernate.ddl-auto=validate", "jwt.allow-ephemeral-key=true", "admin.seed-enabled=false",
        "knowledge.ingest-on-startup=false", "iotlab.enabled=false",
        "spring.ai.vectorstore.qdrant.initialize-schema=false", "spring.ai.google.genai.api-key=TEST-placeholder",
        "spring.ai.google.genai.embedding.api-key=TEST-placeholder", "spring.ai.deepseek.api-key=TEST-placeholder",
        "mqtt.broker-url=tcp://127.0.0.1:1884", "mqtt.topic-filter=durian/+/sensors"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class KnowledgeHibernateMigrationTest {
    // This test deliberately constructs a bare Hibernate fixture, never a deployable configuration.
    static final String SCHEMA = "test_gov001_hibernate_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void schema(DynamicPropertyRegistry registry) throws Exception {
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("CREATE SCHEMA " + SCHEMA);
        }
        HistoricalJpaFixture.model(SCHEMA, true);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    GovernanceSchemaCheck readiness;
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
    void bareHibernateRequiresExplicitUpgradeAndThenPassesTheSameReadinessContract() throws Exception {
        assertThatThrownBy(readiness::requireReady).isInstanceOf(GovernanceException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_trigger WHERE tgrelid=?::regclass AND NOT tgisinternal",
                Long.class, SCHEMA + ".knowledge_source")).isZero();
        var snapshot = jdbc.queryForList(
                "SELECT c.relname AS table_name,x.conname,pg_get_constraintdef(x.oid,true) AS definition FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname LIKE 'knowledge_%' ORDER BY c.relname,x.conname",
                SCHEMA);
        var output = Path.of("target/gov-001");
        Files.createDirectories(output);
        Files.writeString(output.resolve("hibernate-first-catalog.json"),
                JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(snapshot));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            for (String file : List.of("expert-phase1a.sql", "knowledge-phase1b1.sql", "knowledge-phase1b1.sql")) {
                String sql = new String(
                        Objects.requireNonNull(getClass().getResourceAsStream("/db/" + file)).readAllBytes(),
                        StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
                s.execute(sql);
            }
        }
        readiness.requireReady();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND NOT t.tgisinternal AND t.tgname LIKE 'kg_%'",
                Long.class, SCHEMA)).isEqualTo(8);
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (!SCHEMA.matches("test_gov001_hibernate_[a-f0-9]{32}")) {
            throw new IllegalStateException("Unsafe fixture schema");
        }
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }
}
