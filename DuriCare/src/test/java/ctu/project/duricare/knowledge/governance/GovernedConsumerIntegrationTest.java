package ctu.project.duricare.knowledge.governance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.google.genai.errors.ApiException;
import io.micrometer.observation.ObservationRegistry;
import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.document.Document;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.alerting.service.AgenticAlertEvaluationService;
import ctu.project.duricare.assistant.advisor.GovernedDispatchAdvisor;
import ctu.project.duricare.assistant.config.DuriCareToolRegistry;
import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.CareActionProjection;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.assistant.service.GeminiQuotaGuard;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.dto.PublicationWork;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerTestAccess;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyCollection;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "agent.chat.primary-provider=gemini", // Preserve existing Gemini-first fixture coverage; DeepSeek-first has dedicated tests.
        "agent.chat.primary-provider=gemini", "knowledge.publication.api-enabled=true",
        "knowledge.publication.worker-enabled=true", "knowledge.governed-retrieval.enabled=true",
        "knowledge.publication.activation-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",
        "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3",
        "spring.profiles.active=local", "jwt.allow-ephemeral-key=true", "admin.seed-enabled=false",
        "knowledge.ingest-on-startup=false", "iotlab.enabled=false",
        "spring.ai.vectorstore.qdrant.initialize-schema=false", "spring.security.user.password=TEST-unused",
        "jwt.secret=", "mqtt.broker-url=tcp://localhost:1884", "mqtt.username=TEST", "mqtt.password=TEST",
        "mqtt.topic-filter=durian/+/sensors", "notification.telegram.bot-token=TEST",
        "notification.telegram.chat-id=TEST", "spring.ai.google.genai.api-key=TEST-placeholder",
        "spring.ai.google.genai.embedding.api-key=TEST-placeholder", "spring.ai.deepseek.api-key=TEST-placeholder",
        "spring.ai.vectorstore.qdrant.api-key=TEST-placeholder"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class GovernedConsumerIntegrationTest {
    // The approved activation matrix requires worker=true. This consumer fixture
    // manually drives synthetic jobs and must never start the polling lifecycle.
    @MockitoBean
    PublicationWorkerService workerLifecycle;
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/rag-int-001/consumers");

    static String sql(String file) throws Exception {
        return new String(
                Objects.requireNonNull(GovernedConsumerIntegrationTest.class.getResourceAsStream("/db/" + file))
                        .readAllBytes(),
                StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        GovernanceHttpFixture.createModel(SCHEMA);
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            // Existing fixture explicitly creates ORM schema. Remove only the NEW
            // empty mappings here so this test exercises our explicit expansion.
            statement.execute("DROP TABLE " + SCHEMA + ".knowledge_publication_event," + SCHEMA
                    + ".knowledge_publication_run," + SCHEMA + ".knowledge_publication_job," + SCHEMA
                    + ".knowledge_publication," + SCHEMA + ".knowledge_publication_head CASCADE");
            statement.execute(sql("knowledge-publication-foundation.sql"));
            statement.execute(sql("knowledge-publication-worker.sql"));
            statement.execute(sql("governed-evidence-expand.sql"));
        }
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Value("${local.server.port}")
    int port;
    @Autowired
    UserRepository users;
    @Autowired
    FarmRepository farms;
    @Autowired
    JwtService jwt;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoSpyBean
    KnowledgeChunkRepository chunkWrites;
    @MockitoBean(name = "knowledgeGovernanceClock")
    Clock clock;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;
    @Autowired
    AgentChatService chat;
    @MockitoBean
    WeatherService weather;
    @MockitoBean
    IWeatherHistoryService weatherHistory;
    @MockitoBean
    VectorStore vectorStore;
    @MockitoBean
    QdrantClient qdrant;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    User admin;
    String adminToken, ownerToken, aToken, bToken, pendingToken;
    JsonNode aProfile, pendingProfile, bProfile;

    @BeforeEach
    void fixtures() throws Exception {
        when(clock.instant()).thenReturn(Instant.parse("2026-10-18T00:00:00Z"));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        admin = account(Role.ADMIN, null);
        adminToken = jwt.generateAccessToken(admin);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST-KNOWLEDGE").build());
        ownerToken = jwt.generateAccessToken(account(Role.OWNER, farm));
        aProfile = expert(true);
        aToken = token(aProfile);
        bProfile = expert(true);
        bToken = token(bProfile);
        pendingProfile = expert(false);
        pendingToken = token(pendingProfile);
    }

    User account(Role role, Farm farm) {
        var user = new User();
        user.setRole(role);
        user.setFarm(farm);
        user.setEmail("test-knowledge-" + UUID.randomUUID() + "@example.invalid");
        user.setPasswordHash("TEST-unused-hash");
        return users.saveAndFlush(user);
    }

    JsonNode expert(boolean verified) throws Exception {
        var created = expect("POST", "/api/admin/experts",
                Map.of("email", "test-knowledge-" + UUID.randomUUID() + "@example.invalid", "initialPassword",
                        UUID.randomUUID().toString(), "fullName", "TEST-Expert", "specialties", "TEST-workflow"),
                adminToken, 201);
        return verified ? transition(created, "verify") : created;
    }

    JsonNode transition(JsonNode p, String operation) throws Exception {
        return expect("POST", "/api/admin/experts/" + p.path("id").asLong() + "/" + operation,
                Map.of("version", p.path("version").asLong(), "reason", "TEST-isolated fixture"), adminToken, 200);
    }

    String token(JsonNode p) {
        return jwt.generateAccessToken(users.findById(p.path("userId").asLong()).orElseThrow());
    }

    ObjectNode body() {
        var result = JSON.createObjectNode();
        var m = result.putObject("metadata");
        m.put("authors", "TEST author");
        m.put("evidenceReference", "TEST synthetic evidence");
        m.put("provenanceNotes", "TEST fixture only");
        m.put("title", "TEST — Nguồn tổng hợp");
        m.put("sourceType", "OTHER");
        m.put("proposedTier", "UNKNOWN");
        var c = result.putArray("chunks").addObject();
        c.put("title", "TEST — Đoạn 1");
        c.put("topic", "GENERAL");
        c.putNull("stage");
        c.put("content", "TEST content");
        c.put("originalExcerpt", "TEST excerpt");
        c.put("locator", "TEST section 1");
        return result;
    }

    ObjectNode saving(JsonNode created) {
        var r = created.path("revision");
        var b = JSON.createObjectNode();
        b.put("version", r.path("version").asLong());
        b.set("metadata", r.path("metadata").deepCopy());
        var c = r.path("chunks").get(0);
        var array = b.putArray("chunks");
        var input = array.addObject();
        for (String key : List.of("chunkId", "title", "topic", "stage", "content", "originalExcerpt", "locator",
                "applicabilityNotes", "measurementNotes")) {
            input.set(key, c.path(key));
        }
        return b;
    }

    HttpResponse<String> request(String method, String path, Object body, String token) throws Exception {
        String payload = body == null ? null : JSON.writeValueAsString(body);
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (payload != null) {
            builder.header("Content-Type", "application/json");
        }
        var response = http.send(builder.method(method,
                payload == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString());
        Object safe = JSON.readTree(response.body().isBlank() ? "null" : response.body());
        EVIDENCE.add(Map.of("method", method, "path", path, "status", response.statusCode(), "response", safe));
        return response;
    }

    JsonNode expect(String method, String path, Object body, String token, int status) throws Exception {
        var response = request(method, path, body, token);
        assertThat(response.statusCode()).as("%s %s: %s", method, path, response.body()).isEqualTo(status);
        return JSON.readTree(response.body());
    }

    String revPath(JsonNode c) {
        return "/api/knowledge/revisions/" + c.path("revision").path("id").asText();
    }

    String sourcePath(JsonNode c) {
        return "/api/knowledge/sources/" + c.path("source").path("id").asText();
    }

    long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + "." + table, Long.class);
    }

    JsonNode create() throws Exception {
        return expect("POST", "/api/knowledge/sources", body(), aToken, 201);
    }

    JsonNode submit(JsonNode c) throws Exception {
        return expect("POST", revPath(c) + "/submit", Map.of("version", c.path("revision").path("version").asLong()),
                aToken, 200);
    }

    String adminRevision(JsonNode r) {
        return "/api/admin/knowledge/revisions/" + r.path("id").asText();
    }

    JsonNode assign(JsonNode r, JsonNode reviewer) throws Exception {
        return expect("POST", adminRevision(r) + "/assign", Map.of("version", r.path("version").asLong(),
                "reviewerUserId", reviewer.path("userId").asLong(), "reason", "TEST assignment"), adminToken, 201);
    }

    String review(JsonNode a) {
        return "/api/knowledge/reviews/" + a.path("id").asText();
    }

    @MockitoSpyBean
    PublicationRepository publicationWrites;
    @MockitoSpyBean
    PublicationConfig apiConfig;

    JsonNode approved() throws Exception {
        return approved(create());
    }

    JsonNode approved(JsonNode created) throws Exception {
        var a = assign(submit(created), bProfile);
        var r = a.path("revision");
        var decision = Map.of("version", r.path("version").asLong(), "assignmentVersion", a.path("version").asLong(),
                "outcome", "APPROVED", "reason", "TEST professional fixture only", "assessedTier", "C", "tierRationale",
                "TEST synthetic rationale", "conflictOfInterestDeclared", false, "checkedSource", true,
                "checkedFaithfulness", true, "checkedApplicability", true);
        expect("POST", review(a) + "/decision", decision, bToken, 200);
        return expect("GET", "/api/knowledge/revisions/" + r.path("id").asText(), null, adminToken, 200);
    }

    String pubSource(JsonNode r) {
        return "/api/admin/knowledge/sources/" + r.path("sourceId").asText() + "/publications";
    }

    ObjectNode publishBody(JsonNode r, long version) {
        var b = JSON.createObjectNode();
        b.put("requestId", UUID.randomUUID().toString());
        b.put("version", version);
        b.put("revisionId", r.path("id").asText());
        b.put("revisionVersion", r.path("version").asLong());
        b.put("reason", "TEST publish");
        b.put("disclosureConfirmed", true);
        return b;
    }

    String pub(JsonNode result) {
        return "/api/admin/knowledge/publications/" + result.path("publication").path("id").asText();
    }

    ObjectNode mutation(long version) {
        var b = JSON.createObjectNode();
        b.put("requestId", UUID.randomUUID().toString());
        b.put("version", version);
        b.put("reason", "TEST administrator reason");
        return b;
    }

    long scopedCount(String table, String column, String id) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + "." + table + " WHERE " + column + "=?::uuid",
                Long.class, id);
    }

    @MockitoSpyBean
    PublicationWorkerStore workerStore;
    @MockitoSpyBean
    PublicationActivationGate activationGate;

    void openTestGate() {
        assertThat(activationGate.permitsActivation()).isTrue();
        assertThat(apiConfig.activationRequested()).isTrue();
    }

    PublicationDtos.Fingerprint fp = new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3, "COSINE",
            "duricare_governed_knowledge_v1");

    JsonNode queued() throws Exception {
        var r = approved();
        return expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
    }

    UUID job(JsonNode q) {
        return UUID.fromString(q.path("job").path("id").asText());
    }

    UUID publication(JsonNode q) {
        return UUID.fromString(q.path("publication").path("id").asText());
    }

    String value(String table, String field, UUID id) {
        return jdbc.queryForObject("SELECT " + field + "::text FROM " + SCHEMA + "." + table + " WHERE id=?",
                String.class, id);
    }

    PublicationWork.Lease claim(JsonNode q) {
        return workerStore.claim(job(q), UUID.randomUUID());
    }

    final class Provider implements PublicationEmbeddingPort, PublicationVectorPort {
        final Map<UUID, List<PublicationWork.Point>> namespaces = new ConcurrentHashMap<>();
        final List<String> content = Collections.synchronizedList(new ArrayList<>());
        final List<UUID> deletions = Collections.synchronizedList(new ArrayList<>());
        volatile String fault = "";
        volatile Runnable beforeUpsert = () -> {
        };
        volatile Runnable beforeEmbed = () -> {
        };

        public PublicationDtos.Fingerprint fingerprint() {
            return fp;
        }

        public PublicationWork.CollectionInfo describe() {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new PublicationWork.CollectionInfo(fp.collection(), fp.dimension(), fp.distance());
        }

        public float[] embed(String exact) {
            beforeEmbed.run();
            content.add(exact);
            if (fault.equals("timeout")) {
                throw new PublicationWork.Failure("EMBEDDING_TIMEOUT", false);
            }
            return new float[]{1, 0, 0};
        }

        public void upsert(UUID p, UUID r, List<PublicationWork.Point> points) {
            beforeUpsert.run();
            namespaces.put(r, List.copyOf(points));
            if (fault.equals("upsertTimeout")) {
                throw new PublicationWork.Failure("VECTOR_UNAVAILABLE", false);
            }
        }

        public List<PublicationWork.Point> read(UUID p, UUID r, List<UUID> ids) {
            var result = new ArrayList<>(namespaces.getOrDefault(r, List.of()));
            if (fault.equals("missing")) {
                result.clear();
            }
            if (!result.isEmpty() && Set.of("hash", "private", "nan", "dimension").contains(fault)) {
                var old = result.get(0);
                var payload = new LinkedHashMap<>(old.payload());
                var vector = old.vector();
                if (fault.equals("hash")) {
                    payload.put("manifestHash", "f".repeat(64));
                }
                if (fault.equals("private")) {
                    payload.put("evidenceReference", "TEST PRIVATE MUST REJECT");
                }
                if (fault.equals("nan")) {
                    vector = new float[]{Float.NaN, 0, 0};
                }
                if (fault.equals("dimension")) {
                    vector = new float[]{1, 0};
                }
                result.set(0, new PublicationWork.Point(old.id(), payload, vector));
            }
            return result;
        }

        public long countNamespace(UUID p, UUID r) {
            return namespaces.getOrDefault(r, List.of()).size() + (fault.equals("extra") ? 1 : 0);
        }

        public void deleteNamespace(UUID p, UUID r) {
            if (fault.equals("deleteFailure")) {
                throw new PublicationWork.Failure("CLEANUP_FAILED", false);
            }
            deletions.add(r);
            namespaces.remove(r);
        }
    }

    PublicationWorkerService engine(Provider provider) {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("provider", provider);
        return new PublicationWorkerService(workerStore,
                new PublicationConfig(true, true, false, false, "TEST-model", "TEST-fixed", 3, fp.collection(),
                        "duricare_knowledge"),
                new PublicationSchema(jdbc, SCHEMA, false), beans.getBeanProvider(PublicationEmbeddingPort.class),
                beans.getBeanProvider(PublicationVectorPort.class));
    }

    void run(PublicationWork.Lease l, Provider provider) {
        var w = engine(provider);
        try {
            w.afterPropertiesSet();
            PublicationWorkerTestAccess.execute(w, l);
        } finally {
            w.close();
        }
    }

    // Explicit fixture-only age injection. Restores exact triggers before invoking the real
    // CAS/recovery logic. This is not proof that120s/10min of wall-clock time elapsed.
    void age(UUID job, UUID run, boolean lease, boolean orphan) throws Exception {
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            db.setAutoCommit(false);
            try {
                for (String table : List.of("knowledge_publication_job", "knowledge_publication_run")) {
                    for (String trigger : List.of("kp_guard", "kp_coherent")) {
                        s.execute("ALTER TABLE " + SCHEMA + "." + table + " DISABLE TRIGGER " + trigger);
                    }
                }
                if (lease) {
                    s.execute("UPDATE " + SCHEMA
                            + ".knowledge_publication_job SET lease_until=clock_timestamp()-interval '1 second' WHERE id='"
                            + job + "'");
                } else {
                    s.execute("UPDATE " + SCHEMA
                            + ".knowledge_publication_job SET next_attempt_at=clock_timestamp()-interval '1 second' WHERE id='"
                            + job + "'");
                }
                if (run != null) {
                    // Time passage cannot change equality between a job's lease and
                    // its current run. Use the exact injected job value for expiry.
                    if (lease) {
                        s.execute("UPDATE " + SCHEMA
                                + ".knowledge_publication_run SET last_lease_until=(SELECT lease_until FROM " + SCHEMA
                                + ".knowledge_publication_job WHERE id='" + job + "') WHERE id='" + run + "'");
                    } else {
                        s.execute("UPDATE " + SCHEMA
                                + ".knowledge_publication_run SET last_lease_until=clock_timestamp()-interval '"
                                + (orphan ? "11 minutes" : "1 second") + "' WHERE id='" + run + "'");
                    }
                }
                for (String table : List.of("knowledge_publication_job", "knowledge_publication_run")) {
                    for (String trigger : List.of("kp_guard", "kp_coherent")) {
                        s.execute("ALTER TABLE " + SCHEMA + "." + table + " ENABLE TRIGGER " + trigger);
                    }
                }
                db.commit();
            } catch (Exception failure) {
                db.rollback();
                throw failure;
            }
        }
        new PublicationSchema(jdbc, SCHEMA, false).requireWorkerReady();
    }

    static class Query implements GovernedQueryPort {
        volatile List<GovernedKnowledgeCandidate> points = List.of();
        final AtomicInteger embeddings = new AtomicInteger();

        public PublicationDtos.Fingerprint fingerprint() {
            return new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3, "COSINE",
                    "duricare_governed_knowledge_v1");
        }

        public float[] embed(String query) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            embeddings.incrementAndGet();
            return new float[]{1, 0, 0};
        }

        public List<Document> legacy(float[] v, GrowthStage s, Topic t, int n) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return List.of();
        }

        public List<GovernedKnowledgeCandidate> governed(float[] v, GrowthStage s, Topic t, int n) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return points.stream().limit(n).toList();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class QueryConfiguration {
        @Bean
        Query query() {
            return new Query();
        }
    }

    @Autowired
    Query query;
    @Autowired
    GovernedRetrievalRuntime runtime;
    @Autowired
    DuriCareToolRegistry toolRegistry;
    @MockitoSpyBean
    CareActionProjection careEntry;
    @Autowired
    CurrentUserContext careIdentity;
    @MockitoSpyBean
    GovernedGateService gates;
    @MockitoSpyBean
    GovernedKnowledgeRepository rows;
    @MockitoSpyBean
    AgentMessageRepository messageWrites;
    @Autowired
    ZoneRepository zoneRows;
    @Autowired
    TreeRepository treeRows;
    @Autowired
    AgenticAlertEvaluationService scheduler;
    @MockitoBean(name = "chatClient")
    ChatClient primaryClient;
    @MockitoBean(name = "deepSeekChatClient")
    ChatClient fallbackClient;
    ChatModel primary, fallback;

    @BeforeEach
    void modelPorts() {
        query.points = List.of();
        query.embeddings.set(0);
        primary = mock(ChatModel.class);
        fallback = mock(ChatModel.class);
        when(primary.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(fallback.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        var advisor = new GovernedDispatchAdvisor(runtime, gates);
        var g = ChatClient
                .builder(new GeminiQuotaGuard(scopeAwareFixture(primary), false), ObservationRegistry.NOOP, null, null,
                        ToolCallingAdvisor.builder())
                .defaultToolCallbacks(toolRegistry.getCallbacks()).defaultAdvisors(advisor).build();
        var d = ChatClient.builder(scopeAwareFixture(fallback), ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultToolCallbacks(toolRegistry.getCallbacks()).defaultAdvisors(advisor).build();
        doAnswer(i -> g.prompt()).when(primaryClient).prompt();
        doAnswer(i -> d.prompt()).when(fallbackClient).prompt();
    }

    // Classifier and domain-model responses are distinct phases. Keep the real scope
    // advisor/parser, but feed an explicit fixture label for the in-scope test questions.
    ChatModel scopeAwareFixture(ChatModel domain) {
        return new ChatModel() {
            @Override
            public ChatOptions getOptions() {
                return domain.getOptions();
            }

            @Override
            public ChatResponse call(Prompt prompt) {
                if (prompt.getSystemMessage().getText().startsWith("DURICARE_SCOPE_CLASSIFICATION_V1")) {
                    assertThat(((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks()).isEmpty();
                    return modelAnswer("IN_SCOPE");
                }
                return domain.call(prompt);
            }
        };
    }

    ChatResponse modelAnswer(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model("TEST-fixed-model").build());
    }

    ChatResponse modelTool() {
        return new ChatResponse(
                List.of(new Generation(AssistantMessage.builder().content("")
                        .toolCalls(List.of(new ToolCall(UUID.randomUUID().toString(), "function", "searchKnowledge",
                                "{\"query\":\"TEST governed guidance\"}")))
                        .build())),
                ChatResponseMetadata.builder().model("TEST-fixed-model").build());
    }

    JsonNode publishForConsumer(boolean irrigation) throws Exception {
        var input = body();
        ((ObjectNode) input.path("chunks").get(0)).put("topic", irrigation ? "IRRIGATION" : "GENERAL");
        input.withObject("metadata").put("authors", "TEST-PRIVATE-AUTHOR-CANARY").put("evidenceReference",
                "TEST-PRIVATE-REVIEW-CANARY");
        var revision = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var q = expect("POST", pubSource(revision), publishBody(revision, 0), adminToken, 202);
        openTestGate();
        var l = claim(q);
        var provider = new Provider();
        run(l, provider);
        assertThat(value("knowledge_publication", "status", l.publicationId())).isEqualTo("ACTIVE");
        query.points = provider.namespaces.get(l.runId()).stream()
                .map(p -> new GovernedKnowledgeCandidate(p.id(), .95, p.payload())).toList();
        return q;
    }

    long messages(UUID conversation) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".agent_message WHERE conversation_id=?",
                Long.class, conversation);
    }

    @Test
    void actualHttpChatPersistsAdmittedEvidenceAtomicallyAndKeepsRestShapesPrivate() throws Exception {
        var q = publishForConsumer(false);
        when(primary.call(any(Prompt.class))).thenAnswer(new Answer<ChatResponse>() {
            int n;

            public ChatResponse answer(InvocationOnMock i) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                return n++ == 0 ? modelTool() : modelAnswer("TEST grounded answer");
            }
        });
        var response = expect("POST", "/api/agent/ask", Map.of("question", "TEST: Sầu riêng cần chăm sóc dinh dưỡng thế nào?"), adminToken, 200);
        assertThat(response.propertyNames()).containsExactlyInAnyOrder("answer", "modelUsed", "conversationId",
                "toolsUsed", "messageId", "citations", "careActions");
        assertThat(response.path("answer").asText())
                .contains("Căn cứ đã xác minh:", "TEST — Nguồn tổng hợp",
                        "tầng " + q.path("publication").path("assessedTier").asText(), publication(q).toString())
                .doesNotContain("TEST-PRIVATE", "http://localhost/api/knowledge", "https://");
        var conversation = UUID.fromString(response.path("conversationId").asText());
        assertThat(messages(conversation)).isEqualTo(2);
        String bundle = jdbc.queryForObject("SELECT knowledge_evidence::text FROM " + SCHEMA
                + ".agent_message WHERE conversation_id=? AND role='ASSISTANT'", String.class, conversation);
        assertThat(JSON.readTree(bundle).path("references").get(0).path("publicationId").asText())
                .isEqualTo(publication(q).toString());
        assertThat(bundle).doesNotContain("TEST content", "TEST-PRIVATE", "authors", "prompt", "acquisition");
        assertThat(jdbc.queryForObject("SELECT knowledge_evidence IS NULL FROM " + SCHEMA
                + ".agent_message WHERE conversation_id=? AND role='USER'", Boolean.class, conversation)).isTrue();
        var history = expect("GET", "/api/agent/conversations/" + conversation + "/messages", null, adminToken, 200);
        assertThat(history.toString()).doesNotContain("knowledgeEvidence", "knowledge_evidence", "TEST-PRIVATE");
        assertThat(query.embeddings).hasValue(1);
        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(primary, times(2)).call(prompts.capture());
        verify(fallback, never()).call(any(Prompt.class));
        String sent = prompts.getAllValues().get(1).getInstructions().stream()
                .map(m -> m instanceof ToolResponseMessage t
                        ? t.getResponses().stream().map(ToolResponse::responseData).collect(Collectors.joining("\n"))
                        : m.getText())
                .collect(Collectors.joining("\n"));
        assertThat(sent).contains("TEST content").doesNotContain("TEST-PRIVATE-AUTHOR-CANARY",
                "TEST-PRIVATE-REVIEW-CANARY");
    }

    private void enableCareEntryPolicyOnly() {
        // Enable the generic entry policy without starting care workers or provisioning unrelated schemas.
        var enabled = new CareActionProjection(careIdentity, new CarePlanSettings(true, false),
                new CareAiSettings(true));
        doAnswer(i -> enabled.prepare(i.getArgument(0), i.getArgument(1)))
                .when(careEntry).prepare(any(), any());
        doAnswer(i -> enabled.project(i.getArgument(0))).when(careEntry).project(any());
    }

    private ChatResponse careTool() {
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                .toolCalls(List.of(new ToolCall("TEST-care-call", "function", "prepareCarePlan",
                        "{\"windowDays\":7}"))).build())));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void actualHttpCareEntrySurvivesDatabaseHistoryWithoutBusinessMutation(boolean useFallback) throws Exception {
        enableCareEntryPolicyOnly();
        if (useFallback) {
            when(primary.call(any(Prompt.class)))
                    .thenThrow(new ApiException(429, "RESOURCE_EXHAUSTED", "TEST quota"));
            when(fallback.call(any(Prompt.class))).thenReturn(careTool(), modelAnswer("TEST open care form"));
        } else {
            when(primary.call(any(Prompt.class))).thenReturn(careTool(), modelAnswer("TEST open care form"));
        }
        long alerts = jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".alert", Long.class);
        var reply = expect("POST", "/api/agent/ask",
                Map.of("question", "TEST: Open the DuriCare care planning form for seven days"), adminToken, 200);
        assertThat(reply.path("careActions")).hasSize(1);
        assertThat(reply.path("careActions").get(0).propertyNames())
                .containsExactlyInAnyOrder("schemaVersion", "kind", "windowDays");
        assertThat(reply.path("careActions").get(0).path("windowDays").asInt()).isEqualTo(7);
        var id = UUID.fromString(reply.path("conversationId").asText());
        assertThat(messages(id)).isEqualTo(2);
        String stored = jdbc.queryForObject("SELECT tools_used::text FROM " + SCHEMA
                + ".agent_message WHERE conversation_id=? AND role='ASSISTANT'", String.class, id);
        assertThat(stored).contains("prepareCarePlan", "windowDays")
                .doesNotContain("farmId", "zoneId", "actorId", "proposalId", "url");
        var history = expect("GET", "/api/agent/conversations/" + id + "/messages", null, adminToken, 200);
        assertThat(history.isArray()).isTrue();
        assertThat(history.get(0).path("careActions")).isEmpty();
        assertThat(history.get(1).path("careActions")).isEqualTo(reply.path("careActions"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".alert", Long.class)).isEqualTo(alerts);
        assertThat(query.embeddings).hasValue(0);
        verify(notifications, never()).send(anyString());
        if (useFallback) {
            assertThat(reply.path("modelUsed").asText()).startsWith("deepseek/");
            verify(fallback, times(2)).call(any(Prompt.class));
        } else {
            verify(fallback, never()).call(any(Prompt.class));
        }
    }

    @Test
    void genericCareFormDoesNotOverrideRevokedEvidenceOrPersistAnUnadmittedAnswer() throws Exception {
        enableCareEntryPolicyOnly();
        var q = publishForConsumer(false);
        var calls = new AtomicInteger();
        when(primary.call(any(Prompt.class))).thenAnswer(i -> {
            if (calls.getAndIncrement() == 0) {
                return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                        .toolCalls(List.of(new ToolCall("TEST-care", "function", "prepareCarePlan",
                                        "{\"windowDays\":7}"),
                                new ToolCall("TEST-knowledge", "function", "searchKnowledge",
                                        "{\"query\":\"TEST governed guidance\"}"))).build())));
            }
            expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            return modelAnswer("TEST unadmitted text must disappear");
        });
        var reply = expect("POST", "/api/agent/ask",
                Map.of("question", "TEST: Open care planner with current durian knowledge"), adminToken, 200);
        assertThat(reply.path("answer").asText()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(reply.path("careActions")).hasSize(1);
        assertThat(reply.path("careActions").get(0).path("kind").asText()).isEqualTo("OPEN_CARE_PLANNER");
        assertThat(messages(UUID.fromString(reply.path("conversationId").asText()))).isZero();
        verify(fallback, never()).call(any(Prompt.class));
    }

    @Test
    void actualHttpDisabledCareReturnsEmptyActionsAndMalformedStoredMetadataIsSafe() throws Exception {
        when(primary.call(any(Prompt.class))).thenReturn(careTool(), modelAnswer("TEST unavailable care form"));
        var reply = expect("POST", "/api/agent/ask",
                Map.of("question", "TEST: Open the DuriCare care planning form"), adminToken, 200);
        assertThat(reply.path("careActions")).isEmpty();
        var id = UUID.fromString(reply.path("conversationId").asText());
        jdbc.update("UPDATE " + SCHEMA + ".agent_message SET tools_used=? WHERE conversation_id=?",
                "not-json TEST-PRIVATE-METADATA", id);
        var history = expect("GET", "/api/agent/conversations/" + id + "/messages", null, adminToken, 200);
        assertThat(history).hasSize(2);
        assertThat(history.toString()).doesNotContain("TEST-PRIVATE-METADATA");
        assertThat(history.get(1).path("careActions")).isEmpty();
    }

    @Test
    void revokeDuringModelDiscardsWholeAnswerAndAllMessageWritesWithoutRetry() throws Exception {
        var q = publishForConsumer(false);
        var calls = new AtomicInteger();
        when(primary.call(any(Prompt.class))).thenAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            if (calls.getAndIncrement() == 0) {
                return modelTool();
            }
            expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            return modelAnswer("TEST GENERATED SECRET MUST DISAPPEAR");
        });
        var response = expect("POST", "/api/agent/ask", Map.of("question", "TEST: Hướng dẫn bón phân cho cây sầu riêng?"), adminToken, 200);
        assertThat(response.path("answer").asText()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(messages(UUID.fromString(response.path("conversationId").asText()))).isZero();
        assertThat(calls).hasValue(2);
        verify(fallback, never()).call(any(Prompt.class));
    }

    @Test
    void pgUnavailableAtBDiscardsGeneratedAnswerAndDoesNotRetryModel() throws Exception {
        publishForConsumer(false);
        when(primary.call(any(Prompt.class))).thenReturn(modelTool(), modelAnswer("TEST unverified answer"));
        doThrow(new DataAccessResourceFailureException("TEST injected PG unavailable at B")).when(rows)
                .eligible(anyCollection());
        var response = expect("POST", "/api/agent/ask", Map.of("question", "TEST: Tưới nước cho cây sầu riêng cần lưu ý gì?"), adminToken, 200);
        assertThat(response.path("answer").asText()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(messages(UUID.fromString(response.path("conversationId").asText()))).isZero();
        verify(primary, times(2)).call(any(Prompt.class));
    }

    @Test
    void assistantPersistenceFailureRollsBackUserMessageAndEvidenceTogether() throws Exception {
        publishForConsumer(false);
        when(primary.call(any(Prompt.class))).thenReturn(modelTool(), modelAnswer("TEST atomic answer"));
        doThrow(new DataIntegrityViolationException("TEST assistant persistence failure")).when(messageWrites)
                .saveAndFlush(any());
        var response = expect("POST", "/api/agent/ask", Map.of("question", "TEST: Chăm sóc vườn sầu riêng cần chú ý gì?"), adminToken, 200);
        assertThat(response.path("answer").asText()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(messages(UUID.fromString(response.path("conversationId").asText()))).isZero();
        verify(primary, times(2)).call(any(Prompt.class));
    }

    @Test
    void fallbackIsGatedAndSharesExactlyTheSameRequestEvidence() throws Exception {
        publishForConsumer(false);
        when(primary.call(any(Prompt.class))).thenThrow(new ApiException(429, "RESOURCE_EXHAUSTED", "TEST quota"));
        when(fallback.call(any(Prompt.class))).thenReturn(modelTool(), modelAnswer("TEST fallback grounded answer"));
        var response = expect("POST", "/api/agent/ask", Map.of("question", "TEST: Bón phân cho sầu riêng giai đoạn ra hoa thế nào?"), adminToken, 200);
        assertThat(response.path("modelUsed").asText()).startsWith("deepseek/");
        assertThat(response.path("answer").asText()).contains("Căn cứ đã xác minh:");
        String bundle = jdbc.queryForObject(
                "SELECT knowledge_evidence::text FROM " + SCHEMA
                        + ".agent_message WHERE conversation_id=? AND role='ASSISTANT'",
                String.class, UUID.fromString(response.path("conversationId").asText()));
        assertThat(JSON.readTree(bundle).path("references")).hasSize(1);
        assertThat(query.embeddings).hasValue(1);
        verify(primary).call(any(Prompt.class));
        verify(fallback, times(2)).call(any(Prompt.class));
    }

    @Test
    void schedulerRevokeAfterModelSuppressesAlertAndNotification() throws Exception {
        var q = publishForConsumer(true);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST RAG scheduler").build());
        var zone = zoneRows.saveAndFlush(
                Zone.builder().farm(farm).code("TEST-RAG-" + UUID.randomUUID()).name("TEST zone").build());
        var tree = new Tree();
        tree.setZone(zone);
        tree.setGrowthStage(GrowthStage.RA_HOA);
        treeRows.saveAndFlush(tree);
        when(primary.call(any(Prompt.class))).thenAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            return modelAnswer(
                    "{\"needsAlert\":true,\"severity\":\"WARNING\",\"explanation\":\"TEST bounded assessment\"}");
        });
        scheduler.evaluateZone(zone.getCode());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".alert WHERE zone_id=?", Long.class,
                zone.getId())).isZero();
        verify(notifications, never()).send(anyString());
        verify(primary, times(1)).call(any(Prompt.class));
    }

    @Test
    void schedulerRevalidatesAgainAtAlertCommitThenDeliversOnlyAfterB() throws Exception {
        var q = publishForConsumer(true);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST RAG B2").build());
        var zone = zoneRows.saveAndFlush(
                Zone.builder().farm(farm).code("TEST-RAG-" + UUID.randomUUID()).name("TEST zone B2").build());
        var tree = new Tree();
        tree.setZone(zone);
        tree.setGrowthStage(GrowthStage.RA_HOA);
        treeRows.saveAndFlush(tree);
        when(primary.call(any(Prompt.class))).thenReturn(modelAnswer(
                "{\"needsAlert\":true,\"severity\":\"WARNING\",\"explanation\":\"TEST bounded assessment B2\"}"));
        var admissions = new AtomicInteger();
        doAnswer(i -> {
            if (admissions.incrementAndGet() == 2) {
                expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            }
            return i.callRealMethod();
        }).when(gates).admit(any(GovernedEvidence.class), any(Function.class));
        scheduler.evaluateZone(zone.getCode());
        assertThat(admissions).hasValue(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".alert WHERE zone_id=?", Long.class,
                zone.getId())).isZero();
        verify(notifications, never()).send(anyString());
    }

    @Test
    void schedulerPersistsBundleAndLaterRevokeDoesNotRetractAdmittedDelivery() throws Exception {
        var q = publishForConsumer(true);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST RAG after B").build());
        var zone = zoneRows.saveAndFlush(
                Zone.builder().farm(farm).code("TEST-RAG-" + UUID.randomUUID()).name("TEST zone after B").build());
        var tree = new Tree();
        tree.setZone(zone);
        tree.setGrowthStage(GrowthStage.RA_HOA);
        treeRows.saveAndFlush(tree);
        when(primary.call(any(Prompt.class))).thenReturn(modelAnswer(
                "{\"needsAlert\":true,\"severity\":\"WARNING\",\"explanation\":\"TEST bounded admitted assessment\"}"));
        doAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA + ".alert WHERE zone_id=? AND knowledge_evidence IS NOT NULL",
                    Long.class, zone.getId())).isEqualTo(1);
            expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            return null;
        }).when(notifications).send(anyString());
        scheduler.evaluateZone(zone.getCode());
        String stored = jdbc.queryForObject("SELECT knowledge_evidence::text FROM " + SCHEMA + ".alert WHERE zone_id=?",
                String.class, zone.getId());
        assertThat(stored).contains(publication(q).toString(), "DURI-GOV-GATE-1").doesNotContain("TEST content",
                "TEST-PRIVATE");
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("REVOKED");
        verify(notifications, times(1)).send(anyString());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void schedulerLongAllowedMetadataPersistsBoundedDisplayAndEveryAdmittedReference(int references) throws Exception {
        var input = body();
        String title = "TEST😀".repeat(50), locator = "TEST-" + "x".repeat(495), url = "https://example.invalid/";
        url = url + "x".repeat(2048 - url.length());
        input.withObject("metadata").put("title", title).put("sourceUrl", url);
        var first = (ObjectNode) input.path("chunks").get(0);
        first.put("topic", "IRRIGATION").put("locator", locator);
        for (int i = 1; i < references; i++) {
            var next = first.deepCopy();
            next.put("title", "TEST chunk " + i);
            ((ArrayNode) input.path("chunks")).add(next);
        }
        var revision = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var q = expect("POST", pubSource(revision), publishBody(revision, 0), adminToken, 202);
        openTestGate();
        var l = claim(q);
        var provider = new Provider();
        run(l, provider);
        query.points = provider.namespaces.get(l.runId()).stream()
                .map(p -> new GovernedKnowledgeCandidate(p.id(), .95, p.payload())).toList();
        var farm = farms.saveAndFlush(Farm.builder().name("TEST bounded citation").build());
        var zone = zoneRows.saveAndFlush(
                Zone.builder().farm(farm).code("TEST-RAG-" + UUID.randomUUID()).name("TEST budget zone").build());
        var tree = new Tree();
        tree.setZone(zone);
        tree.setGrowthStage(GrowthStage.RA_HOA);
        treeRows.saveAndFlush(tree);
        String explanation = "TEST-valid ".repeat(80);
        assertThat(explanation.length()).isLessThan(900);
        when(primary.call(any(Prompt.class))).thenReturn(modelAnswer(JSON
                .writeValueAsString(Map.of("needsAlert", true, "severity", "WARNING", "explanation", explanation))));
        doAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA + ".alert WHERE zone_id=? AND knowledge_evidence IS NOT NULL",
                    Long.class, zone.getId())).isEqualTo(1);
            return null;
        }).when(notifications).send(anyString());
        scheduler.evaluateZone(zone.getCode());
        var persisted = jdbc.queryForMap("SELECT message,severity,knowledge_evidence::text AS evidence FROM " + SCHEMA
                + ".alert WHERE zone_id=?", zone.getId());
        String message = persisted.get("message").toString();
        assertThat(message.length()).isLessThanOrEqualTo(1000);
        assertThat(message).contains("Nguồn đã duyệt (" + references + " đoạn):",
                "tầng " + q.path("publication").path("assessedTier").asText(), "…").doesNotContain(url);
        assertThat(persisted.get("severity")).isEqualTo("WARNING");
        assertThat(message.substring(message.indexOf("\nNguồn")).length()).isLessThanOrEqualTo(300);
        var stored = JSON.readTree(persisted.get("evidence").toString()).path("references");
        assertThat(stored.size()).isEqualTo(references);
        var chunks = new HashSet<String>();
        for (var ref : stored) {
            assertThat(ref.path("publicationId").asText()).isEqualTo(publication(q).toString());
            assertThat(ref.path("locator").asText()).isEqualTo(locator);
            assertThat(ref.path("manifestHash").asText()).hasSize(64);
            chunks.add(ref.path("chunkId").asText());
        }
        assertThat(chunks).hasSize(references);
        var notice = ArgumentCaptor.forClass(String.class);
        verify(notifications, times(1)).send(notice.capture());
        assertThat(notice.getValue()).isEqualTo("[" + zone.getCode() + "] " + message);
        assertThat(notice.getValue().length()).isLessThanOrEqualTo(1000);
        verify(primary, times(1)).call(any(Prompt.class));
        verify(fallback, never()).call(any(Prompt.class));
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            if (!SCHEMA.matches("test_gov002_c_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"), "Dropped only " + SCHEMA
                + " from the separate local test database; development/shared DB unchanged.\n");
    }
}
