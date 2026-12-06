package ctu.project.duricare.notification;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.DeliveryAttempt;
import ctu.project.duricare.notification.dto.NotificationDtos.LinkCreated;
import ctu.project.duricare.notification.dto.NotificationInput;
import ctu.project.duricare.notification.dto.NotificationModels.TelegramResult;
import ctu.project.duricare.notification.dto.ZoneNotification;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationDeliveryRepository;
import ctu.project.duricare.notification.repository.NotificationRepository;
import ctu.project.duricare.notification.service.NotificationAccess;
import ctu.project.duricare.notification.service.NotificationBotService;
import ctu.project.duricare.notification.service.NotificationPolicy;
import ctu.project.duricare.notification.service.NotificationService;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Shared fixture only; each test owns one validated disposable schema. */
@ExtendWith(TestDatabaseGuard.class)
abstract class NotificationDatabaseFixture {
    protected String schema;
    protected JdbcTemplate jdbc;
    protected TransactionTemplate tx;
    protected NotificationRepository store;
    protected NotificationDeliveryRepository deliveries;
    protected NotificationService service;
    protected NotificationBotService bot;
    protected NotificationPolicy policy;
    protected CurrentUserContext context;
    protected static final Instant NOW = Instant.parse("2026-12-06T03:00:00Z");
    protected static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    protected long update;

    @BeforeEach
    void prepare() throws Exception {
        TestDatabaseGuard.validateConfigured();
        schema = "nz_test_" + UUID.randomUUID().toString().replace("-", "");
        var ds = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA " + schema);
        try (var connection = ds.getConnection(); var statement = connection.createStatement()) {
            statement.execute("SET search_path TO " + schema + ";"
                    + "CREATE TABLE app_user(id bigint PRIMARY KEY,email text UNIQUE,role text,farm_id bigint,"
                    + "enabled boolean,owner_auth_version bigint NOT NULL DEFAULT 0);"
                    + "CREATE TABLE zone(id bigint PRIMARY KEY,code text,farm_id bigint);"
                    + "CREATE TABLE alert(id bigint PRIMARY KEY,zone_id bigint REFERENCES zone(id),source text,"
                    + "message text,created_at timestamptz,resolved boolean);"
                    + "SET duricare.notification_zone_expansion='EXPLICITLY_APPROVED'");
            statement.execute(Files.readString(Path.of("tools/sql/notification-zone-expand.sql")));
        }
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        tx.setTimeout(8);
        store = new NotificationRepository(jdbc, schema);
        deliveries = new NotificationDeliveryRepository(store);
        var properties = new NotificationProperties(true, false, "TEST_bot", "TEST_ONLY_WEBHOOK_SECRET_1234567890");
        policy = new NotificationPolicy(properties, store);
        policy.initialize();
        context = mock(CurrentUserContext.class);
        var access = new NotificationAccess(context, store);
        service = new NotificationService(store, access, policy, properties, tx, CLOCK);
        bot = new NotificationBotService(store, access, service, policy, tx, CLOCK);
        sql("INSERT INTO app_user(id,email,role,farm_id,enabled) VALUES "
                + "(1,'admin@test.invalid','ADMIN',NULL,true),(2,'owner-a@test.invalid','OWNER',10,true),"
                + "(3,'owner-b@test.invalid','OWNER',20,true),(4,'expert@test.invalid','EXPERT',NULL,true)");
        sql("INSERT INTO zone VALUES(101,'TEST-A',10),(102,'TEST-B',20),(103,'TEST-A2',10)");
        owner();
    }

    @AfterEach
    void cleanupOnlyOwnedSchema() {
        if (jdbc != null && schema != null && schema.matches("nz_test_[a-f0-9]{32}")) {
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    protected void owner() {
        when(context.requireOperationalUser())
                .thenReturn(new CurrentUserContext.Identity("owner-a@test.invalid", Role.OWNER, 10L, false));
    }

    protected void admin() {
        when(context.requireOperationalUser())
                .thenReturn(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false));
    }

    protected void sql(String statement) {
        jdbc.execute("SET search_path TO " + schema + ";" + statement);
    }
    protected long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + store.table(table), Long.class);
    }
    protected byte[] message(long chat, String text, long id) {
        return ("{\"update_id\":" + id + ",\"message\":{\"chat\":{\"id\":" + chat
                + ",\"type\":\"private\"},\"from\":{\"id\":" + chat + "},\"text\":\"" + text + "\"}}")
                .getBytes(StandardCharsets.UTF_8);
    }

    protected byte[] callback(long chat, String payload, long id) {
        return ("{\"update_id\":" + id + ",\"callback_query\":{\"id\":\"TEST\",\"from\":{\"id\":" + chat
                + "},\"message\":{\"chat\":{\"id\":" + chat + ",\"type\":\"private\"}}," + "\"data\":\"" + payload
                + "\"}}").getBytes(StandardCharsets.UTF_8);
    }

    protected LinkCreated candidate(long chat) {
        var link = service.createLink();
        String command = "/start " + link.deepLink().substring(link.deepLink().indexOf("dc_"));
        bot.receive(message(chat, command, ++update));
        return link;
    }

    protected void link(long chat) {
        var link = candidate(chat);
        service.confirm(link.intentId(), 1, Long.parseLong(service.intent(link.intentId()).expectedBindingVersion()));
    }

    protected void subscribe() {
        link(1002);
        service.subscribe(101, 0, true, false);
    }

    protected ZoneNotification alert(long id, String kind) {
        jdbc.update("INSERT INTO " + store.table("alert") + " VALUES(?,101,?,'TEST only public alert',?,false)", id,
                kind, Timestamp.from(NOW.plusSeconds(1)));
        return new ZoneNotification(id, 101L, 10L, kind, "TEST legacy");
    }

}
