package ctu.project.duricare.care.planning;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.ai.client.CareAiModelClient;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.service.CareAiAdoptionService;
import ctu.project.duricare.care.planning.ai.service.CareAiContextCollector;
import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiKnowledgePort;
import ctu.project.duricare.care.planning.ai.service.CareAiProposalService;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.CareAiKnowledgeAdapter;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Test-only bridge: actual care commands and governed gate share the SAME datasource/transaction. */
public final class CareCanonicalGateTestAccess extends CarePlanDatabaseFixture {
    private CareCanonicalGateTestAccess() {
    }

    public static Map<String, Object> exercise(String publicationSchema, PublicationConfig config,
            JsonNode sources, Runnable revoke) throws Exception {
        var fixture = new CareCanonicalGateTestAccess();
        var previous = SecurityContextHolder.getContext();
        try {
            fixture.setup();
            return fixture.run(publicationSchema, config, sources, revoke);
        } finally {
            fixture.cleanupOwnedSchema();
            SecurityContextHolder.setContext(previous);
        }
    }

    private Map<String, Object> run(String publicationSchema, PublicationConfig config,
            JsonNode sources, Runnable revoke) throws Exception {
        jdbc.execute("SET duricare.care_ai_migration='CCPA-EXPAND-1';SET duricare.care_ai_runtime_role='"
                + System.getenv("IOTLAB_TEST_DB_USERNAME") + "';"
                + Files.readString(Path.of("src/main/resources/db/crop-care-ai-plan-001.sql")));
        jdbc.execute("CREATE TABLE sensor(id bigint PRIMARY KEY,zone_id bigint,type text,unit text);"
                + "CREATE TABLE sensor_reading(id bigint PRIMARY KEY,sensor_id bigint,value numeric,record_at timestamptz,"
                + "data_basis text,identity_assurance text,observed_unit text)");
        var actualRows = new GovernedKnowledgeRepository(new PublicationRepository(jdbc, publicationSchema),
                new PublicationSchema(jdbc, publicationSchema, false), config);
        var search = mock(KnowledgeSearchService.class);
        when(search.governedEnabled()).thenReturn(true);
        var actualGate = new CareAiKnowledgeAdapter(search, actualRows);
        var gateCalls = new java.util.concurrent.atomic.AtomicInteger();
        var knowledge = new CareAiKnowledgePort() {
            public JsonNode retrieve(String stage, JsonNode required) {
                return sources.deepCopy(); // Ranked search/model are explicit fakes; admission is real.
            }
            public <T> T admit(JsonNode references, Supplier<T> persistence) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                var connection = (ConnectionHolder) TransactionSynchronizationManager.getResource(jdbc.getDataSource());
                assertThat(connection).isNotNull();
                assertThat(connection.hasTimeout()).isTrue();
                assertThat(connection.getTimeToLiveInSeconds()).isBetween(1, 10);
                String before = jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class);
                var result = actualGate.admit(references, persistence);
                assertThat(jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class)).isEqualTo(before);
                gateCalls.incrementAndGet();
                return result;
            }
        };
        var commandTransaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        commandTransaction.setTimeout(10); // Same command deadline as CarePlanConfiguration, enforced by JDBC.
        service = service(commandTransaction, true);
        var rules = new CareRuleService(repository, ignored -> true, clock);
        var collector = new CareAiContextCollector(repository, rules, clock);
        service.aiSupport(new CareAiAdoptionService(repository, collector, knowledge, new CareAiSettings(true, 5),
                new CareDraftService(repository, rules, new FertilizerDoseCalculator(), clock), clock,
                (farm, now) -> obj().put("status", "UNAVAILABLE")));
        var candidate = CareAiTestData.output("INSPECT");
        var handles = CareCommandCodec.JSON.createArrayNode();
        sources.forEach(source -> handles.add(source.path("handle").asString()));
        ((tools.jackson.databind.node.ObjectNode) candidate.path("tasks").get(0)).set("evidenceHandles", handles);
        var timings = new LinkedHashMap<String, Object>();
        try (var scope = owner(); var ai = new CareAiProposalService(repository, users, new CareAiSettings(true, 5),
                new CarePlanSettings(true, false), new DataSourceTransactionManager(jdbc.getDataSource()), collector,
                knowledge, (farm, now) -> obj().put("status", "UNAVAILABLE"),
                (context, cancelled) -> new CareAiModelClient.Reply("RETURNED", candidate.toString(),
                        "ISOLATED_FAKE_NO_PROVIDER", 0L, 0L), clock)) {
            setupCycle();
            for (int i = 0; i < 2; i++) {
                ((tools.jackson.databind.node.ObjectNode) candidate.path("tasks").get(0))
                        .put("scheduledDate", i == 0 ? "2026-12-07" : "2026-12-08");
                var input = CareAiTestData.request(jdbc.queryForObject("SELECT snapshot_hash FROM ccp_profile_revision LIMIT 1", String.class), cycleVersion());
                input.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
                var admitted = ai.create(input.toString().getBytes(StandardCharsets.UTF_8));
                ai.tick();
                var view = ai.read(4, 12, UUID.fromString(admitted.proposal().proposalId()));
                assertThat(view.state()).isEqualTo("VALIDATED_DRAFT");
                var payload = obj().put("proposalId", view.proposalId()).put("expectedProposalVersion", view.version())
                        .put("resultHash", view.resultHash()).put("contextHash", view.contextHash())
                        .put("expectedCycleVersion", cycleVersion()).put("planId", UUID.randomUUID().toString())
                        .put("expectedPlanVersion", "0");
                long started = System.nanoTime();
                var adopted = execute(command("ADOPT_AI_PROPOSAL", payload));
                timings.put("adopt" + i + "Nanos", System.nanoTime() - started);
                if (i == 0) {
                    started = System.nanoTime();
                    activate(adopted);
                    timings.put("activateNanos", System.nanoTime() - started);
                    assertThat(count("ccp_task")).isEqualTo(1);
                } else {
                    long receipts = count("ccp_operation");
                    revoke.run();
                    assertThatThrownBy(() -> activate(adopted)).isInstanceOf(CareAiFailure.class);
                    assertThat(count("ccp_task")).isEqualTo(1);
                    assertThat(count("ccp_operation")).isEqualTo(receipts);
                }
            }
            assertThat(count("ccp_ai_adoption")).isEqualTo(2);
            assertThat(gateCalls.get()).isEqualTo(5);
            timings.put("realGateAcceptedCommands", gateCalls.get());
            timings.put("providerCalls", 0);
            timings.put("tasksAfterRevokedActivation", count("ccp_task"));
        }
        return timings;
    }
}
