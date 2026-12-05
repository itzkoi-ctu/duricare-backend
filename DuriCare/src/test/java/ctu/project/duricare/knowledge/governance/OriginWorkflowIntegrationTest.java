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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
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

import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.AgentChatService.Result;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.knowledge.governance.service.KnowledgeCitationReader;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.dto.PublicationWork;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerTestAccess;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.Rejected;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitationSnapshot;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "knowledge.publication.api-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",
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
class OriginWorkflowIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/rag-origin/workflow");

    static String sql(String file) throws Exception {
        return new String(Objects.requireNonNull(OriginWorkflowIntegrationTest.class.getResourceAsStream("/db/" + file))
                .readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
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
            statement.execute(sql("knowledge-origin-expand.sql"));
            statement.execute(sql("knowledge-origin-verifiers.sql"));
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
    @MockitoBean
    AgentChatService chat;
    @MockitoBean
    WeatherService weather;
    @MockitoBean
    VectorStore vectorStore;
    @MockitoBean
    QdrantClient qdrant;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    User admin;
    String adminToken, ownerToken, aToken, bToken, pendingToken;
    User ownerAccount;
    JsonNode aProfile, pendingProfile, bProfile;

    @BeforeEach
    void fixtures() throws Exception {
        when(clock.instant()).thenReturn(Instant.parse("2026-10-18T00:00:00Z"));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        admin = account(Role.ADMIN, null);
        adminToken = jwt.generateAccessToken(admin);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST-KNOWLEDGE").build());
        ownerAccount = account(Role.OWNER, farm);
        ownerToken = jwt.generateAccessToken(ownerAccount);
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
        result.set("origin", declaration("EXTERNAL_REFERENCE", "TEST external organization"));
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
        Long contributor = jdbc.queryForObject(
                "SELECT s.owner_user_id FROM " + SCHEMA + ".knowledge_source s JOIN " + SCHEMA
                        + ".knowledge_source_revision r ON r.source_id=s.id WHERE r.id=?::uuid",
                Long.class, c.path("revision").path("id").asString());
        String contributorToken = jwt.generateAccessToken(users.findById(contributor).orElseThrow());
        return expect("POST", revPath(c) + "/submit", Map.of("version", c.path("revision").path("version").asLong()),
                contributorToken, 200);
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
        var initial = created.path("revision");
        if (!initial.path("origin").path("declarationConfirmed").asBoolean()) {
            var b = saving(created);
            b.set("origin", initial.path("origin").deepCopy());
            ((ObjectNode) b.path("origin")).put("declarationConfirmed", true);
            var saved = expect("PUT", revPath(created), b, aToken, 200);
            var wrapper = JSON.createObjectNode();
            wrapper.set("revision", saved);
            created = wrapper;
        }
        var assignment = assign(submit(created), bProfile);
        var r = assignment.path("revision");
        var decision = JSON.createObjectNode();
        decision.put("version", r.path("version").asLong());
        decision.put("assignmentVersion", assignment.path("version").asLong());
        decision.put("outcome", "APPROVED");
        decision.put("reason", "TEST independent source check");
        decision.put("assessedTier", "C");
        decision.put("tierRationale", "TEST synthetic tier");
        decision.put("conflictOfInterestDeclared", false);
        decision.put("checkedSource", true);
        decision.put("checkedFaithfulness", true);
        decision.put("checkedApplicability", true);
        decision.put("checkedOrigin", true);
        decision.put("originHash", r.path("originHash").asString());
        expect("POST", review(assignment) + "/decision", decision, bToken, 200);
        return expect("GET", "/api/knowledge/revisions/" + r.path("id").asString(), null, adminToken, 200);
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
        doReturn(true).when(activationGate).permitsActivation();
        doReturn(true).when(apiConfig).activationRequested();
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

    @Autowired
    GovernedKnowledgeRepository governedRows;
    @Autowired
    GovernedGateService gates;

    List<KnowledgeHit> activeHits(JsonNode q) {
        openTestGate();
        var l = claim(q);
        var provider = new Provider();
        run(l, provider);
        return governedRows.validate(provider.namespaces.get(l.runId()).stream()
                .map(p -> new GovernedKnowledgeCandidate(p.id(), .9, p.payload())).toList(), null, null);
    }

    @Test
    void pgAuthorityAcceptsOnlyExactActiveRunPayloadAndReference() throws Exception {
        var q = queued();
        var l = claim(q);
        var provider = new Provider();
        openTestGate();
        run(l, provider);
        var point = provider.namespaces.get(l.runId()).get(0);
        var candidate = new GovernedKnowledgeCandidate(point.id(), .9, point.payload());
        var hits = governedRows.validate(List.of(candidate), null, null);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).content()).isEqualTo("TEST content");
        assertThat(hits.get(0).id()).startsWith("G:");
        for (String fault : List.of("publicationId", "revisionId", "chunkId", "content", "contentHash", "manifestHash",
                "chunkHash", "fingerprintHash", "indexRunId", "sourceId", "generation", "private")) {
            var payload = new LinkedHashMap<>(point.payload());
            payload.put(fault, fault.equals("generation") ? 99L : "TEST forged");
            assertThat(
                    governedRows.validate(List.of(new GovernedKnowledgeCandidate(point.id(), .9, payload)), null, null))
                    .isEmpty();
        }
        assertThat(governedRows
                .validate(List.of(new GovernedKnowledgeCandidate(point.id(), Double.NaN, point.payload())), null, null))
                .isEmpty();
        expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
        assertThat(governedRows.validate(List.of(candidate), null, null)).isEmpty();
        assertThat(governedRows.eligible(hits.stream().map(KnowledgeHit::provenance).toList())).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"publication", "run", "source", "revision", "revisionNumber", "chunk", "locator",
            "manifestHash", "contentHash"})
    void gateBRejectsEveryForgedPublicReferenceBeforePersistence(String fault) throws Exception {
        var hits = gates.acceptSelected(activeHits(queued()));
        var h = hits.get(0);
        var p = h.provenance();
        var forged = new KnowledgeProvenance("GOVERNED",
                fault.equals("publication") ? UUID.randomUUID() : p.publicationId(),
                fault.equals("run") ? UUID.randomUUID() : p.indexRunId(),
                fault.equals("source") ? UUID.randomUUID() : p.sourceId(),
                fault.equals("revision") ? UUID.randomUUID() : p.revisionId(),
                fault.equals("revisionNumber") ? p.revisionNumber() + 1 : p.revisionNumber(),
                fault.equals("chunk") ? UUID.randomUUID() : p.chunkId(),
                fault.equals("locator") ? "TEST forged locator" : p.locator(),
                fault.equals("manifestHash") ? "0".repeat(64) : p.manifestHash(),
                fault.equals("contentHash") ? "0".repeat(64) : p.contentHash(), p.tierPolicyVersion());
        var evidence = new GovernedEvidence();
        evidence.accept(List.of(new KnowledgeHit(h.id(), h.content(), h.sourceName(), h.tier(), h.sourceUrl(),
                h.similarity(), h.tierWeight(), h.finalScore(), forged)));
        var writes = new AtomicInteger();
        assertThatThrownBy(() -> gates.admit(evidence, bundle -> {
            writes.incrementAndGet();
            return bundle;
        })).isInstanceOf(Rejected.class);
        assertThat(writes).hasValue(0);
    }

    @Test
    void revokeBeforeAExcludesWhileRevokeBetweenAAndBRejectsWholePersistence() throws Exception {
        var q = queued();
        var hits = activeHits(q);
        var accepted = gates.acceptSelected(hits);
        assertThat(accepted).hasSize(1);
        var collector = new GovernedEvidence();
        collector.accept(accepted);
        expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
        assertThat(gates.acceptSelected(hits)).isEmpty();
        var writes = new AtomicInteger();
        assertThatThrownBy(() -> gates.admit(collector, bundle -> {
            writes.incrementAndGet();
            return "TEST generated answer must disappear";
        })).isInstanceOf(Rejected.class);
        assertThat(writes).hasValue(0);
    }

    @Test
    void bPersistenceFailureRollsBackAndAdmittedBundleSurvivesLaterRevoke() throws Exception {
        var q = queued();
        var hits = gates.acceptSelected(activeHits(q));
        var collector = new GovernedEvidence();
        collector.accept(hits);
        jdbc.execute("CREATE TABLE " + SCHEMA + ".test_output(id int PRIMARY KEY,evidence jsonb)");
        try {
            assertThatThrownBy(() -> gates.admit(collector, bundle -> {
                jdbc.update("INSERT INTO " + SCHEMA + ".test_output VALUES(1,?::jsonb)", bundle);
                throw new IllegalStateException("TEST injected persistence failure");
            })).isInstanceOf(IllegalStateException.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".test_output", Long.class)).isZero();
            gates.admit(collector, bundle -> {
                jdbc.update("INSERT INTO " + SCHEMA + ".test_output VALUES(1,?::jsonb)", bundle);
                return true;
            });
            String before = jdbc.queryForObject("SELECT evidence::text FROM " + SCHEMA + ".test_output", String.class);
            expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            assertThat(jdbc.queryForObject("SELECT evidence::text FROM " + SCHEMA + ".test_output", String.class))
                    .isEqualTo(before);
            assertThat(before).contains("DURI-GOV-GATE-1").doesNotContain("TEST content", "evidenceReference",
                    "reviewerUserId");
        } finally {
            jdbc.execute("DROP TABLE " + SCHEMA + ".test_output");
        }
    }

    @Test
    void sourceShareLockSerializesRevokeWithBAndReleasesBeforeExternalDelivery() throws Exception {
        var q = queued();
        var hits = gates.acceptSelected(activeHits(q));
        var c = new GovernedEvidence();
        c.accept(hits);
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var attempted = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var b = pool.submit(() -> gates.admit(c, bundle -> {
                inside.countDown();
                try {
                    if (!release.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("TEST barrier timeout");
                    }
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                return bundle;
            }));
            assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
            var revoke = pool.submit(() -> {
                attempted.countDown();
                return expect("POST", pub(q) + "/revoke", mutation(2), adminToken, 200);
            });
            assertThat(attempted.await(5, TimeUnit.SECONDS)).isTrue();
            // Independent read-only PG lock observation is the race assertion, not sleep.
            boolean blocked = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (System.nanoTime() < deadline && !blocked) {
                blocked = jdbc.queryForObject(
                        "SELECT EXISTS(SELECT FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND pid<>pg_backend_pid())",
                        Boolean.class);
            }
            assertThat(blocked).isTrue();
            assertThat(revoke.isDone()).isFalse();
            release.countDown();
            assertThat(b.get(10, TimeUnit.SECONDS)).contains("DURI-GOV-GATE-1");
            revoke.get(10, TimeUnit.SECONDS);
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void batchEligibilityKeepsExactStageOrNullAndExactTopic() throws Exception {
        var input = body();
        var first = (ObjectNode) input.path("chunks").get(0);
        first.put("topic", "IRRIGATION").put("stage", "RA_HOA");
        var second = first.deepCopy();
        second.put("title", "TEST null stage").putNull("stage");
        var third = first.deepCopy();
        third.put("title", "TEST other stage").put("stage", "XIET_NUOC");
        var fourth = first.deepCopy();
        fourth.put("title", "TEST other topic").put("topic", "FERTILIZATION");
        ((ArrayNode) input.path("chunks")).add(second).add(third).add(fourth);
        var r = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var q = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        openTestGate();
        var l = claim(q);
        var p = new Provider();
        run(l, p);
        var points = p.namespaces.get(l.runId()).stream()
                .map(v -> new GovernedKnowledgeCandidate(v.id(), .9, v.payload())).toList();
        assertThat(governedRows.validate(points, GrowthStage.RA_HOA, Topic.IRRIGATION)).hasSize(2);
        assertThat(governedRows.validate(points, null, Topic.IRRIGATION)).hasSize(3);
        assertThat(governedRows.validate(points, null, Topic.GENERAL)).isEmpty();
    }

    @Test
    void replacementBetweenAAndBInvalidatesOldSnapshotAndAcceptsOnlyNewRun() throws Exception {
        var firstRevision = approved();
        var first = expect("POST", pubSource(firstRevision), publishBody(firstRevision, 0), adminToken, 202);
        var old = gates.acceptSelected(activeHits(first));
        var collector = new GovernedEvidence();
        collector.accept(old);
        var draft = expect("POST", "/api/knowledge/sources/" + firstRevision.path("sourceId").asText() + "/revisions",
                Map.of("baseRevisionId", firstRevision.path("id").asText(), "baseVersion",
                        firstRevision.path("version").asLong()),
                aToken, 201);
        var created = JSON.createObjectNode();
        created.set("revision", draft);
        var nextRevision = approved(created);
        var next = expect("POST", pubSource(nextRevision), publishBody(nextRevision, 2), adminToken, 202);
        var fresh = gates.acceptSelected(activeHits(next));
        assertThat(fresh).hasSize(1);
        assertThat(value("knowledge_publication", "status", publication(first))).isEqualTo("SUPERSEDED");
        assertThat(gates.acceptSelected(old)).isEmpty();
        var writes = new AtomicInteger();
        assertThatThrownBy(() -> gates.admit(collector, b -> {
            writes.incrementAndGet();
            return true;
        })).isInstanceOf(Rejected.class);
        assertThat(writes).hasValue(0);
        var nextCollector = new GovernedEvidence();
        nextCollector.accept(fresh);
        String admitted = gates.admit(nextCollector, b -> b);
        assertThat(admitted).contains(publication(next).toString()).doesNotContain(publication(first).toString());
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
    ObjectNode declaration(String originClass, String name) {
        var o = JSON.createObjectNode();
        o.put("originClass", originClass);
        o.put("authorState", name == null ? "UNKNOWN" : "NAMED");
        if (name == null) {
            o.putNull("publicAuthorName");
        } else {
            o.put("publicAuthorName", name);
        }
        o.put("declarationConfirmed", true);
        o.put("displayAuthorized", name != null);
        o.put("authorshipEvidence", "TEST documented original responsibility");
        if (name == null) {
            o.putNull("displayAuthorizationEvidence");
        } else {
            o.put("displayAuthorizationEvidence", "TEST public name permission");
        }
        o.putNull("originalExpertUserId");
        return o;
    }

    @Test
    void unknownAuthorPassesNormalSubmissionReviewAndPublicationWithoutInventedBibliography() throws Exception {
        var b = body();
        ((ObjectNode) b.path("metadata")).putNull("authors").putNull("publisher");
        b.set("origin", declaration("EXTERNAL_REFERENCE", null));
        var created = expect("POST", "/api/knowledge/sources", b, aToken, 201);
        var r = approved(created);
        assertThat(r.path("originReviewStatus").asString()).isEqualTo("REVIEWED");
        var publication = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        var hits = activeHits(publication);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).citationSnapshot().originClass()).isEqualTo("EXTERNAL_REFERENCE");
        assertThat(hits.get(0).citationSnapshot().authorState()).isEqualTo("UNKNOWN");
        assertThat(hits.get(0).citationSnapshot().publicAuthorName()).isNull();
        assertThat(JSON.writeValueAsString(hits)).doesNotContain("citationSnapshot", "originalExpertUserId",
                "authorshipEvidence", "publicAuthorName", "EXTERNAL_REFERENCE");
    }

    @Test
    void mixedSourcesShareRetrievalAndPreserveReviewedSnapshotsThroughGateB() throws Exception {
        var external = activeHits(queued());
        var body = body();
        body.set("origin", declaration("EXPERT_AUTHORED", "TEST original specialist"));
        var r = approved(expect("POST", "/api/knowledge/sources", body, adminToken, 201));
        var expert = activeHits(expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202));
        var all = new ArrayList<KnowledgeHit>(external);
        all.addAll(expert);
        var selected = gates.acceptSelected(all);
        var collector = new GovernedEvidence();
        collector.accept(selected);
        String bundle = gates.admit(collector, b -> b);
        assertThat(JSON.readTree(bundle).path("schemaVersion").asInt()).isEqualTo(2);
        var snapshots = collector.citationSnapshots();
        assertThat(snapshots).extracting(KnowledgeCitationSnapshot::originClass).containsExactly("EXTERNAL_REFERENCE",
                "EXPERT_AUTHORED");
        var envelope = KnowledgeCitations.project(snapshots, UUID.randomUUID(), 122L);
        assertThat(envelope.groups()).hasSize(2);
        assertThat(envelope.claimLinks()).isEmpty();
        assertThat(envelope.supportLevel()).isEqualTo("RETRIEVED_CONTEXT");
        var reader = new KnowledgeCitationReader(governedRows);
        assertThat(reader.envelope(bundle, UUID.randomUUID(), 122L).groups()).hasSize(2);
        assertThat(JSON.writeValueAsString(all)).doesNotContain("TEST original specialist",
                "TEST external organization", "originClass", "citationSnapshot");
    }

    @Test
    void omittedOriginPreservesAndExplicitNullClearsOnlyAnOwnedDraft() throws Exception {
        var created = create();
        var save = saving(created);
        var kept = expect("PUT", revPath(created), save, aToken, 200);
        assertThat(kept.path("originHash")).isEqualTo(created.path("revision").path("originHash"));
        save.put("version", kept.path("version").asLong());
        save.putNull("origin");
        var cleared = expect("PUT", revPath(created), save, aToken, 200);
        assertThat(cleared.path("origin").isNull()).isTrue();
        expect("POST", revPath(created) + "/submit", Map.of("version", cleared.path("version").asLong()), aToken, 400);
        expect("PUT", revPath(created), save, adminToken, 403);
    }

    @MockitoSpyBean
    GovernedRetrievalRuntime retrievalRuntime;

    @Autowired
    AgentMessageRepository chatMessages;

    void modelAnswer(List<KnowledgeHit> selected) {
        doReturn(true).when(retrievalRuntime).enabled();
        when(chat.governedEnabled()).thenReturn(true);
        when(chat.ask(anyString(), anyList(), anyString(), any())).thenAnswer(invocation -> {
            var collector = new GovernedEvidence();
            collector.accept(gates.acceptSelected(selected));
            return new Result<>("TEST response with model prose", "TEST-double", collector);
        });
        when(chat.admit(any(), any())).thenAnswer(invocation -> {
            Result<?> result = invocation.getArgument(0);
            Function<String, Object> persistence = invocation.getArgument(1);
            return gates.admit(result.evidence(), persistence);
        });
    }

    @ParameterizedTest
    @CsvSource({"https://example.invalid/Path?Q=AbC,EXTERNAL_REFERENCE",
            "https://example.invalid/Path?Q=AbC,EXPERT_AUTHORED"})
    void freshAndHistoryCitationsOpenOnlyOwnedExactPassages(String url, String originClass) throws Exception {
        var input = body();
        input.withObject("metadata").put("sourceUrl", url);
        input.set("origin", declaration(originClass, "TEST external organization"));
        var revision = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var publication = expect("POST", pubSource(revision), publishBody(revision, 0), adminToken, 202);
        var selected = activeHits(publication);
        assertThat(selected).hasSize(1);
        assertThat(selected.get(0).citationSnapshot().sourceUrl()).isEqualTo(url);
        modelAnswer(selected);
        var zone = expect("POST", "/api/zones", Map.of("farmId", ownerAccount.getFarmId(), "code",
                "TEST-ORIGIN-" + UUID.randomUUID(), "name", "TEST origin scope", "area", 1.0), adminToken, 201);
        var answer = expect("POST", "/api/agent/ask",
                Map.of("question", "TEST source origin", "zoneCode", zone.path("code").asString()), ownerToken, 200);
        var groups = answer.path("citations").path("groups");
        assertThat(groups.size()).isEqualTo(1);
        assertThat(groups.get(0).path("publicAuthorName").asString()).isEqualTo("TEST external organization");
        assertThat(groups.get(0).path("sourceUrl").asString()).isEqualTo(url);
        assertThat(groups.get(0).path("originClass").asString()).isEqualTo(originClass);
        String conversation = answer.path("conversationId").asString();
        String passage = groups.get(0).path("chunks").get(0).path("detailPath").asString();
        var exact = expect("GET", passage, null, ownerToken, 200);
        assertThat(exact.path("content").asString()).isEqualTo("TEST content");
        assertThat(exact.path("contentHash").asString()).isEqualTo(PublicationCanonical.hash("TEST content"));
        var history = expect("GET", "/api/agent/conversations/" + conversation + "/messages", null, ownerToken, 200);
        assertThat(history.get(1).path("citations")).isEqualTo(answer.path("citations"));
        expect("GET", passage, null, adminToken, 404);
        expect("GET", passage, null, aToken, 403);
        expect("GET", passage, null, null, 401);
        expect("GET", passage.substring(0, passage.lastIndexOf('/') + 1) + UUID.randomUUID(), null, ownerToken, 404);
        expect("POST", pub(publication) + "/revoke", mutation(2), adminToken, 200);
        expect("GET", passage, null, ownerToken, 410);
        var afterRevoke = expect("GET", "/api/agent/conversations/" + conversation + "/messages", null, ownerToken,
                200);
        assertThat(afterRevoke.get(1).path("citations")).isEqualTo(answer.path("citations"));
        var owner = ownerAccount;
        var other = farms.saveAndFlush(Farm.builder().name("TEST other farm").build());
        owner.setFarm(other);
        users.saveAndFlush(owner);
        expect("GET", passage, null, jwt.generateAccessToken(owner), 403);
    }

    @Test
    void originChangesRequireFreshReviewAndOldSnapshotKeepsOldAuthor() throws Exception {
        var initial = approved();
        var first = expect("POST", pubSource(initial), publishBody(initial, 0), adminToken, 202);
        var hits = activeHits(first);
        var collector = new GovernedEvidence();
        collector.accept(hits);
        String original = gates.admit(collector, b -> b);
        var next = expect("POST", "/api/knowledge/sources/" + initial.path("sourceId").asString() + "/revisions", Map
                .of("baseRevisionId", initial.path("id").asString(), "baseVersion", initial.path("version").asLong()),
                aToken, 201);
        assertThat(next.path("origin").path("declarationConfirmed").asBoolean()).isFalse();
        var wrapper = JSON.createObjectNode();
        wrapper.set("revision", next);
        var saved = saving(wrapper);
        saved.set("origin", declaration("EXTERNAL_REFERENCE", "TEST updated organization"));
        wrapper.set("revision", expect("PUT", revPath(wrapper), saved, aToken, 200));
        var approved = approved(wrapper);
        var replacement = expect("POST", pubSource(approved), publishBody(approved, 2), adminToken, 202);
        activeHits(replacement);
        var reader = new KnowledgeCitationReader(governedRows);
        assertThat(reader.envelope(original, UUID.randomUUID(), 122L).groups().get(0).publicAuthorName())
                .isEqualTo("TEST external organization");
        assertThatThrownBy(() -> gates.admit(collector, b -> b)).isInstanceOf(GovernedEvidence.Rejected.class);
    }

    @Test
    void originalExpertCannotReviewProxyContributionAndStaleHashRollsBackDecision() throws Exception {
        var input = body();
        var o = declaration("EXPERT_AUTHORED", "TEST expert author");
        o.put("originalExpertUserId", bProfile.path("userId").asLong());
        input.set("origin", o);
        var created = expect("POST", "/api/knowledge/sources", input, adminToken, 201);
        var submitted = submit(created);
        expect("POST", adminRevision(submitted) + "/assign", Map.of("version", submitted.path("version").asLong(),
                "reviewerUserId", bProfile.path("userId").asLong(), "reason", "TEST self author"), adminToken, 400);
        var assignment = assign(submitted, aProfile);
        var revision = assignment.path("revision");
        var request = JSON.createObjectNode();
        request.put("version", revision.path("version").asLong());
        request.put("assignmentVersion", assignment.path("version").asLong());
        request.put("outcome", "APPROVED");
        request.put("reason", "TEST independent review");
        request.put("assessedTier", "C");
        request.put("tierRationale", "TEST rationale");
        request.put("conflictOfInterestDeclared", false);
        request.put("checkedSource", true);
        request.put("checkedFaithfulness", true);
        request.put("checkedApplicability", true);
        request.put("checkedOrigin", true);
        request.put("originHash", "0".repeat(64));
        expect("POST", review(assignment) + "/decision", request, aToken, 409);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_review_decision WHERE revision_id=?::uuid", Long.class,
                revision.path("id").asString())).isZero();
        request.put("originHash", revision.path("originHash").asString());
        expect("POST", review(assignment) + "/decision", request, aToken, 200);
    }

    @Test
    void copiedHistoricalAuthorCanBeCorrectedAfterAccountSuspension() throws Exception {
        var author = expert(true);
        var input = body();
        var declaration = declaration("EXPERT_AUTHORED", "TEST historical expert");
        declaration.put("originalExpertUserId", author.path("userId").asLong());
        input.set("origin", declaration);
        var approved = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        transition(author, "suspend");
        var next = expect("POST", "/api/knowledge/sources/" + approved.path("sourceId").asString() + "/revisions", Map
                .of("baseRevisionId", approved.path("id").asString(), "baseVersion", approved.path("version").asLong()),
                aToken, 201);
        assertThat(next.path("origin").path("declarationConfirmed").asBoolean()).isFalse();
        var wrapped = JSON.createObjectNode();
        wrapped.set("revision", next);
        var request = saving(wrapped);
        request.set("origin", declaration("EXPERT_AUTHORED", "TEST corrected attribution"));
        assertThat(expect("PUT", revPath(wrapped), request, aToken, 200).path("origin").path("originalExpertUserId")
                .isNull()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"REJECTED", "CHANGES_REQUESTED"})
    void independentNegativeDecisionAfterAuthorSuspensionKeepsApprovalStrict(String outcome) throws Exception {
        var author = expert(true);
        var input = body();
        var origin = declaration("EXPERT_AUTHORED", "TEST suspended original author");
        origin.put("originalExpertUserId", author.path("userId").asLong());
        input.set("origin", origin);
        var created = expect("POST", "/api/knowledge/sources", input, adminToken, 201);
        var assignment = assign(submit(created), bProfile);
        var revision = assignment.path("revision");
        String id = revision.path("id").asString();
        String original = jdbc.queryForObject(
                "SELECT declaration::text FROM " + SCHEMA + ".knowledge_revision_origin WHERE revision_id=?::uuid",
                String.class, id);
        transition(author, "suspend");
        var request = JSON.createObjectNode();
        request.put("version", revision.path("version").asLong());
        request.put("assignmentVersion", assignment.path("version").asLong());
        request.put("outcome", "APPROVED");
        request.put("reason", "TEST independent decision after suspension");
        request.put("assessedTier", "C");
        request.put("tierRationale", "TEST rationale");
        request.put("conflictOfInterestDeclared", false);
        request.put("checkedSource", true);
        request.put("checkedFaithfulness", true);
        request.put("checkedApplicability", true);
        request.put("checkedOrigin", true);
        request.put("originHash", revision.path("originHash").asString());
        expect("POST", review(assignment) + "/decision", request, bToken, 400);
        assertThat(scopedCount("knowledge_review_decision", "revision_id", id)).isZero();
        assertThat(scopedCount("knowledge_decision_origin", "revision_id", id)).isZero();
        request.put("outcome", outcome);
        request.put("assessedTier", "UNKNOWN");
        request.putNull("tierRationale");
        request.put("checkedSource", false);
        request.put("checkedFaithfulness", false);
        request.put("checkedApplicability", false);
        request.put("checkedOrigin", false);
        request.putNull("originHash");
        var result = expect("POST", review(assignment) + "/decision", request, bToken, 200);
        assertThat(result.path("revision").path("status").asString()).isEqualTo(outcome);
        assertThat(result.path("assignment").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(scopedCount("knowledge_review_decision", "revision_id", id)).isEqualTo(1);
        assertThat(scopedCount("knowledge_decision_origin", "revision_id", id)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT declaration::text FROM " + SCHEMA + ".knowledge_revision_origin WHERE revision_id=?::uuid",
                String.class, id)).isEqualTo(original);
        var closed = result.path("revision");
        expect("POST", pubSource(closed), publishBody(closed, 0), adminToken, 400);
        assertThat(scopedCount("knowledge_publication", "revision_id", id)).isZero();
    }

    @Test
    void authorSuspensionAfterApprovalStillPreventsPublication() throws Exception {
        var author = expert(true);
        var input = body();
        var origin = declaration("EXPERT_AUTHORED", "TEST author");
        origin.put("originalExpertUserId", author.path("userId").asLong());
        input.set("origin", origin);
        var revision = approved(expect("POST", "/api/knowledge/sources", input, adminToken, 201));
        transition(author, "suspend");
        expect("POST", pubSource(revision), publishBody(revision, 0), adminToken, 400);
        assertThat(scopedCount("knowledge_publication", "revision_id", revision.path("id").asString())).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 12})
    void completionKpr4RetainsAtomicActivationUnderSyntheticSqlLatency(int chunkCount) throws Exception {
        var input = body();
        var chunks = input.withArray("chunks");
        var prototype = chunks.get(0).deepCopy();
        for (int i = 1; i < chunkCount; i++) {
            var c = prototype.deepCopy();
            ((ObjectNode) c).put("title", "TEST latency chunk " + i);
            chunks.add(c);
        }
        var revision = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var q = expect("POST", pubSource(revision), publishBody(revision, 0), adminToken, 202);
        var lease = claim(q);
        assertThat(workerStore.progress(lease, "EMBED")).isTrue();
        assertThat(workerStore.progress(lease, "INDEX")).isTrue();
        assertThat(workerStore.progress(lease, "VERIFY")).isTrue();
        var points = PublicationWorkerVerification.chunks(lease).stream()
                .map(c -> PublicationWorkerVerification.point(lease, c, new float[]{1, 0, 0})).toList();
        var receipt = PublicationWorkerVerification.verify(lease, points, points, chunkCount);
        var delayed = new PublicationSqlLatency(jdbc.getDataSource(), 350);
        var slowJdbc = new JdbcTemplate(delayed);
        var schema = new PublicationSchema(slowJdbc, SCHEMA, false);
        var config = new PublicationConfig(true, true, true, true, "TEST-model", "TEST-fixed", 3, fp.collection(),
                "duricare_knowledge");
        var beans = new DefaultListableBeanFactory();
        var query = mock(GovernedQueryPort.class);
        when(query.fingerprint()).thenReturn(fp);
        beans.registerSingleton("query", query);
        var runtime = new GovernedRetrievalRuntime(true, 8, config, schema,
                new GovernedEvidenceSchema(slowJdbc, SCHEMA), new KnowledgeProperties(),
                beans.getBeanProvider(GovernedQueryPort.class));
        beans.registerSingleton("runtime", runtime);
        var gate = new PublicationActivationGate(beans.getBeanProvider(GovernedRetrievalRuntime.class));
        var store = new PublicationWorkerStore(new PublicationRepository(slowJdbc, SCHEMA), schema, gate, config,
                new DataSourceTransactionManager(delayed));
        long start = System.nanoTime();
        Throwable failure = catchThrowable(() -> assertThat(store.complete(lease, receipt)).isTrue());
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        Path evidence = Path.of("target/kpr4-latency-" + chunkCount + ".json");
        Files.writeString(evidence,
                JSON.writeValueAsString(Map.of("syntheticSqlDelayMillis", 350, "chunkCount", chunkCount, "statements",
                        delayed.statements.get(), "elapsedMillis", elapsedMillis, "outcome",
                        failure == null ? "COMMITTED" : failure.getClass().getName())) + "\n");
        assertThat(failure).isNull();
        assertThat(value("knowledge_publication", "status", lease.publicationId())).isEqualTo("ACTIVE");
        assertThat(value("knowledge_publication", "accepted_run_id", lease.publicationId()))
                .isEqualTo(lease.runId().toString());
        assertThat(value("knowledge_publication_job", "status", lease.jobId())).isEqualTo("SUCCEEDED");
        assertThat(value("knowledge_publication_run", "verified_points", lease.runId()))
                .isEqualTo(Integer.toString(chunkCount));
        assertThat(value("knowledge_publication_run", "receipt_hash", lease.runId())).isNotBlank();
        verify(query, never()).embed(anyString());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_publication_event WHERE run_id=? AND action='ACTIVATED'",
                Integer.class, lease.runId())).isEqualTo(1);
    }

}
