package ctu.project.duricare.care.planning;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.sun.net.httpserver.HttpServer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.client.CareAiDeepSeekClient;
import ctu.project.duricare.care.planning.ai.client.CareAiModelClient;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.dto.CareAiView;
import ctu.project.duricare.care.planning.ai.repository.CareAiCatalog;
import ctu.project.duricare.care.planning.ai.repository.CareAiProposalRepository;
import ctu.project.duricare.care.planning.ai.service.CareAiAdoptionService;
import ctu.project.duricare.care.planning.ai.service.CareAiContextCollector;
import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiKnowledgePort;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic;
import ctu.project.duricare.care.planning.ai.service.CareAiProposalService;
import ctu.project.duricare.care.planning.ai.service.CareAiProtocol;
import ctu.project.duricare.care.planning.ai.service.CareAiWeatherPort;
import ctu.project.duricare.weather.dto.WeatherTypes;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.service.WeatherAggregator;
import ctu.project.duricare.weather.service.WeatherPlanner;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CarePlanReadModels;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CareAiPostgresTest extends CarePlanDatabaseFixture {
    private final AtomicInteger calls = new AtomicInteger();
    private boolean evidenceEligible = true;
    private int actorLimit = 5;
    private Runnable duringModel = () -> {
    };
    private ObjectNode candidate;
    private CareAiModelClient modelTransport;
    private CareAiKnowledgePort knowledge;

    @BeforeEach
    void aiSchema() throws Exception {
        jdbc.execute("SET duricare.care_ai_migration='CCPA-EXPAND-1';SET duricare.care_ai_runtime_role='"
                + System.getenv("IOTLAB_TEST_DB_USERNAME") + "';"
                + Files.readString(Path.of("src/main/resources/db/crop-care-ai-plan-001.sql")));
        jdbc.execute("CREATE TABLE sensor(id bigint PRIMARY KEY,zone_id bigint,type text,unit text);"
                + "CREATE TABLE sensor_reading(id bigint PRIMARY KEY,sensor_id bigint,value numeric,record_at timestamptz,"
                + "data_basis text,identity_assurance text,observed_unit text)");
        knowledge = new CareAiKnowledgePort() {
            public JsonNode retrieve(String stage, JsonNode references) {
                return CareCommandCodec.JSON.createArrayNode().add(obj().put("handle", "source-1")
                        .put("content", "TEST ONLY").set("reference", obj().put("fixture", "ISOLATED_KNOWLEDGE_FAKE")));
            }
            public <V> V admit(JsonNode references, Supplier<V> action) {
                if (!evidenceEligible) {
                    throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
                }
                return action.get();
            }
            public boolean eligible(JsonNode references) {
                assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isCurrentTransactionReadOnly()).isTrue();
                return evidenceEligible;
            }
        };
        candidate = CareAiTestData.output("FERTILIZE");
        CareAiCatalog.verify(repository);
    }

    private CareAiProposalService ai(boolean enabled) {
        return ai(enabled, clock, (farm, now) -> obj().put("status", "UNAVAILABLE"));
    }

    private CareAiProposalService ai(boolean enabled, Clock runtimeClock, CareAiWeatherPort weatherPort) {
        return ai(enabled, runtimeClock, weatherPort,
                new DataSourceTransactionManager(jdbc.getDataSource()));
    }

    private CareAiProposalService ai(boolean enabled, Clock runtimeClock, CareAiWeatherPort weatherPort,
            PlatformTransactionManager manager) {
        var rules = new CareRuleService(repository, references -> evidenceEligible, runtimeClock);
        var collector = new CareAiContextCollector(repository, rules, runtimeClock);
        var support = new CareAiAdoptionService(repository, collector, knowledge, new CareAiSettings(enabled, actorLimit),
                new CareDraftService(repository, rules, new FertilizerDoseCalculator(), runtimeClock), runtimeClock,
                weatherPort);
        service.aiSupport(support);
        return new CareAiProposalService(repository, users, new CareAiSettings(enabled, actorLimit),
                new CarePlanSettings(true, false), manager, collector,
                knowledge, weatherPort, (context, cancelled) -> {
                    calls.incrementAndGet();
                    if (modelTransport != null) {
                        return modelTransport.generate(context, cancelled);
                    }
                    duringModel.run();
                    return new CareAiModelClient.Reply("RETURNED", candidate.toString(), "ISOLATED-FAKE", 20L, 30L);
                }, runtimeClock);
    }


    @ParameterizedTest
    @ValueSource(strings = {"COMMIT", "ADOPT_ROLLBACK", "ACTIVATE_ROLLBACK", "CHANGED_WEATHER"})
    void jpaWeatherParticipationPreservesAdoptionAndActivationAtomicity(String scenario) throws Exception {
        try (var owner = owner()) {
            setupCycle();
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(jdbc.getDataSource());
            factory.setPackagesToScan("ctu.project.duricare.care.planning");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(java.util.Map.of("hibernate.hbm2ddl.auto", "none"));
            factory.afterPropertiesSet();
            try {
                var manager = new JpaTransactionManager(factory.getObject());
                service = service(new TransactionTemplate(manager), true);
                var weather = new WeatherDatabase(
                        jdbc.getDataSource(), schema, manager);

                assertThat(weather.tx(() -> weather.jdbc.queryForObject(
                        "SELECT current_setting('lock_timeout')", String.class))).isEqualTo("2s");
                var changed = new AtomicBoolean();
                CareAiWeatherPort port = (farm, capturedAt) -> {
                    if (!org.springframework.transaction.support.TransactionSynchronizationManager
                            .isActualTransactionActive()) {
                        return weather.tx(() -> obj().put("fixture", changed.get() ? "CHANGED" : "UNCHANGED"));
                    }
                    String transaction = jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class);
                    String operation = jdbc.queryForObject(
                            "SELECT current_setting('duricare.ccp_operation',true)", String.class);
                    var result = weather.tx(() -> obj().put("fixture", changed.get() ? "CHANGED" : "UNCHANGED"));
                    assertThat(jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class))
                            .isEqualTo(transaction);
                    assertThat(jdbc.queryForObject("SELECT current_setting('duricare.ccp_operation',true)",
                            String.class)).isEqualTo(operation);
                    return result;
                };
                candidate = CareAiTestData.output("INSPECT");
                var second = (ObjectNode) CareAiTestData.output("IRRIGATION_CHECK").at("/tasks/0").deepCopy();
                second.put("localId", "second");
                ((ArrayNode) candidate.get("tasks")).add(second);
                try (var ai = ai(true, clock, port, manager)) {
                    var request = request();
                    request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode()
                            .add("INSPECT").add("IRRIGATION_CHECK"));
                    var admitted = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
                    ai.tick();
                    var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
                    assertThat(view.state()).isEqualTo("VALIDATED_DRAFT");
                    long operations = count("ccp_operation");
                    var adopt = command("ADOPT_AI_PROPOSAL", adoptPayload(view));
                    if (scenario.equals("CHANGED_WEATHER")) {
                        changed.set(true);
                        assertThatThrownBy(() -> execute(adopt)).isInstanceOf(CareAiFailure.class);
                        assertThat(count("ccp_plan")).isZero();
                        assertThat(count("ccp_ai_adoption")).isZero();
                        assertThat(count("ccp_operation")).isEqualTo(operations);
                        return;
                    }
                    if (scenario.equals("ADOPT_ROLLBACK")) {
                        jdbc.execute("CREATE FUNCTION reject_adoption() RETURNS trigger LANGUAGE plpgsql AS $$"
                                + "BEGIN RAISE EXCEPTION 'TEST adoption rollback'; END $$;"
                                + "CREATE TRIGGER reject_adoption BEFORE INSERT ON ccp_ai_adoption "
                                + "FOR EACH ROW EXECUTE FUNCTION reject_adoption()");
                        assertThatThrownBy(() -> execute(adopt)).isInstanceOf(RuntimeException.class);
                        assertThat(count("ccp_plan")).isZero();
                        assertThat(count("ccp_plan_revision")).isZero();
                        assertThat(count("ccp_ai_adoption")).isZero();
                        assertThat(count("ccp_operation")).isEqualTo(operations);
                        assertThat(ai.read(4, 12, UUID.fromString(view.proposalId())).state())
                                .isEqualTo("VALIDATED_DRAFT");
                        return;
                    }
                    var receipt = execute(adopt);
                    assertThat(count("ccp_ai_adoption")).isEqualTo(1);
                    assertThat(execute(adopt)).isEqualTo(receipt);
                    assertThat(count("ccp_operation")).isEqualTo(operations + 1);
                    if (scenario.equals("ACTIVATE_ROLLBACK")) {
                        jdbc.execute("CREATE FUNCTION reject_task() RETURNS trigger LANGUAGE plpgsql AS $$"
                                + "BEGIN IF NEW.approved_payload->>'kind'='IRRIGATION_CHECK' THEN "
                                + "RAISE EXCEPTION 'TEST second task rollback'; END IF; RETURN NEW; END $$;"
                                + "CREATE TRIGGER reject_task BEFORE INSERT ON ccp_task "
                                + "FOR EACH ROW EXECUTE FUNCTION reject_task()");
                        assertThatThrownBy(() -> activate(receipt)).isInstanceOf(RuntimeException.class);
                        assertThat(count("ccp_task")).isZero();
                        assertThat(jdbc.queryForObject("SELECT state FROM ccp_plan", String.class)).isEqualTo("DRAFT");
                        assertThat(count("ccp_operation")).isEqualTo(operations + 1);
                        return;
                    }
                    activate(receipt);
                    assertThat(jdbc.queryForObject("SELECT state FROM ccp_plan", String.class)).isEqualTo("ACTIVE");
                    assertThat(count("ccp_task")).isEqualTo(2);
                    assertThat(count("ccp_operation")).isEqualTo(operations + 2);
                    assertThat(count("ccp_execution")).isZero();
                    assertThat(count("care_log")).isZero();
                    assertThat(calls.get()).isEqualTo(1);
                }
            } finally {
                factory.destroy();
            }
        }
    }


    @ParameterizedTest
    @ValueSource(strings = {"AT_END", "AFTER_END"})
    void cycleWindowIsRejectedBeforeAdmissionAndProviderReservation(String boundary) {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var request = request();
            String end = jdbc.queryForObject("SELECT end_date::text FROM ccp_cycle", String.class);
            // A window spanning the cycle's exclusive end must reject synchronously.
            request.put("windowStart", java.time.LocalDate.parse(end).minusDays(2).toString());
            request.put("windowEnd", boundary.equals("AFTER_END")
                    ? java.time.LocalDate.parse(end).plusDays(1).toString() : end);
            assertThatThrownBy(() -> ai.create(request.toString().getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(CareAiFailure.class).hasMessageContaining("CCPA_WINDOW_OUTSIDE_CYCLE");
            assertThat(count("ccp_ai_job")).isZero();
            assertThat(count("ccp_ai_attempt")).isZero();
            assertThat(calls.get()).isZero();
        }
    }

    @Test
    void configuredActorLimitAllowsOneExtraJobWithoutResetAndPreservesReplay() {
        try (var owner = owner()) {
            setupCycle();
            candidate = CareAiTestData.output("INSPECT");
            ObjectNode sixth = null;
            try (var ai = ai(true)) {
                assertThat(service.capabilities(4).at("/aiProposal/maxActorJobsPerUtcDay").asString()).isEqualTo("5");
                for (int i = 0; i < 5; i++) {
                    var request = request();
                    request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
                    ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
                    ai.tick();
                }
                sixth = request();
                sixth.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
                byte[] body = sixth.toString().getBytes(StandardCharsets.UTF_8);
                assertThatThrownBy(() -> ai.create(body)).isInstanceOf(CareAiFailure.class)
                        .hasMessageContaining("CCPA_BUDGET_EXHAUSTED");
                assertThat(count("ccp_ai_job")).isEqualTo(5);
            }
            actorLimit = 6;
            try (var ai = ai(true)) {
                assertThat(service.capabilities(4).at("/aiProposal/maxActorJobsPerUtcDay").asString()).isEqualTo("6");
                byte[] body = sixth.toString().getBytes(StandardCharsets.UTF_8);
                ai.create(body);
                ai.tick();
                assertThat(ai.create(body).replay()).isTrue();
                assertThat(count("ccp_ai_job")).isEqualTo(6);
                assertThat(count("ccp_ai_attempt")).isEqualTo(12);
                assertThat(calls.get()).isEqualTo(6);
                var seventh = request();
                seventh.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
                assertThatThrownBy(() -> ai.create(seventh.toString().getBytes(StandardCharsets.UTF_8)))
                        .isInstanceOf(CareAiFailure.class).hasMessageContaining("CCPA_BUDGET_EXHAUSTED");
            }
            actorLimit = 5;
            try (var off = ai(false)) {
                assertThat(off.create(sixth.toString().getBytes(StandardCharsets.UTF_8)).replay()).isTrue();
                assertThat(count("ccp_ai_job")).isEqualTo(6);
            }
        }
    }

    private ObjectNode request() {
        return CareAiTestData.request(
                jdbc.queryForObject("SELECT snapshot_hash FROM ccp_profile_revision LIMIT 1", String.class),
                cycleVersion());
    }

    @Test
    void numericPreviewReadPreservesJobHashesAttemptsAndSupportsAdmissionOff() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admission = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            assertThat(admission.proposal().prospectiveBudget()).isNull();
            ai.tick();
            UUID id = UUID.fromString(admission.proposal().proposalId());
            String before = jdbc.queryForObject("SELECT to_jsonb(j)::text FROM ccp_ai_job j WHERE proposal_id=?",
                    String.class, id);
            long attempts = count("ccp_ai_attempt");
            var first = ai.read(4, 12, id);
            assertThat(first.prospectiveBudget().status()).isEqualTo("READY");
            assertThat(first.prospectiveBudget().operation()).isEqualTo("ADOPT_DRAFT");
            assertThat(first.prospectiveBudget().ceilingBasis()).isEqualTo("UNBOUND_RULE");
            assertThat(first.prospectiveBudget().totals().candidateTotal().n()).isEqualTo("100");
            assertThat(ai.read(4, 12, id)).isEqualTo(first);
            try (var off = ai(false)) {
                assertThat(off.read(4, 12, id).prospectiveBudget().status()).isEqualTo("READY");
            }
            assertThat(jdbc.queryForObject("SELECT to_jsonb(j)::text FROM ccp_ai_job j WHERE proposal_id=?",
                    String.class, id)).isEqualTo(before);
            assertThat(count("ccp_ai_attempt")).isEqualTo(attempts);
            assertThat(calls.get()).isEqualTo(1);
            evidenceEligible = false;
            assertThat(ai.read(4, 12, id).prospectiveBudget().reason()).isEqualTo("CPB_EVIDENCE_UNAVAILABLE");
            assertThat(count("ccp_plan")).isZero();
        }
    }

    @Test
    void adoptedV2DraftPreviewUsesReadEligibilityAndImmutableDraftHash() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admission = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            var receipt = execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view)));
            UUID plan = UUID.fromString(receipt.at("/result/planId").asString());
            var read = service.plan(4, 12, plan);
            assertThat(read.at("/prospectiveBudget/status").asString()).isEqualTo("READY");
            assertThat(read.at("/prospectiveBudget/rule/schemaVersion").asString()).isEqualTo("CCP-ENVELOPE-2");
            assertThat(read.at("/revision/draft_hash").asString()).isEqualTo(receipt.at("/result/draftHash").asString());
            assertThat(count("ccp_task")).isZero();
            evidenceEligible = false;
            assertThat(service.plan(4, 12, plan).at("/prospectiveBudget/reason").asString())
                    .isEqualTo("CPB_EVIDENCE_UNAVAILABLE");
            assertThat(count("ccp_task")).isZero();
        }
    }

    private void rule() {
        var envelope = CareAiTestData.envelope();
        jdbc.update(
                "INSERT INTO ccp_rule_revision(id,rule_key,revision,artifact,artifact_hash,review_state,review_reference,valid_from,valid_until)"
                        + " VALUES(?,'TEST-ONLY',1,?::jsonb,?,'APPROVED','ISOLATED_FAKE_NOT_EXPERT_REVIEW','2026-01-01','2026-12-31')",
                UUID.fromString(CareAiTestData.RULE), envelope.toString(),
                CareAiProtocol.hash("CCP-ENVELOPE-2", envelope));
    }

    private ObjectNode adoptPayload(CareAiView view) {
        return obj().put("proposalId", view.proposalId()).put("expectedProposalVersion", view.version())
                .put("resultHash", view.resultHash()).put("contextHash", view.contextHash())
                .put("expectedCycleVersion", cycleVersion()).put("planId", UUID.randomUUID().toString())
                .put("expectedPlanVersion", "0");
    }

    private static Clock advancingClock(AtomicInteger ticks, ZoneId zone) {
        return new Clock() {
            public ZoneId getZone() {
                return zone;
            }
            public Clock withZone(ZoneId requestedZone) {
                return advancingClock(ticks, requestedZone);
            }
            public Instant instant() {
                return NOW.plusNanos(51040L * ticks.getAndIncrement());
            }
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNCHANGED", "CHANGED", "UNAVAILABLE"})
    void advancingClockWeatherRecheckUsesCapturedAnchorAndStillDetectsChangedForecast(String scenario) {
        var ticks = new AtomicInteger();
        var changed = new AtomicBoolean();
        var runningClock = advancingClock(ticks, ZoneOffset.UTC);
        var weatherAnchors = new ArrayList<Instant>();
        CareAiWeatherPort storedWeather = (farm, asOf) -> {
            weatherAnchors.add(asOf);
            var snapshot = obj().put("handle", "observation-weather")
                    .put("semantics", "STORED_FORECAST_NOT_OBSERVED_RAIN");
            if ("UNAVAILABLE".equals(scenario)) {
                return snapshot.put("status", "UNAVAILABLE");
            }
            var location = new WeatherTypes.Location(new UUID(0, 1), farm, 1, 0, 0, true);
            var point = new WeatherTypes.StoredValue(new UUID(0, 2), new UUID(0, 3), farm, 1,
                    WeatherTypes.Kind.FORECAST, WeatherTypes.Dataset.OPEN_METEO_FORECAST_V1,
                    WeatherTypes.Variable.precipitation, "mm", NOW.plusSeconds(3600), NOW.plusSeconds(7200),
                    "PRECEDING_HOUR", changed.get() ? BigDecimal.TEN : BigDecimal.ONE, "PRESENT",
                    NOW.minusSeconds(3600), null, "SYNTHETIC_TEST");
            var summary = WeatherAggregator.summarize(location, true, WeatherTypes.Kind.FORECAST,
                    WeatherPlanner.summary("FUTURE", 48, asOf, runningClock.instant()), asOf,
                    runningClock.instant(), List.of(point));
            snapshot.set("summary", CareCommandCodec.JSON.valueToTree(summary));
            return snapshot;
        };
        try (var owner = owner(); var ai = ai(true, runningClock, storedWeather)) {
            setupCycle();
            candidate = CareAiTestData.output("INSPECT");
            var request = request();
            request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            duringModel = () -> changed.set("CHANGED".equals(scenario));
            var admission = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            boolean forecastChanged = "CHANGED".equals(scenario);
            assertThat(view.state()).isEqualTo(forecastChanged ? "VALIDATION_FAILED" : "VALIDATED_DRAFT");
            assertThat(view.safeErrorCode()).isEqualTo(forecastChanged ? "CCPA_STALE_CONTEXT" : null);
            assertThat(weatherAnchors).hasSize(2);
            assertThat(weatherAnchors.get(0)).isEqualTo(weatherAnchors.get(1));
            assertThat(ticks.get()).isGreaterThan(2);
            assertThat(calls.get()).isEqualTo(1);
            assertThat(count("ccp_ai_attempt")).isEqualTo(2);
            assertThat(count("ccp_plan")).isZero();
            assertThat(count("ccp_task")).isZero();
            assertThat(count("ccp_execution")).isZero();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DURING_MODEL", "BEFORE_ADOPT", "BEFORE_ACTIVATE", "PREEXISTING_BACKFILL",
            "EIGHT_TYPES", "MANY_REPEATS"})
    void repeatedTelemetryDoesNotInvalidateUnchangedCareDecision(String phase) {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            candidate = CareAiTestData.output("INSPECT");
            seedObservation();
            if (phase.equals("PREEXISTING_BACKFILL")) {
                jdbc.update("INSERT INTO sensor_reading VALUES(1003,101,20,?,'SYNTHETIC_TEST',"
                        + "'ROUTING_ONLY','%',NULL,NULL,NULL)", Timestamp.from(NOW.minusSeconds(900)));
            }
            if (phase.equals("EIGHT_TYPES")) {
                for (int i = 0; i < 7; i++) {
                    String type = List.of("TEMPERATURE", "HUMIDITY", "SOIL_PH", "SOIL_EC", "SOIL_N", "SOIL_P", "SOIL_K")
                            .get(i);
                    jdbc.update("INSERT INTO sensor VALUES(?,12,?,'TEST-UNIT')", 200 + i, type);
                    jdbc.update("INSERT INTO sensor_reading VALUES(?,?,1,?,'SYNTHETIC_TEST',"
                            + "'ROUTING_ONLY','TEST-UNIT',NULL,NULL,NULL)", 2000 + i, 200 + i,
                            Timestamp.from(NOW.minusSeconds(300)));
                }
            }
            if (phase.equals("DURING_MODEL")) {
                duringModel = () -> repeatObservation("65.00");
            }
            var input = request();
            input.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            var admission = ai.create(input.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            assertThat(view.state()).isEqualTo("VALIDATED_DRAFT");
            if (phase.equals("BEFORE_ADOPT")) {
                repeatObservation("65.00");
            }
            var receipt = execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view)));
            String capturedContext = jdbc.queryForObject("SELECT context_document::text FROM ccp_ai_job", String.class);
            if (phase.equals("BEFORE_ACTIVATE") || phase.equals("PREEXISTING_BACKFILL")) {
                repeatObservation("65.00");
            } else if (phase.equals("EIGHT_TYPES")) {
                jdbc.update("INSERT INTO sensor_reading SELECT id+10000,sensor_id,value,?,data_basis,"
                        + "identity_assurance,observed_unit,source,source_assignment_id,source_stream_id"
                        + " FROM sensor_reading WHERE id=1002 OR id BETWEEN 2000 AND 2006",
                        Timestamp.from(NOW.minusSeconds(1)));
            } else if (phase.equals("MANY_REPEATS")) {
                jdbc.update("INSERT INTO sensor_reading SELECT 10000+i,101,65,?,'SYNTHETIC_TEST',"
                        + "'ROUTING_ONLY','%',NULL,NULL,NULL FROM generate_series(1,10000)i",
                        Timestamp.from(NOW.minusSeconds(1)));
            }
            activate(receipt);
            assertThat(jdbc.queryForObject("SELECT context_document::text FROM ccp_ai_job", String.class))
                    .isEqualTo(capturedContext);
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_plan", String.class)).isEqualTo("ACTIVE");
            assertThat(count("ccp_task")).isEqualTo(1);
            assertThat(count("ccp_execution")).isZero();
            assertThat(count("ccp_ai_attempt")).isEqualTo(2);
            assertThat(calls.get()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DURING_MODEL", "BEFORE_ADOPT", "VALUE", "INTERMEDIATE_VALUE", "LATE_BACKFILL",
            "UNIT", "OBSERVED_UNIT", "BASIS", "IDENTITY", "SENSOR", "SOURCE", "ASSIGNMENT", "STREAM",
            "ORIGINAL_MUTATED", "ORIGINAL_TIME", "ORIGINAL_REMOVED", "HISTORICAL_VALUE", "HISTORICAL_REMOVED",
            "NEW_TYPE", "PRECISION_VALUE", "AGED", "TTL"})
    void materialObservationChangeStillBlocksWithoutPartialTasksOrNewModelCall(String change) {
        var time = new AtomicReference<>(NOW);
        var runtimeClock = new Clock() {
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }
            public Clock withZone(ZoneId zone) {
                return this;
            }
            public Instant instant() {
                return time.get();
            }
        };
        try (var owner = owner(); var ai = ai(true, runtimeClock, (farm, now) -> obj().put("status", "UNAVAILABLE"))) {
            setupCycle();
            candidate = CareAiTestData.output("INSPECT");
            seedObservation();
            if (change.equals("PRECISION_VALUE")) {
                jdbc.execute("ALTER TABLE sensor_reading ALTER COLUMN value TYPE double precision USING value::double precision");
            }
            if (change.equals("AGED")) {
                jdbc.update("UPDATE sensor_reading SET record_at=? WHERE id=1001",
                        Timestamp.from(NOW.minusSeconds(4000)));
                jdbc.update("UPDATE sensor_reading SET record_at=? WHERE id=1002",
                        Timestamp.from(NOW.minusSeconds(3599)));
            }
            if (change.equals("DURING_MODEL")) {
                duringModel = () -> repeatObservation("20");
            }
            var input = request();
            input.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            var admission = ai.create(input.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            if (change.equals("DURING_MODEL")) {
                assertThat(view.state()).isEqualTo("VALIDATION_FAILED");
                assertThat(view.safeErrorCode()).isEqualTo("CCPA_STALE_CONTEXT");
            } else if (change.equals("BEFORE_ADOPT")) {
                repeatObservation("20");
                assertThatThrownBy(() -> execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))))
                        .hasMessage("CCPA_STALE_CONTEXT");
                assertThat(count("ccp_plan")).isZero();
            } else {
                var receipt = execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view)));
                if (change.equals("AGED")) {
                    time.set(NOW.plusSeconds(2));
                } else if (change.equals("TTL")) {
                    time.set(NOW.plusSeconds(1800));
                } else if (change.equals("ORIGINAL_MUTATED")) {
                    jdbc.update("UPDATE sensor_reading SET value=20 WHERE id=1002");
                } else if (change.equals("ORIGINAL_TIME")) {
                    jdbc.update("UPDATE sensor_reading SET record_at=? WHERE id=1002",
                            Timestamp.from(NOW.minusSeconds(301)));
                } else if (change.equals("HISTORICAL_VALUE")) {
                    jdbc.update("UPDATE sensor_reading SET value=20 WHERE id=1001");
                } else if (change.equals("HISTORICAL_REMOVED")) {
                    jdbc.update("DELETE FROM sensor_reading WHERE id=1001");
                } else if (change.equals("ORIGINAL_REMOVED")) {
                    jdbc.update("DELETE FROM sensor_reading WHERE id=1002");
                } else if (change.equals("NEW_TYPE")) {
                    jdbc.update("INSERT INTO sensor VALUES(102,12,'HUMIDITY','%')");
                    jdbc.update("INSERT INTO sensor_reading VALUES(1003,102,80,?,'SYNTHETIC_TEST','ROUTING_ONLY','%',NULL,NULL,NULL)",
                            Timestamp.from(NOW.minusSeconds(1)));
                } else {
                    repeatObservation(change.equals("VALUE") ? "20"
                            : change.equals("PRECISION_VALUE") ? "65.00000000000001" : "65");
                    switch (change) {
                        case "INTERMEDIATE_VALUE", "LATE_BACKFILL" -> {
                            jdbc.update("INSERT INTO sensor_reading VALUES(1004,101,20,?,'SYNTHETIC_TEST',"
                                    + "'ROUTING_ONLY','%',NULL,NULL,NULL)", Timestamp.from(NOW.minusSeconds(
                                            change.equals("LATE_BACKFILL") ? 900 : 200)));
                        }
                        case "UNIT" -> jdbc.update("UPDATE sensor SET unit='mg/kg' WHERE id=101");
                        case "OBSERVED_UNIT" -> jdbc.update("UPDATE sensor_reading SET observed_unit='mg/kg' WHERE id=1003");
                        case "BASIS" -> jdbc.update("UPDATE sensor_reading SET data_basis='UNSPECIFIED' WHERE id=1003");
                        case "IDENTITY" -> jdbc.update("UPDATE sensor_reading SET identity_assurance='UNVERIFIED' WHERE id=1003");
                        case "SOURCE" -> jdbc.update("UPDATE sensor_reading SET source='DIFFERENT' WHERE id=1003");
                        case "ASSIGNMENT" -> jdbc.update("UPDATE sensor_reading SET source_assignment_id=3 WHERE id=1003");
                        case "STREAM" -> jdbc.update("UPDATE sensor_reading SET source_stream_id=4 WHERE id=1003");
                        case "SENSOR" -> {
                            jdbc.update("INSERT INTO sensor VALUES(102,12,'SOIL_MOISTURE','%')");
                            jdbc.update("UPDATE sensor_reading SET sensor_id=102 WHERE id=1003");
                        }
                        default -> {
                        }
                    }
                }
                assertThatThrownBy(() -> activate(receipt)).hasMessage("CCPA_STALE_CONTEXT");
                assertThat(jdbc.queryForObject("SELECT state FROM ccp_plan", String.class)).isEqualTo("DRAFT");
                assertThat(count("ccp_operation")).isEqualTo(3); // profile, cycle and adoption only
            }
            assertThat(count("ccp_task")).isZero();
            assertThat(count("ccp_execution")).isZero();
            assertThat(count("ccp_ai_attempt")).isEqualTo(2);
            assertThat(calls.get()).isEqualTo(1);
        }
    }

    @Test
    void legacyFreshnessAnchorRemainsStrictAndIsNotSilentlyUpgraded() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            seedObservation();
            var collector = new CareAiContextCollector(repository,
                    new CareRuleService(repository, references -> true, clock), clock);
            var input = request();
            input.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            var legacy = collector.capture(12, input);
            legacy.remove("revalidation");
            legacy.put("factsHash", CareAiContextCollector.factsHash(legacy));
            collector.requireFresh(12, legacy, collector.capture(12, input));
            repeatObservation("65.00");
            assertThatThrownBy(() -> collector.requireFresh(12, legacy, collector.capture(12, input)))
                    .hasMessage("CCPA_STALE_CONTEXT");
            assertThat(legacy.has("revalidation")).isFalse();
        }
    }

    @Test
    void rollingWindowAdvanceKeepsOriginalStatisticsButHistoricalEditsStillBlock() {
        try (var owner = owner()) {
            setupCycle();
            seedObservation();
            jdbc.update("UPDATE sensor_reading SET record_at=? WHERE id=1001",
                    Timestamp.from(NOW.minusSeconds(7 * 86400 - 1)));
            var collector = new CareAiContextCollector(repository,
                    new CareRuleService(repository, references -> true, clock), clock);
            var input = request();
            input.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            var original = collector.capture(12, input);
            original.put("factsHash", CareAiContextCollector.factsHash(original));
            var before = original.deepCopy();
            var later = Clock.fixed(NOW.plusSeconds(2), ZoneOffset.UTC);
            var current = new CareAiContextCollector(repository,
                    new CareRuleService(repository, references -> true, later), later);
            var fresh = current.capture(12, input);
            assertThat(original.at("/observations/0/sevenDays/points").asString()).isEqualTo("2");
            assertThat(fresh.at("/observations/0/sevenDays/points").asString()).isEqualTo("1");
            current.requireFresh(12, original, fresh);
            assertThat(original).isEqualTo(before);
            jdbc.update("UPDATE sensor_reading SET value=20 WHERE id=1001");
            assertThatThrownBy(() -> current.requireFresh(12, original, current.capture(12, input)))
                    .hasMessage("CCPA_STALE_CONTEXT");
        }
    }

    private void seedObservation() {
        jdbc.execute("ALTER TABLE sensor_reading ADD COLUMN source text,ADD COLUMN source_assignment_id bigint,"
                + "ADD COLUMN source_stream_id bigint");
        jdbc.update("INSERT INTO sensor VALUES(101,12,'SOIL_MOISTURE','%')");
        jdbc.update("INSERT INTO sensor_reading VALUES(1001,101,55,?,'SYNTHETIC_TEST','ROUTING_ONLY','%',NULL,NULL,NULL)",
                Timestamp.from(NOW.minusSeconds(600)));
        jdbc.update("INSERT INTO sensor_reading VALUES(1002,101,65,?,'SYNTHETIC_TEST','ROUTING_ONLY','%',NULL,NULL,NULL)",
                Timestamp.from(NOW.minusSeconds(300)));
    }

    private void repeatObservation(String value) {
        jdbc.update("INSERT INTO sensor_reading SELECT max(id)+1,101,?,?,'SYNTHETIC_TEST','ROUTING_ONLY','%',NULL,NULL,NULL FROM sensor_reading",
                new BigDecimal(value), Timestamp.from(NOW.minusSeconds(1)));
    }

    @Test
    void proposalAdoptActivateAndReplayUseExistingReceiptsAtomically() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var request = request();
            var admission = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            assertThat(view.state()).isEqualTo("VALIDATED_DRAFT");
            assertThat(view.result().at("/evidence/0/handle").asString()).isEqualTo("source-1");
            assertThat(view.result().at("/inputBasis/profile/treeCount").asString()).isEqualTo("10");
            assertThat(view.result().at("/checks/humanReviewRequired").asBoolean()).isTrue();
            assertThat(calls.get()).isEqualTo(1);
            assertThat(count("ccp_task")).isZero();
            var adopt = command("ADOPT_AI_PROPOSAL", adoptPayload(view));
            var receipt = execute(adopt);
            assertThat(count("ccp_plan")).isEqualTo(1);
            assertThat(count("ccp_ai_adoption")).isEqualTo(1);
            assertThat(count("ccp_task")).isZero();
            assertThat(count("care_log")).isZero();
            assertThat(execute(adopt)).isEqualTo(receipt);
            assertThatThrownBy(() -> execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))))
                    .hasMessage("CCPA_ALREADY_ADOPTED");
            activate(receipt);
            assertThat(count("ccp_task")).isEqualTo(1);
            assertThat(count("ccp_execution")).isZero();
            assertThat(calls.get()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"localId", "extraField", "newline"})
    void invalidOutputIsDiagnosableWithoutRawContentRedispatchOrPartialPlan(String scenario) {
        var logger = (Logger) LoggerFactory.getLogger(CareAiOutputDiagnostic.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try (var owner = owner(); var ai = ai(true); var off = ai(false)) {
            setupCycle();
            candidate = CareAiTestData.output("INSPECT");
            var task = (ObjectNode) candidate.at("/tasks/0");
            if (scenario.equals("localId")) {
                task.put("localId", "1");
            } else if (scenario.equals("extraField")) {
                task.put("PRIVATE_UNKNOWN_PROPERTY", "PRIVATE_OUTPUT_SENTINEL");
            } else {
                task.put("reason", "PRIVATE_OUTPUT_SENTINEL\nPRIVATE_KB_PASSAGE");
            }
            var request = request();
            request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
            var admission = ai.create(body);
            UUID id = UUID.fromString(admission.proposal().proposalId());
            ai.tick();
            var result = ai.read(4, 12, id);
            assertThat(result.state())
                    .isEqualTo(scenario.equals("extraField") ? "VALIDATION_FAILED" : "INVALID_OUTPUT");
            assertThat(result.safeErrorCode()).isEqualTo(
                    scenario.equals("extraField") ? "CCPA_VALIDATION_FAILED" : "CCPA_INVALID_OUTPUT");
            assertThat(result.result()).isNull();
            assertThat(result.resultHash()).isNull();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ccp_ai_attempt WHERE status='RETURNED'",
                    Integer.class))
                    .isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT input_tokens FROM ccp_ai_attempt WHERE kind='COMPLETION'",
                    Long.class)).isEqualTo(20L);
            assertThat(jdbc.queryForObject("SELECT output_tokens FROM ccp_ai_attempt WHERE kind='COMPLETION'",
                    Long.class)).isEqualTo(30L);
            assertThat(off.create(body).replay()).isTrue();
            ai.tick();
            assertThat(calls.get()).isEqualTo(1);
            assertThat(count("ccp_ai_attempt")).isEqualTo(2);
            assertThat(count("ccp_plan")).isZero();
            assertThat(count("ccp_ai_adoption")).isZero();
            assertThat(count("ccp_execution")).isZero();
            assertThat(count("care_log")).isZero();
            assertThat(appender.list).hasSize(1);
            var event = appender.list.get(0);
            assertThat(event.getFormattedMessage()).contains("actorId=7", id.toString(), "epoch=", "reason=",
                    "field=", "taskIndex=0", CareCommandCodec.hash(candidate.toString()))
                    .doesNotContain("PRIVATE_OUTPUT_SENTINEL", "PRIVATE_KB_PASSAGE", "PRIVATE_UNKNOWN_PROPERTY");
            assertThat(event.getThrowableProxy()).isNull();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSPECT", "FERTILIZE"})
    void evidenceRevokedAfterValidOutputDoesNotMislabelItAsInvalidOutputInLogs(String kind) {
        var logger = (Logger) LoggerFactory.getLogger(CareAiOutputDiagnostic.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            if (kind.equals("FERTILIZE")) {
                rule();
            }
            candidate = CareAiTestData.output(kind);
            var request = request();
            request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add(kind));
            var admitted = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            duringModel = () -> evidenceEligible = false;
            ai.tick();
            assertThat(ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId())).state())
                    .isEqualTo(kind.equals("FERTILIZE") ? "VALIDATION_FAILED" : "BLOCKED_EVIDENCE");
            assertThat(appender.list).isEmpty();
            assertThat(count("ccp_plan")).isZero();
            assertThat(calls.get()).isEqualTo(1);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void exactReplayWorksWhenNewAdmissionOffAndBodyChangeConflicts() {
        try (var owner = owner(); var ai = ai(true); var off = ai(false)) {
            setupCycle();
            var request = request();
            ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            assertThat(off.create(request.toString().getBytes(StandardCharsets.UTF_8)).replay()).isTrue();
            request.put("objective", "CHANGED");
            assertThatThrownBy(() -> off.create(request.toString().getBytes(StandardCharsets.UTF_8)))
                    .hasMessage("CCPA_OPERATION_REUSE");
            assertThat(count("ccp_ai_job")).isEqualTo(1);
            assertThat(count("ccp_ai_attempt")).isZero();
        }
    }

    @Test
    void newAdmissionOffDoesNotCreateOrDispatch() {
        try (var owner = owner(); var ai = ai(false)) {
            setupCycle();
            assertThatThrownBy(() -> ai.create(request().toString().getBytes(StandardCharsets.UTF_8)))
                    .hasMessage("CCPA_DISABLED");
            ai.tick();
            assertThat(count("ccp_ai_job")).isZero();
            assertThat(calls.get()).isZero();
        }
    }

    @Test
    void noEnvelopeFailsBeforeEmbeddingAndCompletion() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            assertThat(ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId())).state())
                    .isEqualTo("BLOCKED_RULE");
            assertThat(calls.get()).isZero();
            assertThat(count("ccp_ai_attempt")).isZero();
        }
    }

    @Test
    void pendingCancellationIsActorScopedAndIdempotent() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            UUID id = UUID.fromString(admitted.proposal().proposalId());
            assertThat(ai.cancel(4, 12, id, 1).state()).isEqualTo("CANCELLED");
            assertThat(ai.cancel(4, 12, id, 1).state()).isEqualTo("CANCELLED");
            ai.tick();
            assertThat(calls.get()).isZero();
            try (var admin = users
                    .withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
                assertThatThrownBy(() -> ai.read(4, 12, id)).hasMessage("not_found");
            }
        }
    }

    @Test
    void lateSuccessfulResponseCannotPublishAfterCancel() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            UUID id = UUID.fromString(admitted.proposal().proposalId());
            duringModel = () -> ai.cancel(4, 12, id, Long.parseLong(ai.read(4, 12, id).version()));
            ai.tick();
            assertThat(ai.read(4, 12, id).state()).isEqualTo("CANCELLED");
            assertThat(jdbc.queryForObject("SELECT result_document IS NULL FROM ccp_ai_job", Boolean.class)).isTrue();
            assertThat(calls.get()).isEqualTo(1);
        }
    }

    @Test
    void sourceRevokedDuringGenerationCannotPublish() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            duringModel = () -> evidenceEligible = false;
            ai.tick();
            assertThat(ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId())).state())
                    .isIn("BLOCKED_EVIDENCE", "VALIDATION_FAILED");
            assertThat(count("ccp_plan")).isZero();
        }
    }

    @Test
    void changedHistoryRejectsAdoptionWithoutPartialPlanOrReceipt() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
            jdbc.update("INSERT INTO care_log(zone_id,action_type,performed_at) VALUES(12,'FERTILIZE',?)",
                    Timestamp.from(NOW));
            assertThatThrownBy(() -> execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))))
                    .isInstanceOf(RuntimeException.class);
            assertThat(count("ccp_plan")).isZero();
            assertThat(count("ccp_ai_adoption")).isZero();
            assertThat(count("ccp_operation")).isEqualTo(2);
        }
    }

    @Test
    void staleEpochCompareAndSetCannotPublish() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            var repo = new CareAiProposalRepository(repository);
            var old = repo.find(7, UUID.fromString(admitted.proposal().proposalId()), false).orElseThrow();
            ai.cancel(4, 12, UUID.fromString(admitted.proposal().proposalId()), 1);
            assertThatThrownBy(() -> ai.transaction(false, () -> {
                repo.transition(old, "CAPTURING", NOW, null, null, null);
                return null;
            })).hasMessage("CCPA_STALE_CONTEXT");
        }
    }

    @Test
    void actorConcurrentJobAndDailyBudgetAreDurable() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            for (int n = 0; n < 5; n++) {
                var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
                assertThatThrownBy(() -> ai.create(request().toString().getBytes(StandardCharsets.UTF_8)))
                        .hasMessage("CCPA_BUDGET_EXHAUSTED");
                ai.cancel(4, 12, UUID.fromString(admitted.proposal().proposalId()), 1);
            }
            assertThatThrownBy(() -> ai.create(request().toString().getBytes(StandardCharsets.UTF_8)))
                    .hasMessage("CCPA_BUDGET_EXHAUSTED");
            assertThat(count("ccp_ai_job")).isEqualTo(5);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"cpa_job_guard", "cpa_attempt_guard", "cpa_adoption_receipt", "cpa_adoption_immutable"})
    void disabledOrMissingCatalogGuardRejectsReadiness(String trigger) {
        String table = trigger.startsWith("cpa_adoption")
                ? "ccp_ai_adoption"
                : trigger.equals("cpa_attempt_guard") ? "ccp_ai_attempt" : "ccp_ai_job";
        jdbc.execute("ALTER TABLE " + table + " DISABLE TRIGGER " + trigger);
        assertThatThrownBy(() -> CareAiCatalog.verify(repository)).hasMessage("CCPA_SCHEMA_NOT_READY");
    }

    @Test
    void modifiedFunctionBodyRejectedByPinnedCatalog() {
        jdbc.execute(
                "CREATE OR REPLACE FUNCTION cpa_immutable_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NEW; END $$");
        assertThatThrownBy(() -> CareAiCatalog.verify(repository)).hasMessage("CCPA_SCHEMA_NOT_READY");
    }

    @Test
    void immutableJobScopeCannotBeChangedBySql() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            assertThatThrownBy(() -> jdbc.update("UPDATE ccp_ai_job SET farm_id=5,zone_id=13,version=version+1"))
                    .isInstanceOf(DataAccessException.class);
        }
    }

    @Test
    void oneAttemptReservationCannotBeReusedAfterCrash() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var admission = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            var repo = new CareAiProposalRepository(repository);
            var row = repo.find(7, UUID.fromString(admission.proposal().proposalId()), false).orElseThrow();
            ai.transaction(false, () -> {
                repo.reserveAttempt(row, "COMPLETION", NOW);
                return null;
            });
            assertThatThrownBy(() -> ai.transaction(false, () -> {
                repo.reserveAttempt(row, "COMPLETION", NOW);
                return null;
            })).hasMessage("CCPA_SCHEMA_NOT_READY");
            assertThat(count("ccp_ai_attempt")).isEqualTo(1);
        }
    }

    @Test
    void ledgerReadIsCompleteAndUnknownNeverBecomesZero() {
        try (var owner = owner()) {
            setupCycle();
            var ledger = service.context(4, 12).get("ledger");
            assertThat(ledger.get("status").asString()).isEqualTo("COMPLETE");
            jdbc.update("INSERT INTO care_log(zone_id,action_type,performed_at) VALUES(12,'FERTILIZE',?)",
                    Timestamp.from(NOW));
            ledger = service.context(4, 12).get("ledger");
            assertThat(ledger.get("status").asString()).isEqualTo("REVIEW_REQUIRED");
            assertThat(ledger.get("completedTotal").isNull()).isTrue();
            assertThat(ledger.get("reservedTotal").isNull()).isTrue();
        }
    }
    @Test
    void expiredResultIsNotAdoptableAndCleanupRetainsOnlyTombstone() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var originalRequest = request();
            var admitted = ai.create(originalRequest.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
            var future = Clock.fixed(NOW.plusSeconds(1801), ZoneOffset.UTC);
            var rules = new CareRuleService(repository, references -> true, future);
            var support = new CareAiAdoptionService(repository, new CareAiContextCollector(repository, rules, future),
                    knowledge, new CareAiSettings(false),
                    new CareDraftService(repository, rules, new FertilizerDoseCalculator(), future), future,
                    (farm, now) -> obj().put("status", "UNAVAILABLE"));
            service.aiSupport(support);
            assertThatThrownBy(() -> execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))))
                    .hasMessage("CCPA_EXPIRED");
            ai.transaction(false, () -> {
                new CareAiProposalRepository(repository).sweep(NOW.plusSeconds(86401));
                return null;
            });
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_ai_job", String.class)).isEqualTo("EXPIRED");
            assertThat(jdbc.queryForObject(
                    "SELECT canonical_request IS NULL AND request_document IS NULL AND context_document IS NULL"
                            + " AND result_document IS NULL AND request_hash IS NOT NULL AND result_hash IS NOT NULL FROM ccp_ai_job",
                    Boolean.class)).isTrue();
            assertThat(ai.create(originalRequest.toString().getBytes(StandardCharsets.UTF_8)).replay()).isTrue();
        }
    }

    @Test
    void adoptedDraftRetainsAnchorsWithoutCopyingPrivateModelContext() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
            var result = execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view)));
            var anchor = result.at("/result/snapshot/aiContext");
            assertThat(anchor.toString()).doesNotContain("TEST proposal", "TEST ONLY", "observations", "history",
                    "content");
            assertThat(anchor.get("sources")).hasSize(1);
            assertThat(count("ccp_task")).isZero();
        }
    }

    @Test
    void permissionAndOwnershipCheckedBeforeDisabledFlag() {
        try (var owner = owner(); var ai = ai(false)) {
            setupCycle();
            var input = request().put("farmId", "5").put("zoneId", "13");
            assertThatThrownBy(() -> ai.create(input.toString().getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(ForbiddenException.class);
            try (var expert = users
                    .withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
                assertThatThrownBy(() -> ai.read(4, 12, UUID.randomUUID())).isInstanceOf(ForbiddenException.class);
            }
        }
    }

    @Test
    void existingProposalMayBeAdoptedWithNewAdmissionOff() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var request = request();
            var admitted = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            try (var off = ai(false)) {
                var view = off.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
                assertThat(execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))).at("/result/state").asString())
                        .isEqualTo("DRAFT");
                assertThat(off.create(request.toString().getBytes(StandardCharsets.UTF_8)).replay()).isTrue();
            }
        }
    }

    @Test
    void correctionChainReturnsOnlyCurrentLeafForCorrectionsAndBudget() {
        try (var owner = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            UUID task = taskId();
            complete(task);
            UUID root = jdbc.queryForObject("SELECT id FROM ccp_execution", UUID.class);
            var actual = obj().put("executionId", root.toString()).put("expectedCycleVersion", cycleVersion())
                    .put("performedAt", NOW.toString()).put("actualTreeCount", "10").put("reason", "TEST correction");
            actual.set("actualProducts", CareCommandCodec.JSON.createArrayNode());
            actual.putNull("note");
            execute(command("CORRECT_EXECUTION", actual));
            var chain = service.executions(4, 12, task);
            assertThat(chain.get("entries")).hasSize(2);
            assertThat(chain.at("/entries/0/executionId").asString()).isEqualTo(root.toString());
            assertThat(chain.get("effectiveExecutionId")).isEqualTo(chain.at("/entries/1/executionId"));
            assertThat(chain.toString()).doesNotContain("owner@test.invalid", "expectedCycleVersion");
            assertThat(service.context(4, 12).at("/ledger/status").asString()).isEqualTo("COMPLETE");
        }
    }

    @Test
    void changedWeatherBetweenProposalAndAdoptionBlocksWithoutNewAiCall() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
            var rules = new CareRuleService(repository, references -> true, clock);
            service.aiSupport(new CareAiAdoptionService(repository,
                    new CareAiContextCollector(repository, rules, clock), knowledge, new CareAiSettings(true),
                    new CareDraftService(repository, rules, new FertilizerDoseCalculator(), clock), clock,
                    (farm, now) -> obj().put("status", "NEW_FORECAST")));
            assertThatThrownBy(() -> execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))))
                    .hasMessage("CCPA_STALE_CONTEXT");
            assertThat(count("ccp_plan")).isZero();
            assertThat(calls.get()).isEqualTo(1);
        }
    }

    @Test
    void globalBudgetLastSlotSerializesConcurrentAdmissions() throws Exception {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var repo = new CareAiProposalRepository(repository);
            ai.transaction(false, () -> {
                for (int i = 0; i < 49; i++) {
                    UUID id = UUID.randomUUID();
                    var request = request().put("operationId", id.toString());
                    repo.create(3, id, 4, 12, CareAiProtocol.hash("CCP-AI-REQUEST-1", request),
                            CareCommandCodec.canonical(request), request, NOW);
                    repo.cancel(repo.find(3, id, false).orElseThrow(), NOW);
                }
                return null;
            });
            jdbc.update("INSERT INTO app_user VALUES(9,'second@test.invalid','OWNER',4,0,true)");
            var pool = Executors.newFixedThreadPool(2);
            var latch = new CountDownLatch(1);
            try {
                var first = pool.submit(() -> {
                    try (var scope = owner()) {
                        latch.await();
                        try {
                            ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
                            return "ADMITTED";
                        } catch (CareAiFailure failure) {
                            return failure.getMessage();
                        }
                    }
                });
                var second = pool.submit(() -> {
                    try (var scope = users.withIdentity(
                            new CurrentUserContext.Identity("second@test.invalid", Role.OWNER, 4L, false))) {
                        latch.await();
                        try {
                            ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
                            return "ADMITTED";
                        } catch (CareAiFailure failure) {
                            return failure.getMessage();
                        }
                    }
                });
                latch.countDown();
                assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                        .containsExactlyInAnyOrder("ADMITTED", "CCPA_BUDGET_EXHAUSTED");
                assertThat(count("ccp_ai_job")).isEqualTo(50);
                assertThat(count("ccp_ai_attempt")).isZero();
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void operationReceiptFailureRollsBackDraftAdoptionAndJobStateTogether() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admission = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            jdbc.execute(
                    "CREATE FUNCTION test_receipt_failure() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'TEST_ONLY_RECEIPT_FAILURE'; END $$;"
                            + "CREATE TRIGGER test_receipt_failure BEFORE INSERT ON ccp_operation FOR EACH ROW EXECUTE FUNCTION test_receipt_failure()");
            assertThatThrownBy(() -> execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view))))
                    .hasMessage("CCP_STORE_UNAVAILABLE");
            assertThat(count("ccp_plan")).isZero();
            assertThat(count("ccp_ai_adoption")).isZero();
            assertThat(ai.read(4, 12, UUID.fromString(view.proposalId())).state()).isEqualTo("VALIDATED_DRAFT");
        }
    }

    @Test
    void sameBodyAndUuidConcurrentCallsAdmitOneDurableJob() throws Exception {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var bytes = request().toString().getBytes(StandardCharsets.UTF_8);
            var pool = Executors.newFixedThreadPool(2);
            try {
                var a = pool.submit(() -> {
                    try (var scope = owner()) {
                        return ai.create(bytes);
                    }
                });
                var b = pool.submit(() -> {
                    try (var scope = owner()) {
                        return ai.create(bytes);
                    }
                });
                assertThat(List.of(a.get(15, TimeUnit.SECONDS).replay(), b.get(15, TimeUnit.SECONDS).replay()))
                        .containsExactlyInAnyOrder(true, false);
                assertThat(count("ccp_ai_job")).isEqualTo(1);
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void expiredLeaseIsUnknownWithReservationRetainedAndNoAutomaticDispatch() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            var repo = new CareAiProposalRepository(repository);
            var hint = repo.find(7, UUID.fromString(admitted.proposal().proposalId()), false).orElseThrow();
            ai.transaction(false, () -> {
                assertThat(repo.claim(hint, NOW)).isTrue();
                repo.reserveAttempt(
                        repo.find(7, UUID.fromString(admitted.proposal().proposalId()), false).orElseThrow(),
                        "EMBEDDING", NOW);
                return null;
            });
            ai.transaction(false, () -> {
                repo.sweep(NOW.plusSeconds(121));
                return null;
            });
            ai.tick();
            assertThat(ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId())).state()).isEqualTo("UNKNOWN");
            assertThat(count("ccp_ai_attempt")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT status FROM ccp_ai_attempt", String.class)).isEqualTo("UNKNOWN");
            assertThat(calls.get()).isZero();
        }
    }

    @Test
    void objectiveNfcNormalizationAndTrimHaveStableReplayHash() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var request = request().put("objective", " " + Normalizer.normalize("Đề xuất", Form.NFD) + " ");
            var first = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            request.put("objective", "Đề xuất");
            assertThat(ai.create(request.toString().getBytes(StandardCharsets.UTF_8)).replay()).isTrue();
            assertThat(count("ccp_ai_job")).isEqualTo(1);
        }
    }

    @Test
    void newerSyntheticObservationInvalidatesOldGeneratedContext() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            jdbc.update("INSERT INTO sensor VALUES(1,12,'SOIL_N','mg/kg')");
            jdbc.update("INSERT INTO sensor_reading VALUES(1,1,80,?,'SYNTHETIC_TEST','ROUTING_ONLY','mg/kg')",
                    Timestamp.from(NOW));
            var admitted = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            duringModel = () -> jdbc.update(
                    "INSERT INTO sensor_reading VALUES(2,1,90,?,'SYNTHETIC_TEST','ROUTING_ONLY','mg/kg')",
                    Timestamp.from(NOW));
            ai.tick();
            assertThat(ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId())).state())
                    .isEqualTo("VALIDATION_FAILED");
            assertThat(count("ccp_plan")).isZero();
            assertThat(calls.get()).isEqualTo(1);
        }
    }

    @Test
    void v2ActualOutsideReviewedWindowIsRecordedTruthfullyAsNotValidated() {
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            rule();
            var admission = ai.create(request().toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admission.proposal().proposalId()));
            var receipt = execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view)));
            activate(receipt);
            var payload = obj().put("taskId", taskId().toString()).put("expectedTaskVersion", "1")
                    .put("expectedCycleVersion", cycleVersion()).put("performedAt", NOW.minusSeconds(86400).toString())
                    .put("actualTreeCount", "10");
            payload.set("actualProducts", receipt.at("/result/snapshot/tasks/0/products").deepCopy());
            payload.putNull("note");
            var completed = execute(command("COMPLETE_TASK", payload));
            assertThat(completed.at("/result/factualValidation").asString()).isEqualTo("REPORTED_NOT_VALIDATED");
            assertThat(count("ccp_execution")).isEqualTo(1);
            assertThat(count("care_log")).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"valid", "foreign", "example"})
    void actualHttpTwoTaskPipelineBindsEvidenceAndRejectsUnknownSecondTaskAtomically(String scenario) throws Exception {
        var requests = new AtomicInteger();
        var sentContext = new AtomicReference<JsonNode>();
        var logger = (Logger) LoggerFactory.getLogger(CareAiOutputDiagnostic.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            requests.incrementAndGet();
            var body = CareCommandCodec.JSON.readTree(exchange.getRequestBody().readAllBytes());
            String system = body.at("/messages/0/content").asString();
            var captured = CareCommandCodec.JSON.readTree(body.at("/messages/1/content").asString());
            sentContext.set(captured);
            String marker = "Server-generated binding: ";
            var binding = CareCommandCodec.JSON
                    .readTree(system.substring(system.lastIndexOf(marker) + marker.length()));
            assertThat(binding.at("/allowedEvidenceHandles/0").asString()).isEqualTo("source-1");
            assertThat(system).doesNotContain("EXAMPLE_HANDLE_ONLY", "2030-01-01");
            assertThat(body.has("tools")).isFalse();
            var output = CareAiTestData.output("INSPECT");
            var second = (ObjectNode) CareAiTestData.output("IRRIGATION_CHECK").at("/tasks/0").deepCopy();
            second.put("localId", "two");
            if (!scenario.equals("valid")) {
                second.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode()
                        .add(scenario.equals("example") ? "EXAMPLE_HANDLE_ONLY" : "source-999"));
            }
            ((ArrayNode) output.get("tasks")).add(second);
            var response = obj().put("model", "stand-in");
            response.set("usage", obj().put("prompt_tokens", 77).put("completion_tokens", 88));
            response.set("choices", CareCommandCodec.JSON.createArrayNode().add(obj().put("finish_reason", "stop")
                    .set("message", obj().put("content", output.toString()))));
            byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            // Test-only access to the existing loopback constructor; no production endpoint/config is widened.
            var constructor = CareAiDeepSeekClient.class.getDeclaredConstructor(String.class, String.class,
                    URI.class, Duration.class);
            constructor.setAccessible(true);
            modelTransport = constructor.newInstance("FICTIONAL-TEST-ONLY", "stand-in",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"), Duration.ofSeconds(15));
            try (var owner = owner(); var ai = ai(true); var off = ai(false)) {
                setupCycle();
                var request = request();
                request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode()
                        .add("INSPECT").add("IRRIGATION_CHECK"));
                byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
                var admitted = ai.create(body);
                ai.tick();
                UUID id = UUID.fromString(admitted.proposal().proposalId());
                var view = ai.read(4, 12, id);
                assertThat(requests.get()).isEqualTo(1);
                assertThat(calls.get()).isEqualTo(1);
                assertThat(count("ccp_ai_attempt")).isEqualTo(2);
                assertThat(count("ccp_plan")).isZero();
                assertThat(count("ccp_task")).isZero();
                assertThat(count("ccp_execution")).isZero();
                assertThat(count("care_log")).isZero();
                var persisted = CareCommandCodec.JSON.readTree(jdbc.queryForObject(
                        "SELECT context_document::text FROM ccp_ai_job", String.class));
                assertThat(sentContext.get()).isEqualTo(persisted);
                assertThat(persisted.has("allowedEvidenceHandles")).isFalse();
                assertThat(off.create(body).replay()).isTrue();
                ai.tick();
                assertThat(requests.get()).isEqualTo(1);
                if (scenario.equals("valid")) {
                    assertThat(view.state()).isEqualTo("VALIDATED_DRAFT");
                    assertThat(view.result().at("/normalizedDraft/tasks").size()).isEqualTo(2);
                    assertThat(view.result().at("/normalizedDraft/numeric").asBoolean()).isFalse();
                    var receipt = execute(command("ADOPT_AI_PROPOSAL", adoptPayload(view)));
                    assertThat(count("ccp_plan")).isEqualTo(1);
                    assertThat(count("ccp_task")).isZero();
                    activate(receipt);
                    assertThat(count("ccp_task")).isEqualTo(2);
                    assertThat(appender.list).isEmpty();
                } else {
                    assertThat(view.state()).isEqualTo("INVALID_OUTPUT");
                    assertThat(view.safeErrorCode()).isEqualTo("CCPA_INVALID_OUTPUT");
                    assertThat(view.result()).isNull();
                    assertThat(view.resultHash()).isNull();
                    assertThat(count("ccp_ai_adoption")).isZero();
                    assertThat(appender.list).hasSize(1);
                    assertThat(appender.list.get(0).getFormattedMessage())
                            .contains("reason=EVIDENCE_UNKNOWN", "field=EVIDENCE_HANDLES", "taskIndex=1");
                }
            }
        } finally {
            server.stop(0);
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void oversizedTrustedBindingStopsBeforeCompletionReservation() {
        knowledge = new CareAiKnowledgePort() {
            public JsonNode retrieve(String stage, JsonNode refs) {
                // Malformed internal-port fixture, not a claim about the bounded production RAG adapter.
                var sources = CareCommandCodec.JSON.createArrayNode();
                for (int i = 0; i < 30; i++) {
                    sources.addObject().put("handle", "h" + i + "x".repeat(600));
                }
                return sources;
            }
            public <V> V admit(JsonNode refs, Supplier<V> action) {
                throw new AssertionError("MUST_NOT_ADMIT");
            }
        };
        try (var owner = owner(); var ai = ai(true)) {
            setupCycle();
            var request = request();
            request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
            var admitted = ai.create(request.toString().getBytes(StandardCharsets.UTF_8));
            ai.tick();
            var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
            assertThat(view.state()).isEqualTo("NEEDS_INPUT");
            assertThat(calls.get()).isZero();
            assertThat(count("ccp_ai_attempt")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT kind FROM ccp_ai_attempt", String.class)).isEqualTo("EMBEDDING");
            assertThat(count("ccp_plan")).isZero();
        }
    }

}
