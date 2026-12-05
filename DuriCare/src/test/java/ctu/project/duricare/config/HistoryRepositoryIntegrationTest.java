package ctu.project.duricare.config;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.persistence.EntityManager;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.conversation.dto.MessageResponse;
import ctu.project.duricare.assistant.conversation.entity.AgentConversation;
import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.repository.AgentConversationRepository;
import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.conversation.service.AgentConversationService;
import ctu.project.duricare.assistant.conversation.service.AgentMemory;
import ctu.project.duricare.assistant.conversation.service.AgentRateLimiter;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.service.SensorReadingQueryService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;

/**
 * JPA/repositories only: no Boot startup, schedulers, MQTT, AI, migrations or external services.
 */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HistoryRepositoryIntegrationTest {
    final String schema = "test_be002_" + UUID.randomUUID().toString().replace("-", "");
    final List<String> sql = new CopyOnWriteArrayList<>();
    LocalContainerEntityManagerFactoryBean factory;
    EntityManager em;
    SensorReadingRepository readings;
    ZoneRepository zones;
    AgentConversationRepository conversations;
    AgentMessageRepository messages;
    UserRepository users;
    Zone own;
    Sensor sensor;
    User user;
    User foreign;
    final Instant start = Instant.parse("2026-10-01T00:00:00Z");

    @BeforeAll
    void startJpaOnlyInGuardedTestDatabase() throws Exception {
        TestDatabaseGuard.validateConfigured();
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        var datasource = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(datasource);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare.alerting.entity",
                "ctu.project.duricare.assistant.conversation.dto", "ctu.project.duricare.assistant.conversation.entity",
                "ctu.project.duricare.assistant.conversation.repository",
                "ctu.project.duricare.assistant.conversation.service", "ctu.project.duricare.care.entity",
                "ctu.project.duricare.farm.entity", "ctu.project.duricare.identity.controller",
                "ctu.project.duricare.identity.dto", "ctu.project.duricare.identity.entity",
                "ctu.project.duricare.identity.exception", "ctu.project.duricare.identity.repository",
                "ctu.project.duricare.identity.security", "ctu.project.duricare.identity.service",
                "ctu.project.duricare.telemetry.entity");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy",
                "hibernate.session_factory.statement_inspector", (StatementInspector) value -> {
                    sql.add(value);
                    return value;
                }));
        factory.afterPropertiesSet();
    }

    @BeforeEach
    void fixture() {
        em = Objects.requireNonNull(factory.getObject()).createEntityManager();
        em.getTransaction().begin();
        var repositories = new JpaRepositoryFactory(em);
        readings = repositories.getRepository(SensorReadingRepository.class);
        zones = repositories.getRepository(ZoneRepository.class);
        conversations = repositories.getRepository(AgentConversationRepository.class);
        messages = repositories.getRepository(AgentMessageRepository.class);
        users = repositories.getRepository(UserRepository.class);
        var farm = Farm.builder().name("TEST-BE002-farm").build();
        em.persist(farm);
        own = Zone.builder().code("TEST-BE002-own").farm(farm).build();
        em.persist(own);
        sensor = new Sensor();
        sensor.setZone(own);
        sensor.setType(SensorType.TEMPERATURE);
        em.persist(sensor);
        user = account("TEST-be002-admin@example.invalid");
        foreign = account("TEST-be002-foreign@example.invalid");
        em.flush();
        sql.clear();
    }

    @Test
    void allFourSensorQueriesLimitInSqlPreserveInclusiveBoundsAndChronologicalTies() {
        var late = reading(sensor, start.plusSeconds(2));
        var early = reading(sensor, start);
        var sameTime = reading(sensor, start);
        var otherZone = Zone.builder().code("TEST-BE002-other").farm(own.getFarm()).build();
        em.persist(otherZone);
        var otherSensor = new Sensor();
        otherSensor.setZone(otherZone);
        otherSensor.setType(SensorType.TEMPERATURE);
        em.persist(otherSensor);
        reading(otherSensor, start);
        var humidity = new Sensor();
        humidity.setZone(own);
        humidity.setType(SensorType.HUMIDITY);
        em.persist(humidity);
        reading(humidity, start);
        em.flush();
        em.clear();
        sql.clear();
        var page = PageRequest.of(0, 2);
        for (var result : List.of(readings.findApiHistory(own.getCode(), SensorType.TEMPERATURE, page),
                readings.findApiHistoryFrom(own.getCode(), SensorType.TEMPERATURE, start, page),
                readings.findApiHistoryTo(own.getCode(), SensorType.TEMPERATURE, start, page),
                readings.findApiHistoryBetween(own.getCode(), SensorType.TEMPERATURE, start, start, page))) {
            assertThat(result).extracting(SensorReading::getId).containsExactly(early.getId(), sameTime.getId());
        }
        assertBoundedSql("sensor_reading", 4);
        sql.clear();
        var complete = readings.findApiHistoryBetween(own.getCode(), SensorType.TEMPERATURE, start,
                start.plusSeconds(2), PageRequest.of(0, 4));
        assertThat(complete).extracting(SensorReading::getId).containsExactly(early.getId(), sameTime.getId(),
                late.getId());
        // PostgreSQL timestamps have microsecond precision; use a representable exclusive offset.
        assertThat(readings.findApiHistoryFrom(own.getCode(), SensorType.TEMPERATURE, start.plusNanos(1000), page))
                .extracting(SensorReading::getId).containsExactly(late.getId());
    }

    @Test
    void realSensorServiceRejectsSentinelAndReturnsCompleteArrayAtConfiguredCap() {
        reading(sensor, start);
        reading(sensor, start.plusSeconds(1));
        reading(sensor, start.plusSeconds(2));
        em.flush();
        em.clear();
        sql.clear();
        var service = new SensorReadingQueryService(mock(SensorRepository.class), readings, zones,
                new ApiHistoryLimits(30, 2, 2, 2));
        assertThatThrownBy(() -> service.getReadings(own.getCode(), SensorType.TEMPERATURE, null, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
        assertBoundedSql("sensor_reading", 1);
        var result = service.getReadings(own.getCode(), SensorType.TEMPERATURE, start, start.plusSeconds(1));
        assertThat(result).hasSize(2);
        assertThat(result).extracting(r -> r.recordAt()).containsExactly(start, start.plusSeconds(1));
        assertThat(em.createQuery("select count(r) from SensorReading r", Long.class).getSingleResult()).isEqualTo(3);
    }

    @Test
    void conversationListLimitsInSqlAndOnlyCurrentUserRowsCountTowardOverflow() {
        var older = conversation(user, start);
        var newer = conversation(user, start.plusSeconds(1));
        conversation(foreign, start.plusSeconds(2));
        conversation(foreign, start.plusSeconds(3));
        em.flush();
        em.clear();
        sql.clear();
        assertThat(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(user.getId(), PageRequest.of(0, 2)))
                .extracting(AgentConversation::getId).containsExactly(newer.getId(), older.getId());
        assertBoundedSql("agent_conversation", 1);
        var identity = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        try (var scope = identity
                .withIdentity(new CurrentUserContext.Identity(user.getEmail(), Role.ADMIN, null, false))) {
            assertThat(agentService(identity).list()).hasSize(2);
            conversation(em.find(User.class, user.getId()), start.plusSeconds(5));
            em.flush();
            assertThatThrownBy(() -> agentService(identity).list()).isInstanceOf(ResponseStatusException.class);
        }
    }

    @Test
    void messageSqlIsBoundedAndIdOrderedWithOwned404BeforeHistoryLookup() {
        var c = conversation(user, start);
        var other = conversation(foreign, start);
        var first = message(c, AgentMessage.Role.USER);
        var second = message(c, AgentMessage.Role.ASSISTANT);
        var third = message(c, AgentMessage.Role.USER);
        message(other, AgentMessage.Role.USER);
        em.flush();
        em.clear();
        sql.clear();
        assertThat(messages.findByConversation_IdOrderByIdAsc(c.getId(), PageRequest.of(0, 2)))
                .extracting(AgentMessage::getId).containsExactly(first.getId(), second.getId());
        assertBoundedSql("agent_message", 1);
        var identity = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        try (var scope = identity
                .withIdentity(new CurrentUserContext.Identity(user.getEmail(), Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> agentService(identity).messages(c.getId()))
                    .isInstanceOf(ResponseStatusException.class);
            sql.clear();
            assertThatThrownBy(() -> agentService(identity).messages(other.getId()))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThat(sql).noneMatch(s -> s.contains("from " + schema + ".agent_message"));
            em.remove(em.find(AgentMessage.class, third.getId()));
            em.flush();
            assertThat(agentService(identity).messages(c.getId())).extracting(MessageResponse::id)
                    .containsExactly(first.getId(), second.getId());
        }
    }

    private AgentConversationService agentService(CurrentUserContext identity) {
        return new AgentConversationService(conversations, messages, users, identity, zones,
                mock(AgentChatService.class), new AgentMemory(6, 12000), new AgentRateLimiter(10), new ObjectMapper(),
                new ApiHistoryLimits(30, 2, 2, 2));
    }

    private void assertBoundedSql(String table, int count) {
        var selects = sql.stream().filter(s -> s.contains("from " + schema + "." + table)).toList();
        assertThat(selects).hasSize(count).allSatisfy(s -> assertThat(s).contains("fetch first ? rows only"));
    }

    private User account(String email) {
        var u = new User();
        u.setEmail(email);
        u.setRole(Role.ADMIN);
        u.setPasswordHash("TEST-not-a-login-hash");
        em.persist(u);
        return u;
    }

    private SensorReading reading(Sensor target, Instant at) {
        var r = new SensorReading();
        r.setSensor(target);
        r.setRecordAt(at);
        r.setValue(27.0);
        r.setSource("IOTLAB");
        em.persist(r);
        return r;
    }

    private AgentConversation conversation(User owner, Instant at) {
        var c = new AgentConversation();
        c.setUser(owner);
        c.setTitle("TEST-BE002-conversation");
        c.setCreatedAt(at);
        c.setUpdatedAt(at);
        em.persist(c);
        return c;
    }

    private AgentMessage message(AgentConversation conversation, AgentMessage.Role role) {
        var m = new AgentMessage();
        m.setConversation(conversation);
        m.setRole(role);
        m.setContent("TEST-BE002-message");
        m.setCreatedAt(start);
        em.persist(m);
        return m;
    }

    @AfterEach
    void rollbackSyntheticFixtures() {
        if (em != null && em.isOpen()) {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            em.close();
        }
    }

    @AfterAll
    void dropOnlyTaskSchema() throws Exception {
        if (factory != null && factory.getObject() != null) {
            factory.destroy();
        }
        if (!schema.matches("test_be002_[a-f0-9]{32}")) {
            throw new IllegalStateException("Unsafe fixture schema");
        }
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
