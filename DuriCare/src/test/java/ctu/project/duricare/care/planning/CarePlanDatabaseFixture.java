package ctu.project.duricare.care.planning;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.zaxxer.hikari.HikariDataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CareEligibilityService;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanAcceptanceService;
import ctu.project.duricare.care.planning.service.CarePlanAccess;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CarePlanService;
import ctu.project.duricare.care.planning.service.CareProfileService;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;
import ctu.project.duricare.care.planning.service.NutritionLedgerService;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(TestDatabaseGuard.class)
abstract class CarePlanDatabaseFixture {
    protected static final Instant NOW = Instant.parse("2026-12-07T03:00:00Z");
    protected String schema;
    protected JdbcTemplate jdbc;
    protected CarePlanRepository repository;
    protected CurrentUserContext users;
    protected CarePlanService service;
    protected UUID profile;
    protected UUID cycle;
    private HikariDataSource pooledDatasource;
    protected final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @BeforeEach
    void setup() throws Exception {
        TestDatabaseGuard.validateConfigured();
        schema = "ccp_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = System.getenv("IOTLAB_TEST_DB_URL");
        var base = new JdbcTemplate(new DriverManagerDataSource(url, System.getenv("IOTLAB_TEST_DB_USERNAME"),
                System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        base.execute("CREATE SCHEMA " + schema);
        // Reuse a bounded pool within this owned schema; thousands of short-lived catalog connections
        // otherwise exhaust Windows ephemeral ports before the assertions can run.
        pooledDatasource = new HikariDataSource();
        pooledDatasource.setJdbcUrl(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema);
        pooledDatasource.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
        pooledDatasource.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        pooledDatasource.setMaximumPoolSize(6);
        pooledDatasource.setMinimumIdle(0);
        pooledDatasource.setPoolName("TEST-" + schema);
        var datasource = pooledDatasource;
        jdbc = new JdbcTemplate(datasource);
        jdbc.execute("CREATE TABLE farm(id bigint PRIMARY KEY);"
                + "CREATE TABLE zone(id bigint PRIMARY KEY,farm_id bigint REFERENCES farm(id),code text UNIQUE);"
                + "CREATE TABLE app_user(id bigint PRIMARY KEY,email text UNIQUE,role text,farm_id bigint,"
                + "owner_auth_version bigint,enabled boolean);"
                + "CREATE TABLE tree(id bigint PRIMARY KEY,zone_id bigint REFERENCES zone(id),variety text,"
                + "planting_date date,growth_stage text);"
                + "CREATE TABLE care_log(id bigserial PRIMARY KEY,zone_id bigint REFERENCES zone(id),tree_id bigint,"
                + "action_type varchar(255),note varchar(255),perform_by varchar(255),performed_at timestamptz);"
                + "INSERT INTO farm VALUES(4),(5);" + "INSERT INTO zone VALUES(12,4,'TEST-CCP'),(13,5,'TEST-FOREIGN');"
                + "INSERT INTO app_user VALUES(3,'admin@test.invalid','ADMIN',NULL,0,true),"
                + "(7,'owner@test.invalid','OWNER',4,0,true),(8,'expert@test.invalid','EXPERT',NULL,0,true);"
                + "INSERT INTO tree VALUES(1,12,'TEST-VARIETY','2025-01-01','KIEN_THIET_CO_BAN');");
        String role = System.getenv("IOTLAB_TEST_DB_USERNAME");
        assertThat(role).matches("[A-Za-z_][A-Za-z0-9_]*");
        jdbc.execute("SET duricare.care_plan_migration='CCP-EXPAND-1';" + "SET duricare.care_plan_runtime_role='" + role
                + "';" + Files.readString(Path.of("src/main/resources/db/crop-care-plan-001.sql")));
        repository = new CarePlanRepository(jdbc, schema);
        users = new CurrentUserContext(new ZoneScopeLookup() {
            public Optional<Long> findFarmIdByCode(String code) {
                return jdbc.query("SELECT farm_id FROM zone WHERE code=?", (r, n) -> r.getLong(1), code).stream()
                        .findFirst();
            }
            public Optional<String> findCodeById(Long id) {
                return jdbc.query("SELECT code FROM zone WHERE id=?", (r, n) -> r.getString(1), id).stream()
                        .findFirst();
            }
        });
        service = service(new TransactionTemplate(new DataSourceTransactionManager(datasource)), true);
        repository.requireSchema();
    }

    protected CarePlanService service(TransactionTemplate tx, boolean enabled) {
        var calculator = new FertilizerDoseCalculator();
        var rules = new CareRuleService(repository, references -> true, clock); // explicit isolated knowledge-port fake
        var ledger = new NutritionLedgerService(repository);
        var drafts = new CareDraftService(repository, rules, calculator, clock);
        return new CarePlanService(repository, new CarePlanAccess(users, repository),
                new CarePlanSettings(enabled, false), tx, new CareProfileService(repository, calculator, clock), drafts,
                new CarePlanAcceptanceService(repository, drafts, rules, ledger, calculator),
                new CareExecutionService(repository, ledger, calculator, rules, clock),
                new CareEligibilityService(repository, rules, clock), clock, rules);
    }

    @AfterEach
    void cleanupOwnedSchema() {
        SecurityContextHolder.clearContext();
        try {
            if (jdbc != null && schema != null && schema.matches("ccp_test_[a-f0-9]{32}")) {
                TestDatabaseGuard.validateConfigured();
                jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        } finally {
            if (pooledDatasource != null) {
                pooledDatasource.close();
            }
        }
    }

    protected void setupCycle() {
        var p = obj().put("expectedVersion", "0").put("treeCount", "10").put("variety", "TEST-VARIETY")
                .put("plantingDate", "2025-01-01").put("growthStage", "KIEN_THIET_CO_BAN")
                .put("homogeneousConfirmed", true);
        p.set("evidenceRefs", CareCommandCodec.JSON.createArrayNode().add("TEST human declaration"));
        profile = UUID.fromString(execute(command("SET_PROFILE", p)).get("result").get("profileRevisionId").asString());
        var c = obj().put("expectedCycleVersion", "0").put("profileRevisionId", profile.toString())
                .put("startDate", "2026-01-01").put("endDate", "2027-01-01").put("knownNoApplications", true)
                .put("reviewedHistoryEpoch", "0");
        c.set("effectiveApplications", CareCommandCodec.JSON.createArrayNode());
        cycle = UUID.fromString(execute(command("RECONCILE_CYCLE", c)).get("result").get("cycleId").asString());
    }

    protected JsonNode draft(String kind, UUID rule) {
        var task = obj().put("kind", kind).put("title", "TEST kiểm tra vườn").put("scheduledDate", "2026-12-07");
        task.putNull("ruleEventId");
        task.putNull("note");
        var payload = obj().put("planId", UUID.randomUUID().toString()).put("expectedPlanVersion", "0")
                .put("expectedCycleVersion", cycleVersion()).put("profileRevisionId", profile.toString())
                .put("title", "TEST calendar").put("windowStart", "2026-12-07").put("windowEnd", "2026-12-30");
        if (rule == null) {
            payload.putNull("ruleRevisionId");
        } else {
            payload.put("ruleRevisionId", rule.toString());
        }
        payload.set("proposedTasks", CareCommandCodec.JSON.createArrayNode().add(task));
        return execute(command("SAVE_DRAFT", payload));
    }

    protected JsonNode activate(JsonNode draft) {
        var payload = draft.get("result");
        return execute(command("ACTIVATE_PLAN",
                obj().put("planId", payload.get("planId").asString())
                        .put("expectedPlanVersion", payload.get("version").asString())
                        .put("expectedCycleVersion", payload.get("cycleVersion").asString())
                        .put("draftHash", payload.get("draftHash").asString()).put("reviewed", true)));
    }

    protected void complete(UUID task) {
        var p = obj().put("taskId", task.toString()).put("expectedTaskVersion", "1")
                .put("expectedCycleVersion", cycleVersion()).put("performedAt", NOW.toString())
                .put("actualTreeCount", "10");
        p.set("actualProducts", CareCommandCodec.JSON.createArrayNode());
        p.putNull("note");
        execute(command("COMPLETE_TASK", p));
    }

    protected String cycleVersion() {
        return jdbc.queryForObject("SELECT version::text FROM ccp_cycle", String.class);
    }

    protected UUID taskId() {
        return jdbc.queryForObject("SELECT id FROM ccp_task ORDER BY id LIMIT 1", UUID.class);
    }

    protected long count(String table) {
        assertThat(table).matches("[a-z_]+");
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    protected CurrentUserContext.Scope owner() {
        return users.withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 4L, false));
    }

    protected static ObjectNode obj() {
        return CarePlanDocuments.object();
    }

    protected static ObjectNode command(String kind, JsonNode payload) {
        var command = obj().put("protocol", "CCP-1").put("operationId", UUID.randomUUID().toString()).put("farmId", "4")
                .put("zoneId", "12").put("kind", kind);
        command.set("payload", payload);
        return command;
    }

    protected JsonNode execute(JsonNode request) {
        return service.execute(CareCommandCodec.parse(request.toString().getBytes(StandardCharsets.UTF_8)));
    }
}
