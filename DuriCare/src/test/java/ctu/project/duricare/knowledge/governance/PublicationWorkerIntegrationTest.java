package ctu.project.duricare.knowledge.governance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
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
import ctu.project.duricare.knowledge.publication.repository.PublicationStoreTestAccess;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerTestAccess;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import org.springframework.transaction.support.TransactionTemplate;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.fail;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyMap;
import static org.mockito.Mockito.anySet;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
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
class PublicationWorkerIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/publication-worker/http");

    static String sql(String file) throws Exception {
        return new String(
                Objects.requireNonNull(PublicationWorkerIntegrationTest.class.getResourceAsStream("/db/" + file))
                        .readAllBytes(),
                StandardCharsets.UTF_8).replace("__SCHEMA__", SCHEMA);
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
            // Exercise workers against the explicitly migrated canonical/catalog pair.
            statement.execute(sql("knowledge-publication-canonical-apply.sql"));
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
        final List<UUID> counts = Collections.synchronizedList(new ArrayList<>());
        volatile Runnable beforeCount = () -> { };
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
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            beforeCount.run();
            counts.add(r);
            if (fault.equals("countFailure")) {
                throw new PublicationWork.Failure("VECTOR_UNAVAILABLE", false);
            }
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

    @Test
    void verifiedWorkerWaitsForGateAndNeverLeaksPrivateFieldsOrChangesHeadVersion() throws Exception {
        var q = queued();
        var l = claim(q);
        var provider = new Provider();
        long decisions = count("knowledge_review_decision"), audit = count("knowledge_audit_event");
        run(l, provider);
        assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("WAITING_GATE");
        assertThat(value("knowledge_publication_job", "phase", l.jobId())).isEqualTo("ACTIVATE");
        assertThat(value("knowledge_publication_job", "lease_owner", l.jobId())).isNull();
        assertThat(value("knowledge_publication_job", "current_run_id", l.jobId())).isNull();
        assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("VERIFIED");
        assertThat(value("knowledge_publication_run", "receipt_hash", l.runId())).hasSize(64);
        var detail = expect("GET", pub(q), null, adminToken, 200);
        assertThat(detail.path("publication").path("status").asText()).isEqualTo("PENDING");
        assertThat(detail.path("head").path("version").asLong()).isEqualTo(1);
        assertThat(detail.path("acceptedIndexRunId").isNull()).isTrue();
        assertThat(provider.content).containsExactly("TEST content");
        assertThat(provider.namespaces.get(l.runId())).hasSize(1);
        assertThat(provider.namespaces.get(l.runId()).get(0).payload()).doesNotContainKeys("authors", "originalExcerpt",
                "evidenceReference", "reason", "reviewerUserId");
        assertThat(count("knowledge_review_decision")).isEqualTo(decisions);
        assertThat(count("knowledge_audit_event")).isEqualTo(audit);
    }

    @Test
    void competingClaimsUseIndependentTransactionsWithOneWinner() throws Exception {
        var q = queued();
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                start.await();
                return claim(q);
            });
            var b = pool.submit(() -> {
                start.await();
                return claim(q);
            });
            start.countDown();
            var results = Arrays.asList(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertThat(results.stream().filter(Objects::nonNull).toList()).hasSize(1);
            assertThat(scopedCount("knowledge_publication_run", "job_id", job(q).toString())).isEqualTo(1);
            assertThat(value("knowledge_publication_job", "claim_count", job(q))).isEqualTo("1");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void claimAuditFailureRollsBackJobRunAndFence() throws Exception {
        var q = queued();
        PublicationStoreTestAccess.event(
                doThrow(new DataIntegrityViolationException("TEST injected claim audit failure")).when(workerStore),
                any(), eq("CLAIMED"), any(), any());
        assertThatThrownBy(() -> claim(q)).isInstanceOf(DataAccessException.class);
        assertThat(value("knowledge_publication_job", "status", job(q))).isEqualTo("QUEUED");
        assertThat(value("knowledge_publication_job", "fence", job(q))).isEqualTo("0");
        assertThat(scopedCount("knowledge_publication_run", "job_id", job(q).toString())).isZero();
    }

    @Test
    void staleOwnerFenceLeaseAndCompletedResponseCannotAdvanceOrRenew() throws Exception {
        var q = queued();
        var l = claim(q);
        var wrong = new PublicationWork.Lease(l.sourceId(), l.publicationId(), l.jobId(), l.runId(), UUID.randomUUID(),
                l.fence(), l.claimCount(), l.generation(), l.kind(), l.fingerprint(), l.manifest(), l.manifestHash(),
                l.fingerprintHash(), l.cleanupRuns());
        assertThat(workerStore.renew(wrong)).isEqualTo(PublicationWorkerStore.Renewal.LOST);
        assertThat(workerStore.progress(wrong, "EMBED")).isFalse();
        assertThat(workerStore.renew(l)).isEqualTo(PublicationWorkerStore.Renewal.RENEWED);
        age(l.jobId(), l.runId(), true, false);
        assertThat(workerStore.renew(l)).isEqualTo(PublicationWorkerStore.Renewal.LOST);
        assertThat(workerStore.progress(l, "EMBED")).isFalse();
        assertThat(workerStore.complete(l, Map.of())).isFalse();
        assertThat(workerStore.expireLeases()).isGreaterThanOrEqualTo(1);
        assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("EXPIRED");
        age(l.jobId(), null, false, false);
        var takeover = claim(q);
        assertThat(takeover.runId()).isNotEqualTo(l.runId());
        assertThat(takeover.fence()).isGreaterThan(l.fence());
        assertThat(workerStore.complete(l, Map.of())).isFalse();
        run(takeover, new Provider());
        assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("WAITING_GATE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "extra", "hash", "private", "dimension", "nan"})
    void wrongReadbackPermanentlyFailsAndCannotBecomeActive(String fault) throws Exception {
        var q = queued();
        var l = claim(q);
        var provider = new Provider();
        provider.fault = fault;
        run(l, provider);
        assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("FAILED");
        assertThat(value("knowledge_publication_job", "error_code", l.jobId())).isEqualTo("MANIFEST_MISMATCH");
        assertThat(value("knowledge_publication_run", "receipt_hash", l.runId())).isNull();
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("PENDING");
    }

    @Test
    void ambiguousUpsertRetryUsesNewNamespaceAndImmutableManifest() throws Exception {
        var q = queued();
        var first = claim(q);
        var provider = new Provider();
        provider.fault = "upsertTimeout";
        run(first, provider);
        assertThat(value("knowledge_publication_job", "status", first.jobId())).isEqualTo("RETRY_WAIT");
        assertThat(provider.namespaces.get(first.runId())).hasSize(1);
        String manifest = value("knowledge_publication", "manifest_hash", first.publicationId());
        age(first.jobId(), null, false, false);
        var next = claim(q);
        provider.fault = "";
        run(next, provider);
        assertThat(next.runId()).isNotEqualTo(first.runId());
        assertThat(provider.namespaces.get(next.runId()).get(0).id())
                .isNotEqualTo(provider.namespaces.get(first.runId()).get(0).id());
        assertThat(value("knowledge_publication", "manifest_hash", first.publicationId())).isEqualTo(manifest);
        assertThat(value("knowledge_publication_job", "status", next.jobId())).isEqualTo("WAITING_GATE");
    }

    @Test
    void fiveClaimsBudgetAndPgBackoffAreEnforcedThenAdminRetryCreatesNewJob() throws Exception {
        var q = queued();
        var provider = new Provider();
        provider.fault = "timeout";
        for (int i = 1; i <= 5; i++) {
            var l = claim(q);
            assertThat(l.claimCount()).isEqualTo(i);
            run(l, provider);
            if (i < 5) {
                double delay = jdbc.queryForObject("SELECT extract(epoch FROM next_attempt_at-clock_timestamp()) FROM "
                        + SCHEMA + ".knowledge_publication_job WHERE id=?", Double.class, l.jobId());
                assertThat(delay).isBetween((double) PublicationStoreTestAccess.backoff(i) - 3,
                        (double) PublicationStoreTestAccess.backoff(i));
                age(l.jobId(), null, false, false);
            }
        }
        assertThat(value("knowledge_publication_job", "status", job(q))).isEqualTo("FAILED");
        assertThat(value("knowledge_publication_job", "next_attempt_at", job(q))).isNull();
        assertThat(claim(q)).isNull();
        var retried = expect("POST", pub(q) + "/retry", mutation(1), adminToken, 202);
        assertThat(job(retried)).isNotEqualTo(job(q));
        assertThat(value("knowledge_publication_job", "previous_job_id", job(retried))).isEqualTo(job(q).toString());
    }

    @Test
    void gateOpeningRebuildsWithFreshRunAndActivationAuditFailureIsAtomic() throws Exception {
        var q = queued();
        var provider = new Provider();
        var first = claim(q);
        run(first, provider);
        openTestGate();
        assertThat(workerStore.resumeWaiting()).isGreaterThanOrEqualTo(1);
        var next = claim(q);
        assertThat(next.runId()).isNotEqualTo(first.runId());
        PublicationStoreTestAccess.event(
                doThrow(new DataIntegrityViolationException("TEST activation audit fault")).when(workerStore), eq(next),
                eq("ACTIVATED"), any(), any());
        run(next, provider);
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("PENDING");
        assertThat(value("knowledge_publication", "accepted_run_id", publication(q))).isNull();
        assertThat(
                jdbc.queryForObject("SELECT version FROM " + SCHEMA + ".knowledge_publication_head WHERE source_id=?",
                        Long.class, next.sourceId()))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA
                        + ".knowledge_publication_event WHERE publication_id=? AND action='ACTIVATED'",
                Long.class, publication(q))).isZero();
    }

    @Test
    void staleExternalWriterAfterRevokeAndCleanupOnlyCreatesOrphanThenReconciles() throws Exception {
        var q = queued();
        var l = claim(q);
        var provider = new Provider();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pool = Executors.newSingleThreadExecutor();
        provider.beforeUpsert = () -> {
            entered.countDown();
            try {
                assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        };
        var w = engine(provider);
        var running = pool.submit(() -> PublicationWorkerTestAccess.execute(w, l));
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var revoked = expect("POST", pub(q) + "/revoke", mutation(1), adminToken, 200);
            assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("CANCELLED");
            var clean = workerStore.claim(job(revoked), UUID.randomUUID());
            run(clean, provider);
            assertThat(value("knowledge_publication_job", "status", clean.jobId())).isEqualTo("SUCCEEDED");
            release.countDown();
            running.get(10, TimeUnit.SECONDS);
            assertThat(provider.namespaces.get(l.runId())).hasSize(1);
            assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("REVOKED");
            age(l.jobId(), l.runId(), false, true);
            assertThat(queueOrphansForFixture(workerStore)).isGreaterThanOrEqualTo(1);
            UUID cleanupJob = jdbc.queryForObject("SELECT id FROM " + SCHEMA
                    + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP' AND status='QUEUED'",
                    UUID.class, publication(q));
            run(workerStore.claim(cleanupJob, UUID.randomUUID()), provider);
            assertThat(provider.namespaces).doesNotContainKey(l.runId());
            assertThat(provider.deletions).containsOnly(l.runId());
        } finally {
            release.countDown();
            w.close();
            pool.shutdownNow();
        }
    }

    @Test
    void replacementKeepsOldActiveOnFailureThenSwitchesHeadAndQueuesExactCleanup() throws Exception {
        openTestGate();
        var firstRevision = approved();
        var first = expect("POST", pubSource(firstRevision), publishBody(firstRevision, 0), adminToken, 202);
        var provider = new Provider();
        var firstRun = claim(first);
        run(firstRun, provider);
        assertThat(value("knowledge_publication", "status", publication(first))).isEqualTo("ACTIVE");
        var draft = expect("POST", "/api/knowledge/sources/" + firstRevision.path("sourceId").asText() + "/revisions",
                Map.of("baseRevisionId", firstRevision.path("id").asText(), "baseVersion",
                        firstRevision.path("version").asLong()),
                aToken, 201);
        var created = JSON.createObjectNode();
        created.set("revision", draft);
        var nextRevision = approved(created);
        var second = expect("POST", pubSource(nextRevision), publishBody(nextRevision, 2), adminToken, 202);
        var bad = claim(second);
        provider.fault = "missing";
        run(bad, provider);
        assertThat(value("knowledge_publication", "status", publication(first))).isEqualTo("ACTIVE");
        assertThat(provider.namespaces.get(firstRun.runId())).hasSize(1);
        var retry = expect("POST", pub(second) + "/retry", mutation(3), adminToken, 202);
        provider.fault = "";
        var newRun = claim(retry);
        run(newRun, provider);
        assertThat(value("knowledge_publication", "status", publication(first))).isEqualTo("SUPERSEDED");
        assertThat(value("knowledge_publication", "status", publication(second))).isEqualTo("ACTIVE");
        var detail = expect("GET", pub(second), null, adminToken, 200);
        assertThat(detail.path("head").path("version").asLong()).isEqualTo(5);
        assertThat(detail.path("acceptedIndexRunId").asText()).isEqualTo(newRun.runId().toString());
        UUID cleanup = jdbc.queryForObject(
                "SELECT id FROM " + SCHEMA
                        + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP' AND status='QUEUED'",
                UUID.class, publication(first));
        run(workerStore.claim(cleanup, UUID.randomUUID()), provider);
        assertThat(provider.namespaces).doesNotContainKey(firstRun.runId());
        assertThat(provider.namespaces.get(newRun.runId())).hasSize(1);
        assertThat(provider.deletions).doesNotContain(newRun.runId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"BEFORE_UPSERT", "AFTER_PARTIAL_UPSERT", "AFTER_FULL_UPSERT", "AFTER_VERIFY"})
    void crashAtEachExternalBoundaryReclaimsFreshRunWithoutAcceptingPartialProof(String boundary) throws Exception {
        var input = body();
        var chunk = (ObjectNode) input.path("chunks").get(0).deepCopy();
        chunk.put("title", "TEST second chunk");
        chunk.put("content", "TEST second exact content");
        ((ArrayNode) input.path("chunks")).add(chunk);
        var r = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var q = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        var l = claim(q);
        var provider = new Provider();
        var expected = PublicationWorkerVerification.chunks(l).stream()
                .map(c -> PublicationWorkerVerification.point(l, c, new float[]{1, 0, 0})).toList();
        workerStore.progress(l, "EMBED");
        if (!boundary.equals("BEFORE_UPSERT")) {
            workerStore.progress(l, "INDEX");
            provider.upsert(l.publicationId(), l.runId(),
                    boundary.equals("AFTER_PARTIAL_UPSERT") ? expected.subList(0, 1) : expected);
            if (boundary.equals("AFTER_VERIFY")) {
                workerStore.progress(l, "VERIFY");
                PublicationWorkerVerification.verify(l, expected, provider.read(l.publicationId(), l.runId(),
                        expected.stream().map(PublicationWork.Point::id).toList()), 2);
            }
        }
        // Simulated process death: do not call fail/complete. Expiry/restart is actual store logic.
        assertThat(value("knowledge_publication_run", "receipt_hash", l.runId())).isNull();
        age(l.jobId(), l.runId(), true, false);
        workerStore.expireLeases();
        age(l.jobId(), null, false, false);
        var restarted = claim(q);
        assertThat(restarted.runId()).isNotEqualTo(l.runId());
        run(restarted, provider);
        assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("EXPIRED");
        assertThat(value("knowledge_publication_job", "status", restarted.jobId())).isEqualTo("WAITING_GATE");
        assertThat(provider.namespaces.get(restarted.runId())).hasSize(2);
        assertThat(workerStore.complete(l, Map.of())).isFalse();
    }

    @Test
    void crashAfterActivationCommitCannotProduceSecondActivationOrHeadIncrement() throws Exception {
        openTestGate();
        var q = queued();
        var l = claim(q);
        run(l, new Provider());
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("ACTIVE");
        assertThat(workerStore.complete(l, Map.of())).isFalse();
        assertThat(claim(q)).isNull();
        assertThat(workerStore.candidates()).doesNotContain(l.jobId());
        assertThat(
                jdbc.queryForObject("SELECT version FROM " + SCHEMA + ".knowledge_publication_head WHERE source_id=?",
                        Long.class, l.sourceId()))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA
                        + ".knowledge_publication_event WHERE publication_id=? AND action='ACTIVATED'",
                Long.class, l.publicationId())).isEqualTo(1);
    }

    @Test
    void independentSourcesClaimConcurrentlyAndCrossSourceRunBindingIsRejected() throws Exception {
        var a = queued();
        var b = queued();
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var one = pool.submit(() -> {
                start.await();
                return claim(a);
            });
            var two = pool.submit(() -> {
                start.await();
                return claim(b);
            });
            start.countDown();
            var l1 = one.get(10, TimeUnit.SECONDS);
            var l2 = two.get(10, TimeUnit.SECONDS);
            assertThat(l1).isNotNull();
            assertThat(l2).isNotNull();
            assertThat(l1.sourceId()).isNotEqualTo(l2.sourceId());
            assertThatThrownBy(
                    () -> jdbc.update("UPDATE " + SCHEMA + ".knowledge_publication_job SET current_run_id=? WHERE id=?",
                            l1.runId(), l2.jobId()))
                    .isInstanceOf(DataAccessException.class);
            run(l1, new Provider());
            run(l2, new Provider());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void databaseIndependentlyRejectsForgedProofAndHistoryEditsWithoutPartialCommit() throws Exception {
        var q = queued();
        var l = claim(q);
        var forged = PublicationCanonical.object("kind", "INDEX", "publicationId", l.publicationId(), "jobId",
                l.jobId(), "runId", l.runId(), "fence", l.fence(), "manifestHash", l.manifestHash(), "fingerprintHash",
                l.fingerprintHash(), "points", List.of());
        assertThatThrownBy(() -> workerStore.complete(l, forged)).isInstanceOf(RuntimeException.class);
        assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("RUNNING");
        assertThat(value("knowledge_publication_run", "receipt_hash", l.runId())).isNull();
        assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("RUNNING");
        run(l, new Provider());
        String receipt = value("knowledge_publication_run", "receipt_hash", l.runId());
        assertThatThrownBy(
                () -> jdbc.update("UPDATE " + SCHEMA + ".knowledge_publication_run SET receipt_hash=? WHERE id=?",
                        "e".repeat(64), l.runId()))
                .isInstanceOf(DataAccessException.class);
        assertThat(value("knowledge_publication_run", "receipt_hash", l.runId())).isEqualTo(receipt);
        assertThatThrownBy(
                () -> jdbc.update("DELETE FROM " + SCHEMA + ".knowledge_publication_event WHERE publication_id=?",
                        l.publicationId()))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE " + SCHEMA
                + ".knowledge_publication SET manifest=manifest||'{\"authors\":\"TEST private\"}'::jsonb WHERE id=?",
                l.publicationId())).isInstanceOf(DataAccessException.class);
    }

    @Test
    void cleanupOutageExhaustsBudgetThenExplicitAdminRetryPreservesRevoke() throws Exception {
        var q = queued();
        var l = claim(q);
        var provider = new Provider();
        run(l, provider);
        var revoked = expect("POST", pub(q) + "/revoke", mutation(1), adminToken, 200);
        provider.fault = "deleteFailure";
        for (int i = 1; i <= 5; i++) {
            var cleanup = claim(revoked);
            run(cleanup, provider);
            assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("REVOKED");
            if (i < 5) {
                age(cleanup.jobId(), null, false, false);
            }
        }
        assertThat(value("knowledge_publication_job", "status", job(revoked))).isEqualTo("FAILED");
        var retry = expect("POST", "/api/admin/knowledge/publication-jobs/" + job(revoked) + "/retry-cleanup",
                mutation(2), adminToken, 202);
        provider.fault = "";
        run(claim(retry), provider);
        assertThat(job(retry)).isNotEqualTo(job(revoked));
        assertThat(value("knowledge_publication_job", "status", job(retry))).isEqualTo("SUCCEEDED");
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("REVOKED");
        assertThat(provider.namespaces).doesNotContainKey(l.runId());
        assertThat(provider.deletions).containsOnly(l.runId());
    }

    @Test
    void exhaustedWaitingGateCannotConsumeSixthClaimAndDoesNotReuseReceipt() throws Exception {
        var q = queued();
        var provider = new Provider();
        provider.fault = "timeout";
        for (int i = 1; i <= 4; i++) {
            var failed = claim(q);
            run(failed, provider);
            age(failed.jobId(), null, false, false);
        }
        provider.fault = "";
        var finalRun = claim(q);
        run(finalRun, provider);
        assertThat(value("knowledge_publication_job", "status", job(q))).isEqualTo("WAITING_GATE");
        String receipt = value("knowledge_publication_run", "receipt_hash", finalRun.runId());
        openTestGate();
        workerStore.resumeWaiting();
        assertThat(value("knowledge_publication_job", "status", job(q))).isEqualTo("FAILED");
        assertThat(value("knowledge_publication_job", "claim_count", job(q))).isEqualTo("5");
        assertThat(value("knowledge_publication_job", "error_code", job(q))).isEqualTo("RETRY_EXHAUSTED");
        assertThat(claim(q)).isNull();
        assertThat(value("knowledge_publication_run", "receipt_hash", finalRun.runId())).isEqualTo(receipt);
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("PENDING");
    }

    @Test
    void cleanupCannotTargetAcceptedActiveRunForeignPublicationOrWildcard() throws Exception {
        openTestGate();
        var q = queued();
        var l = claim(q);
        run(l, new Provider());
        var targets = List.of(
                PublicationCanonical
                        .encode(PublicationCanonical.object("publicationId", l.publicationId(), "indexRunIds", null)),
                PublicationCanonical.encode(PublicationCanonical.object("publicationId", l.publicationId(),
                        "indexRunIds", List.of(l.runId()))),
                PublicationCanonical.encode(PublicationCanonical.object("publicationId", l.publicationId(),
                        "indexRunIds", List.of(UUID.randomUUID()))));
        for (String target : targets) {
            assertThatThrownBy(() -> jdbc.update("INSERT INTO " + SCHEMA
                    + ".knowledge_publication_job(id,publication_id,kind,status,created_at,updated_at,cleanup_target) VALUES (?,?,'CLEANUP','QUEUED',clock_timestamp(),clock_timestamp(),?::jsonb)",
                    UUID.randomUUID(), l.publicationId(), target)).isInstanceOf(DataAccessException.class);
        }
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("ACTIVE");
    }

    @Test
    void sealedWaitingRunAndRevokeHistoryCannotBeRewrittenOrForgedByWorkerEvents() throws Exception {
        var q = queued();
        var l = claim(q);
        run(l, new Provider());
        assertThatThrownBy(() -> jdbc.update("UPDATE " + SCHEMA
                + ".knowledge_publication_run SET last_lease_until=last_lease_until+interval '1 hour' WHERE id=?",
                l.runId())).isInstanceOf(DataAccessException.class);
        for (String action : List.of("REQUESTED", "ACTIVATED", "CLEANUP_SUCCEEDED")) {
            assertThatThrownBy(() -> jdbc.update("INSERT INTO " + SCHEMA
                    + ".knowledge_publication_event(id,source_id,publication_id,job_id,run_id,actor_kind,occurred_at,action) VALUES (?,?,?,?,?,'WORKER',clock_timestamp(),?)",
                    UUID.randomUUID(), l.sourceId(), l.publicationId(), l.jobId(), l.runId(), action))
                    .isInstanceOf(DataAccessException.class);
        }
        expect("POST", pub(q) + "/revoke", mutation(1), adminToken, 200);
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE " + SCHEMA
                        + ".knowledge_publication SET accepted_run_id=?,activated_at=clock_timestamp() WHERE id=?",
                l.runId(), l.publicationId())).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE " + SCHEMA + ".knowledge_publication SET revoked_at=revoked_at+interval '1 hour' WHERE id=?",
                l.publicationId())).isInstanceOf(DataAccessException.class);
        assertThat(value("knowledge_publication", "accepted_run_id", l.publicationId())).isNull();
        assertThat(value("knowledge_publication", "status", l.publicationId())).isEqualTo("REVOKED");
    }

    @Test
    void disabledActivationFlagWinsEvenIfFixtureGateReportsReady() throws Exception {
        doAnswer(invocation -> true).when(activationGate).permitsActivation();
        assertThat(apiConfig.activationRequested()).isFalse();
        var q = queued();
        var l = claim(q);
        run(l, new Provider());
        assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("WAITING_GATE");
        assertThat(workerStore.resumeWaiting()).isZero();
        assertThat(value("knowledge_publication", "status", l.publicationId())).isEqualTo("PENDING");
    }

    @Test
    void twoExpiredLeasesOnOneSourceMustRecoverIndependently() throws Exception {
        var first = queued();
        var old = claim(first);
        assertThat(old).isNotNull();
        var revoked = expect("POST", pub(first) + "/revoke", mutation(1), adminToken, 200);
        var cleanup = claim(revoked);
        assertThat(cleanup).isNotNull();
        var revision = expect("GET",
                "/api/knowledge/revisions/" + first.path("publication").path("revisionId").asText(), null, adminToken,
                200);
        var second = expect("POST", pubSource(revision), publishBody(revision, 2), adminToken, 202);
        var index = claim(second);
        assertThat(index).isNotNull();
        assertThat(index.sourceId()).isEqualTo(cleanup.sourceId());
        age(cleanup.jobId(), cleanup.runId(), true, false);
        age(index.jobId(), index.runId(), true, false);
        assertThat(workerStore.renew(cleanup)).isEqualTo(PublicationWorkerStore.Renewal.LOST);
        assertThat(workerStore.progress(index, "EMBED")).isFalse();
        assertThat(workerStore.complete(index, Map.of())).isFalse();
        assertThat(workerStore.expireLeases()).isGreaterThanOrEqualTo(2);
        for (var l : List.of(cleanup, index)) {
            assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("RETRY_WAIT");
            assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("EXPIRED");
            assertThat(value("knowledge_publication_job", "fence", l.jobId())).isEqualTo(Long.toString(l.fence() + 1));
            assertThat(workerStore.renew(l)).isEqualTo(PublicationWorkerStore.Renewal.LOST);
            assertThat(workerStore.complete(l, Map.of())).isFalse();
        }
        age(cleanup.jobId(), null, false, false);
        age(index.jobId(), null, false, false);
        var recoveredCleanup = claim(revoked);
        var recoveredIndex = claim(second);
        assertThat(recoveredCleanup.runId()).isNotEqualTo(cleanup.runId());
        assertThat(recoveredIndex.runId()).isNotEqualTo(index.runId());
        run(recoveredCleanup, new Provider());
        run(recoveredIndex, new Provider());
        assertThat(value("knowledge_publication_job", "status", cleanup.jobId())).isEqualTo("SUCCEEDED");
        assertThat(value("knowledge_publication_job", "status", index.jobId())).isEqualTo("WAITING_GATE");
    }

    @Test
    void coherenceStillRejectsRunLeaseMismatchWithoutChangingTheLiveClaim() throws Exception {
        var q = queued();
        var l = claim(q);
        assertThatThrownBy(() -> jdbc.update("UPDATE " + SCHEMA
                + ".knowledge_publication_run SET last_lease_until=last_lease_until+interval '1 second' WHERE id=?",
                l.runId())).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Incoherent live run");
        assertThat(workerStore.renew(l)).isEqualTo(PublicationWorkerStore.Renewal.RENEWED);
        run(l, new Provider());
        assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("WAITING_GATE");
    }

    List<PublicationWork.Lease> terminalOrphans(JsonNode original, int count) throws Exception {
        var result = new ArrayList<PublicationWork.Lease>();
        var current = original;
        for (int i = 0; i < count; i++) {
            var l = claim(current);
            assertThat(l).isNotNull();
            assertThat(workerStore.fail(l, "MANIFEST_MISMATCH", true)).isTrue();
            age(l.jobId(), l.runId(), false, true);
            result.add(l);
            if (i + 1 < count) {
                current = expect("POST", pub(original) + "/retry", mutation(i + 1), adminToken, 202);
            }
        }
        return result;
    }

    @Test
    void emptyOrphanNamespaceDoesNotCreateCleanupJobs() throws Exception {
        var q = queued();
        terminalOrphans(q, 1);
        long before = jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP'", Long.class, publication(q));
        var worker = engine(new Provider());
        try {
            PublicationWorkerTestAccess.reconcile(worker);
        } finally {
            worker.close();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP'", Long.class, publication(q)))
                .isEqualTo(before);
    }

    PublicationWork.OrphanNamespace orphanHint(JsonNode q) {
        return workerStore.orphanCandidates(Set.of(), null, 100).stream()
                .filter(h -> h.publicationId().equals(publication(q))).findFirst().orElseThrow();
    }

    // Isolate scheduling hints from other test methods; enqueue/locks/receipts still use real PG.
    void onlyOrphanHint(PublicationWork.OrphanNamespace hint) {
        doAnswer(call -> {
            Set<UUID> recent = call.getArgument(0);
            return recent.contains(hint.runId()) ? List.of() : List.of(hint);
        }).when(workerStore).orphanCandidates(anySet(), nullable(UUID.class), anyInt(), anyMap());
    }

    long cleanupJobs(JsonNode q) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP'", Long.class, publication(q));
    }

    @Test
    void positiveOrphanProbeQueuesOnceThenUsesExistingVerifiedCleanup() throws Exception {
        var q = queued();
        var old = terminalOrphans(q, 1).get(0);
        var hint = orphanHint(q);
        onlyOrphanHint(hint);
        var provider = new Provider();
        provider.upsert(old.publicationId(), old.runId(), List.of(PublicationWorkerVerification.point(old,
                PublicationWorkerVerification.chunks(old).get(0), new float[]{1, 0, 0})));
        long before = cleanupJobs(q);
        var worker = engine(provider);
        try {
            PublicationWorkerTestAccess.reconcile(worker);
            PublicationWorkerTestAccess.reconcile(worker);
            assertThat(cleanupJobs(q)).isEqualTo(before + 1);
            assertThat(provider.counts).containsExactly(old.runId());
            var cleanup = claimOrphanCleanup(publication(q));
            PublicationWorkerTestAccess.execute(worker, cleanup);
            assertThat(value("knowledge_publication_job", "status", cleanup.jobId())).isEqualTo("SUCCEEDED");
            assertThat(provider.namespaces).doesNotContainKey(old.runId());
            assertThat(provider.content).isEmpty();
        } finally {
            worker.close();
        }
    }

    @Test
    void lateExternalPointsAfterEmptyProbeAreDetectedOnWorkerRestart() throws Exception {
        var q = queued();
        var old = terminalOrphans(q, 1).get(0);
        onlyOrphanHint(orphanHint(q));
        var provider = new Provider();
        long before = cleanupJobs(q);
        var first = engine(provider);
        try {
            PublicationWorkerTestAccess.reconcile(first);
            assertThat(cleanupJobs(q)).isEqualTo(before);
        } finally {
            first.close();
        }
        provider.upsert(old.publicationId(), old.runId(), List.of(PublicationWorkerVerification.point(old,
                PublicationWorkerVerification.chunks(old).get(0), new float[]{1, 0, 0})));
        var restarted = engine(provider);
        try {
            PublicationWorkerTestAccess.reconcile(restarted);
            assertThat(cleanupJobs(q)).isEqualTo(before + 1);
            assertThat(provider.counts).containsExactly(old.runId(), old.runId());
        } finally {
            restarted.close();
        }
    }

    @Test
    void unknownOrphanCountDoesNotCreateJobsOrReceipts() throws Exception {
        var q = queued();
        terminalOrphans(q, 1);
        onlyOrphanHint(orphanHint(q));
        long before = cleanupJobs(q);
        var provider = new Provider();
        provider.fault = "countFailure";
        var worker = engine(provider);
        try {
            PublicationWorkerTestAccess.reconcile(worker);
            PublicationWorkerTestAccess.reconcile(worker);
            assertThat(cleanupJobs(q)).isEqualTo(before);
            assertThat(provider.deletions).isEmpty();
            assertThat(provider.counts).hasSize(1);
        } finally {
            worker.close();
        }
    }

    @Test
    void orphanHintReadIsReadOnlyAndExclusionAdvancesWithinOnePublication() throws Exception {
        var q = queued();
        terminalOrphans(q, 2);
        long before = cleanupJobs(q);
        var first = orphanHint(q);
        var second = workerStore.orphanCandidates(Set.of(first.runId()), null, 100).stream()
                .filter(h -> h.publicationId().equals(publication(q))).findFirst().orElseThrow();
        assertThat(second.runId()).isNotEqualTo(first.runId());
        var cursorNext = workerStore.orphanCandidates(Set.of(), null, 100,
                Map.of(first.publicationId(), first.runId())).stream()
                .filter(h -> h.publicationId().equals(publication(q))).findFirst().orElseThrow();
        assertThat(cursorNext.runId()).isNotEqualTo(first.runId());
        assertThat(cleanupJobs(q)).isEqualTo(before);
        assertThatThrownBy(() -> workerStore.orphanCandidates(Set.of(), null, 0))
                .isInstanceOf(DataAccessException.class);
        assertThat(workerStore.enqueueOrphanCleanup(first)).isTrue();
        assertThat(workerStore.enqueueOrphanCleanup(second)).isFalse();
        assertThat(cleanupJobs(q)).isEqualTo(before + 1);
    }

    @Test
    void activeAcceptedRunCannotBecomeCleanupFromAStaleOrForgedHint() throws Exception {
        openTestGate();
        var q = queued();
        var l = claim(q);
        run(l, new Provider());
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("ACTIVE");
        age(l.jobId(), l.runId(), false, true);
        long before = cleanupJobs(q);
        assertThat(workerStore.orphanCandidates(Set.of(), null, 100))
                .noneMatch(h -> h.runId().equals(l.runId()));
        assertThat(workerStore.enqueueOrphanCleanup(
                new PublicationWork.OrphanNamespace(l.publicationId(), l.runId(), l.jobId()))).isFalse();
        assertThat(cleanupJobs(q)).isEqualTo(before);
        assertThat(value("knowledge_publication", "status", publication(q))).isEqualTo("ACTIVE");
    }

    @Test
    void ragSourceLocksStillWaitForWriterWhileEmptyProbeCreatesNoSourceWrite() throws Exception {
        var q = queued();
        var old = terminalOrphans(q, 1).get(0);
        onlyOrphanHint(orphanHint(q));
        var ref = new KnowledgeProvenance("GOVERNED", old.publicationId(), old.runId(), old.sourceId(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "TEST lock scope only", "a".repeat(64),
                "b".repeat(64), "DURI-1B-v1");
        // This test checks the real repository lock path, not admission of the synthetic passage.
        var governed = new GovernedKnowledgeRepository(workerRepository,
                new PublicationSchema(jdbc, SCHEMA, false), apiConfig);
        var tx = new TransactionTemplate(workerTransactions);
        tx.setTimeout(10);
        var readerPid = new AtomicInteger();
        var ready = new CountDownLatch(1);
        var pool = Executors.newSingleThreadExecutor();
        var probe = engine(new Provider());
        try (var writer = TestDatabaseGuard.connection(); var lock = writer.prepareStatement(
                "SELECT id FROM " + SCHEMA + ".knowledge_source WHERE id=? FOR UPDATE")) {
            writer.setAutoCommit(false);
            lock.setObject(1, old.sourceId());
            lock.executeQuery().close();
            var read = pool.submit(() -> tx.execute(status -> {
                readerPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                ready.countDown();
                governed.lockHeads(List.of(ref));
                return true;
            }));
            try {
                assertThat(ready.await(2, TimeUnit.SECONDS)).isTrue();
                boolean waiting = false;
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (System.nanoTime() < until && !waiting) {
                    waiting = Boolean.TRUE.equals(jdbc.queryForObject(
                            "SELECT cardinality(pg_blocking_pids(?))>0", Boolean.class, readerPid.get()));
                    if (!waiting) {
                        Thread.sleep(20);
                    }
                }
                assertThat(waiting).as("RAG must retain its source lock against a concurrent writer").isTrue();
                long before = cleanupJobs(q);
                PublicationWorkerTestAccess.reconcile(probe);
                assertThat(cleanupJobs(q)).isEqualTo(before);
                assertThat(read.isDone()).isFalse();
            } finally {
                writer.rollback();
            }
            assertThat(read.get(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            probe.close();
            pool.shutdownNow();
        }
    }

    // Lifecycle fixtures deliberately assert "points exist"; actual probe behavior is tested separately.
    int queueOrphansForFixture(PublicationWorkerStore store) {
        int count = 0;
        for (var hint : store.orphanCandidates(Set.of(), null, 100)) {
            if (store.enqueueOrphanCleanup(hint)) {
                count++;
            }
        }
        return count;
    }

    PublicationWork.Lease claimOrphanCleanup(UUID publication) {
        var id = jdbc.queryForObject(
                "SELECT id FROM " + SCHEMA
                        + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP' AND status='QUEUED'",
                UUID.class, publication);
        var l = workerStore.claim(id, UUID.randomUUID());
        assertThat(l).isNotNull();
        return l;
    }

    @Test
    void orphanTraversalCovers101NamespacesAndOtherPublicationThenRevisitsLateWrites() throws Exception {
        var q = queued();
        var orphans = terminalOrphans(q, 101);
        var neighbor = queued();
        terminalOrphans(neighbor, 1);
        var provider = new Provider();
        var visited = new LinkedHashSet<UUID>();
        for (int i = 0; i < 101; i++) {
            assertThat(queueOrphansForFixture(workerStore)).isBetween(1, 100);
            var cleanup = claimOrphanCleanup(publication(q));
            assertThat(cleanup.cleanupRuns()).hasSize(1);
            UUID target = cleanup.cleanupRuns().get(0);
            assertThat(visited.add(target)).as("advance before revisiting previously cleaned namespace, cycle %s", i)
                    .isTrue();
            run(cleanup, provider);
            assertThat(value("knowledge_publication_job", "status", cleanup.jobId())).isEqualTo("SUCCEEDED");
            if (i == 0) {
                // A second publication must get a hint even behind 101 older runs of q.
                var other = claimOrphanCleanup(publication(neighbor));
                run(other, provider);
                assertThat(other.publicationId()).isNotEqualTo(cleanup.publicationId());
                // Simulate a stale external response after the first successful deletion.
                var old = orphans.stream().filter(l -> l.runId().equals(target)).findFirst().orElseThrow();
                var point = PublicationWorkerVerification.point(old, PublicationWorkerVerification.chunks(old).get(0),
                        new float[]{1, 0, 0});
                provider.upsert(old.publicationId(), old.runId(), List.of(point));
            }
        }
        assertThat(visited)
                .containsExactlyInAnyOrderElementsOf(orphans.stream().map(PublicationWork.Lease::runId).toList());
        UUID oldest = visited.iterator().next();
        assertThat(provider.namespaces).containsKey(oldest);
        assertThat(queueOrphansForFixture(workerStore)).isBetween(1, 100);
        var revisit = claimOrphanCleanup(publication(q));
        assertThat(revisit.cleanupRuns()).containsExactly(oldest);
        run(revisit, provider);
        assertThat(provider.namespaces).doesNotContainKey(oldest);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                Long.class, publication(q))).isZero();
    }

    @Autowired
    PlatformTransactionManager workerTransactions;
    @Autowired
    PublicationRepository workerRepository;

    @Test
    void orphanRotationSurvivesStoreRestartAndFailedCleanupAttempts() throws Exception {
        var q = queued();
        terminalOrphans(q, 2);
        var provider = new Provider();
        assertThat(queueOrphansForFixture(workerStore)).isBetween(1, 100);
        var first = claimOrphanCleanup(publication(q));
        assertThat(workerStore.fail(first, "CLEANUP_FAILED", true)).isTrue();
        // No in-memory cursor: a freshly constructed store uses the same immutable PG history.
        var restarted = new PublicationWorkerStore(workerRepository, new PublicationSchema(jdbc, SCHEMA, false),
                activationGate, apiConfig, workerTransactions);
        assertThat(queueOrphansForFixture(restarted)).isBetween(1, 100);
        var next = claimOrphanCleanup(publication(q));
        assertThat(next.cleanupRuns()).isNotEqualTo(first.cleanupRuns());
        run(next, provider);
        assertThat(queueOrphansForFixture(restarted)).isBetween(1, 100);
        var revisit = claimOrphanCleanup(publication(q));
        assertThat(revisit.cleanupRuns()).isEqualTo(first.cleanupRuns());
        run(revisit, provider);
        assertThat(value("knowledge_publication_job", "status", first.jobId())).isEqualTo("FAILED");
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

    @ParameterizedTest
    @ValueSource(strings = {"knowledge_source", "knowledge_publication_job"})
    void transientLockDefersHeartbeatWithoutRenewingOrLosingLease(String table) throws Exception {
        var lease = claim(queued());
        String before = value("knowledge_publication_job", "lease_until", lease.jobId());
        try (var blocker = TestDatabaseGuard.connection(); var statement = blocker.createStatement()) {
            blocker.setAutoCommit(false);
            statement.execute("SELECT id FROM " + SCHEMA + "." + table + " WHERE id='"
                    + (table.equals("knowledge_source") ? lease.sourceId() : lease.jobId()) + "' FOR UPDATE");
            assertThat(workerStore.renew(lease)).isEqualTo(PublicationWorkerStore.Renewal.BUSY);
            assertThat(jdbc.queryForObject(
                    "SELECT lease_until>clock_timestamp() FROM " + SCHEMA + ".knowledge_publication_job WHERE id=?",
                    Boolean.class, lease.jobId())).isTrue();
            assertThat(value("knowledge_publication_job", "status", lease.jobId())).isEqualTo("RUNNING");
            assertThat(value("knowledge_publication_job", "lease_until", lease.jobId())).isEqualTo(before);
            blocker.rollback();
        }
        assertThat(workerStore.renew(lease)).isEqualTo(PublicationWorkerStore.Renewal.RENEWED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void busySourceCannotConcealExpiredOrWrongOwnerLease(boolean expired) throws Exception {
        var lease = claim(queued());
        if (expired) {
            age(lease.jobId(), lease.runId(), true, false);
        }
        var tested = expired
                ? lease
                : new PublicationWork.Lease(lease.sourceId(), lease.publicationId(), lease.jobId(), lease.runId(),
                        UUID.randomUUID(), lease.fence(), lease.claimCount(), lease.generation(), lease.kind(),
                        lease.fingerprint(), lease.manifest(), lease.manifestHash(), lease.fingerprintHash(),
                        lease.cleanupRuns());
        try (var blocker = TestDatabaseGuard.connection(); var statement = blocker.createStatement()) {
            blocker.setAutoCommit(false);
            statement.execute(
                    "SELECT id FROM " + SCHEMA + ".knowledge_source WHERE id='" + lease.sourceId() + "' FOR UPDATE");
            assertThat(workerStore.renew(tested)).isEqualTo(PublicationWorkerStore.Renewal.LOST);
            blocker.rollback();
        }
    }

    JsonNode failedKpr3IndexWithOrphan() throws Exception {
        var q = queued();
        var l = claim(q);
        assertThat(workerStore.fail(l, "VECTOR_UNAVAILABLE", true)).isTrue();
        // Fixture-only passage of the orphan delay; not a wall-clock latency claim.
        age(l.jobId(), l.runId(), false, true);
        return q;
    }

    UUID cleanupKpr3(JsonNode q) {
        return jdbc.queryForObject("SELECT id FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP' AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                UUID.class, publication(q));
    }

    @Test
    void retryKpr3PendingCleanupCreatedAfterClientReadIsHandedOffAtomically() throws Exception {
        var q = failedKpr3IndexWithOrphan();
        var request = JSON.createObjectNode().put("requestId", UUID.randomUUID().toString()).put("version", 1)
                .put("reason", "TEST explicit retry over queued cleanup");
        assertThat(expect("GET", "/api/admin/knowledge/publications/" + publication(q) + "/jobs?status=QUEUED", null,
                adminToken, 200).path("totalElements").asInt()).isZero();
        queueOrphansForFixture(workerStore); // The race is deliberately between the client read and POST.
        UUID cleanup = cleanupKpr3(q);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("QUEUED");
        var retried = expect("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry", request,
                adminToken, 202);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("CANCELLED");
        assertThat(retried.path("head").path("version").asLong()).isEqualTo(2);
        assertThat(retried.path("job").path("kind").asText()).isEqualTo("INDEX");
        assertThat(retried.path("job").path("maxClaims").asInt()).isEqualTo(5);
        assertThat(expect("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry", request, adminToken,
                202).path("replayed").asBoolean()).isTrue();
        assertThat(workerStore.claim(cleanup, UUID.randomUUID())).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                Integer.class, publication(q))).isEqualTo(1);
    }

    @Test
    void workerKpr3TransientProgressContentionDoesNotAbandonOwnedRun() throws Exception {
        var q = queued();
        var l = claim(q);
        var provider = new Provider();
        var inEmbedding = new CountDownLatch(1);
        var releaseEmbedding = new CountDownLatch(1);
        provider.beforeEmbed = () -> {
            inEmbedding.countDown();
            try {
                assertThat(releaseEmbedding.await(12, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        var worker = engine(provider);
        var executor = Executors.newSingleThreadExecutor();
        Future<?> executing = null;
        try {
            executing = executor.submit(() -> PublicationWorkerTestAccess.execute(worker, l));
            assertThat(inEmbedding.await(10, TimeUnit.SECONDS)).isTrue();
            String boundary;
            try (var blocker = TestDatabaseGuard.connection(); var statement = blocker.createStatement()) {
                blocker.setAutoCommit(false);
                statement.execute(
                        "SELECT id FROM " + SCHEMA + ".knowledge_source WHERE id='" + l.sourceId() + "' FOR UPDATE");
                releaseEmbedding.countDown();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!executing.isDone() && System.nanoTime() < deadline) {
                    int waiting = jdbc.queryForObject(
                            "SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND query LIKE ? AND query LIKE '%knowledge_source%'",
                            Integer.class, "%" + SCHEMA + "%");
                    if (waiting > 0) {
                        break;
                    }
                    Thread.sleep(20);
                }
                boundary = executing.isDone() ? "RETURNED_WHILE_BUSY" : "WAITING_FOR_OWNED_LOCK";
                blocker.rollback();
            }
            executing.get(15, TimeUnit.SECONDS);
            String state = value("knowledge_publication_job", "status", l.jobId());
            EVIDENCE.add(
                    Map.of("case", "KPR3_PROGRESS_CONTENTION", "boundary", boundary, "jobStateAfterRelease", state));
            if (state.equals("RUNNING")) {
                // Explicit age injection reproduces the later expiry symptom after abandonment.
                age(l.jobId(), l.runId(), true, false);
                workerStore.expireLeases();
                EVIDENCE.add(Map.of("case", "KPR3_ABANDONMENT_AGED_EXPIRY", "runState",
                        value("knowledge_publication_run", "status", l.runId()), "timePassage",
                        "FIXTURE_INJECTED_NOT_120S_WALL_CLOCK"));
            }
            assertThat(state).as("A transient source lock must not stop execution and cancel the lease heartbeat")
                    .isEqualTo("WAITING_GATE");
            assertThat(provider.namespaces.get(l.runId())).hasSize(1);
        } finally {
            releaseEmbedding.countDown();
            worker.close();
            executor.shutdownNow();
        }
    }

    ObjectNode retryKpr3Body(long version) {
        return JSON.createObjectNode().put("requestId", UUID.randomUUID().toString()).put("version", version)
                .put("reason", "TEST atomic retry cleanup handoff");
    }

    @Test
    void retryKpr3RetryWaitCleanupRetainsFailedRunAndTargetHistory() throws Exception {
        var q = failedKpr3IndexWithOrphan();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q);
        var l = workerStore.claim(cleanup, UUID.randomUUID());
        var provider = new Provider();
        provider.fault = "deleteFailure";
        run(l, provider);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("RETRY_WAIT");
        String target = value("knowledge_publication_job", "cleanup_target", cleanup);
        String fence = value("knowledge_publication_job", "fence", cleanup);
        expect("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry", retryKpr3Body(1), adminToken,
                202);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("CANCELLED");
        assertThat(value("knowledge_publication_job", "cleanup_target", cleanup)).isEqualTo(target);
        assertThat(Long.parseLong(value("knowledge_publication_job", "fence", cleanup)))
                .isEqualTo(Long.parseLong(fence) + 1);
        assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_publication_event WHERE job_id=? AND action='CANCELLED'",
                Integer.class, cleanup)).isZero();
        assertThat(workerStore.claim(cleanup, UUID.randomUUID())).isNull();
    }

    @Test
    void retryKpr3RunningCleanupIsNotPreemptedOrRewritten() throws Exception {
        var q = failedKpr3IndexWithOrphan();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q);
        var l = workerStore.claim(cleanup, UUID.randomUUID());
        String before = value("knowledge_publication_job", "lease_until", cleanup);
        var body = retryKpr3Body(1);
        assertThat(
                expect("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry", body, adminToken, 409)
                        .path("code").asText())
                .isEqualTo("live_job_exists");
        assertThat(value("knowledge_publication_job", "lease_until", cleanup)).isEqualTo(before);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("RUNNING");
        assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("RUNNING");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_publication_event WHERE request_id=?", Integer.class,
                UUID.fromString(body.path("requestId").asText()))).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"STALE", "OWNER", "FINGERPRINT"})
    void retryKpr3ValidationBeforeHandoffPreservesQueuedCleanup(String fault) throws Exception {
        var q = failedKpr3IndexWithOrphan();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q);
        var body = retryKpr3Body(fault.equals("STALE") ? 0 : 1);
        if (fault.equals("FINGERPRINT")) {
            doReturn(new PublicationDtos.Fingerprint(1, "TEST-other", "TEST-fixed", 3, "COSINE", fp.collection()))
                    .when(apiConfig).fingerprint();
        }
        expect("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry", body,
                fault.equals("OWNER") ? ownerToken : adminToken, fault.equals("OWNER") ? 403 : 409);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("QUEUED");
        assertThat(value("knowledge_publication_job", "fence", cleanup)).isEqualTo("0");
        assertThat(
                jdbc.queryForObject("SELECT version FROM " + SCHEMA + ".knowledge_publication_head WHERE source_id=?",
                        Long.class, UUID.fromString(q.path("publication").path("sourceId").asText())))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ENQUEUE", "AUDIT", "DEFERRED_COMMIT"})
    void retryKpr3FailureRollsBackCancelIndexHeadAndReceipt(String fault) throws Exception {
        var q = failedKpr3IndexWithOrphan();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q), pub = publication(q);
        var body = retryKpr3Body(1);
        String url = "/api/admin/knowledge/publications/" + pub + "/retry";
        if (fault.equals("ENQUEUE")) {
            doThrow(new DataAccessResourceFailureException("TEST enqueue failure")).when(publicationWrites)
                    .enqueue(eq(pub), eq("INDEX"), any(), isNull(), any());
        } else if (fault.equals("AUDIT")) {
            doThrow(new DataAccessResourceFailureException("TEST audit failure")).when(publicationWrites).event(any(),
                    anyLong(), anyString(), anyString(), eq("RETRY_REQUESTED"), eq(202), anyString());
        } else {
            doAnswer(invocation -> {
                invocation.callRealMethod();
                jdbc.update("UPDATE " + SCHEMA + ".knowledge_publication_head SET version=version+1 WHERE source_id=?",
                        UUID.fromString(q.path("publication").path("sourceId").asText()));
                return null;
            }).when(publicationWrites).event(any(), anyLong(), anyString(), anyString(), eq("RETRY_REQUESTED"), eq(202),
                    anyString());
        }
        assertThat(request("POST", url, body, adminToken).statusCode()).isIn(500, 503);
        assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("QUEUED");
        assertThat(value("knowledge_publication_job", "fence", cleanup)).isEqualTo("0");
        assertThat(
                jdbc.queryForObject("SELECT version FROM " + SCHEMA + ".knowledge_publication_head WHERE source_id=?",
                        Long.class, UUID.fromString(q.path("publication").path("sourceId").asText())))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_publication_job WHERE publication_id=? AND kind='INDEX'",
                Integer.class, pub)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_publication_event WHERE request_id=?", Integer.class,
                UUID.fromString(body.path("requestId").asText()))).isZero();
    }

    @Test
    void retryKpr3TwoAdminsHaveOneSuccessAndOneRetainedCleanupCancellation() throws Exception {
        var q = failedKpr3IndexWithOrphan();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q);
        String other = jwt.generateAccessToken(account(Role.ADMIN, null));
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                return request("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry",
                        retryKpr3Body(1), adminToken).statusCode();
            });
            var second = pool.submit(() -> {
                start.await();
                return request("POST", "/api/admin/knowledge/publications/" + publication(q) + "/retry",
                        retryKpr3Body(1), other).statusCode();
            });
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(202, 409);
            assertThat(value("knowledge_publication_job", "status", cleanup)).isEqualTo("CANCELLED");
            assertThat(value("knowledge_publication_job", "fence", cleanup)).isEqualTo("1");
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA
                            + ".knowledge_publication_job WHERE publication_id=? AND kind='INDEX'",
                    Integer.class, publication(q))).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void retryKpr3ReconcilerCannotInsertCleanupBetweenHandoffAndIndex() throws Exception {
        var q = failedKpr3IndexWithOrphan();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            entered.countDown();
            assertThat(release.await(12, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(publicationWrites).handoffPendingCleanup(eq(publication(q)), any());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var retry = pool.submit(() -> request("POST",
                    "/api/admin/knowledge/publications/" + publication(q) + "/retry", retryKpr3Body(1), adminToken));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            queueOrphansForFixture(workerStore); // Same source locked by retry, so this hint must be skipped.
            release.countDown();
            assertThat(retry.get(15, TimeUnit.SECONDS).statusCode()).isEqualTo(202);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA
                            + ".knowledge_publication_job WHERE publication_id=? AND kind='CLEANUP'",
                    Integer.class, publication(q))).isZero();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void retryKpr3WorkerHintLosesToRetryHoldingSourceLock() throws Exception {
        var q = failedKpr3IndexWithOrphan();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            entered.countDown();
            assertThat(release.await(12, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(publicationWrites).handoffPendingCleanup(eq(publication(q)), any());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var retry = pool.submit(() -> request("POST",
                    "/api/admin/knowledge/publications/" + publication(q) + "/retry", retryKpr3Body(1), adminToken));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(workerStore.claim(cleanup, UUID.randomUUID())).isNull();
            release.countDown();
            assertThat(retry.get(15, TimeUnit.SECONDS).statusCode()).isEqualTo(202);
            assertThat(workerStore.claim(cleanup, UUID.randomUUID())).isNull();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SOURCE:SNAPSHOT", "SOURCE:PROGRESS", "SOURCE:FAIL", "SOURCE:COMPLETE", "JOB:SNAPSHOT",
            "JOB:PROGRESS", "JOB:FAIL", "JOB:COMPLETE"})
    void workerKpr3OwnedOperationsWaitForTransientLockAndRecheckLease(String scenario) throws Exception {
        var q = queued();
        var l = claim(q);
        String op = scenario.split(":")[1];
        Map<String, Object> receipt = Map.of();
        if (op.equals("COMPLETE")) {
            workerStore.progress(l, "EMBED");
            workerStore.progress(l, "INDEX");
            workerStore.progress(l, "VERIFY");
            var points = PublicationWorkerVerification.chunks(l).stream()
                    .map(c -> PublicationWorkerVerification.point(l, c, new float[]{1, 0, 0})).toList();
            receipt = PublicationWorkerVerification.verify(l, points, points, points.size());
        }
        Map<String, Object> proof = receipt;
        var pool = Executors.newSingleThreadExecutor();
        Future<Boolean> future = null;
        try {
            try (var blocker = TestDatabaseGuard.connection(); var statement = blocker.createStatement()) {
                blocker.setAutoCommit(false);
                String table = scenario.startsWith("SOURCE") ? "knowledge_source" : "knowledge_publication_job";
                statement.execute("SELECT id FROM " + SCHEMA + "." + table + " WHERE id='"
                        + (table.equals("knowledge_source") ? l.sourceId() : l.jobId()) + "' FOR UPDATE");
                future = pool.submit(() -> switch (op) {
                    case "SNAPSHOT" -> workerStore.snapshotValid(l);
                    case "PROGRESS" -> workerStore.progress(l, "EMBED");
                    case "FAIL" -> workerStore.fail(l, "VECTOR_UNAVAILABLE", false);
                    default -> workerStore.complete(l, proof);
                });
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                boolean waiting = false;
                while (!future.isDone() && System.nanoTime() < deadline) {
                    waiting = jdbc.queryForObject(
                            "SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND query LIKE ?",
                            Integer.class, "%" + SCHEMA + "%") > 0;
                    if (waiting) {
                        break;
                    }
                    Thread.sleep(20);
                }
                assertThat(waiting).as("foreground operation must wait, not mistake BUSY for LOST").isTrue();
                assertThat(future.isDone()).isFalse();
                blocker.rollback();
            }
            assertThat(future.get(15, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void workerKpr3SeveralBoundedEmbeddingCallsKeepHeartbeatAcrossTwoRenewals() throws Exception {
        var input = body();
        var template = (ObjectNode) input.path("chunks").get(0);
        for (int i = 2; i <= 3; i++) {
            var chunk = template.deepCopy();
            chunk.put("title", "TEST slow chunk " + i);
            chunk.put("content", "TEST exact slow content " + i);
            ((ArrayNode) input.path("chunks")).add(chunk);
        }
        var source = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var q = expect("POST", pubSource(source), publishBody(source, 0), adminToken, 202);
        var l = claim(q);
        var provider = new Provider();
        provider.beforeEmbed = () -> {
            try {
                Thread.sleep(22_000);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        var worker = engine(provider);
        var pool = Executors.newSingleThreadExecutor();
        var leases = new HashSet<String>();
        try {
            var future = pool.submit(() -> PublicationWorkerTestAccess.execute(worker, l));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
            while (!future.isDone() && System.nanoTime() < deadline) {
                String lease = value("knowledge_publication_job", "lease_until", l.jobId());
                if (lease != null) {
                    leases.add(lease);
                }
                Thread.sleep(500);
            }
            future.get(5, TimeUnit.SECONDS);
            assertThat(leases.size()).as("Initial lease plus two actual scheduled PostgreSQL renewals")
                    .isGreaterThanOrEqualTo(3);
            assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("WAITING_GATE");
            assertThat(provider.namespaces.get(l.runId())).hasSize(3);
            EVIDENCE.add(Map.of("case", "KPR3_REAL_SCHEDULED_RENEWALS", "distinctLeaseDeadlines", leases.size(),
                    "boundedMockEmbeddingCalls", 3, "mockDelaySecondsEach", 22, "realProviderCalls", 0));
        } finally {
            worker.close();
            pool.shutdownNow();
        }
    }

    void awaitKpr3DatabaseLock(Future<?> future) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!future.isDone() && System.nanoTime() < deadline) {
            if (jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND query LIKE ?",
                    Integer.class, "%" + SCHEMA + "%") > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Expected a real PostgreSQL lock wait");
    }

    @Test
    void workerKpr3ExpiredLeaseAfterWaitCannotAdvance() throws Exception {
        var l = claim(queued());
        // Explicit local fixture injection shortens remaining lease time only for this test.
        // Production lease remains120s; this is not a120s wall-clock expiry measurement.
        try (var db = TestDatabaseGuard.connection(); var st = db.createStatement()) {
            db.setAutoCommit(false);
            try {
                for (String table : List.of("knowledge_publication_job", "knowledge_publication_run")) {
                    for (String trigger : List.of("kp_guard", "kp_coherent")) {
                        st.execute("ALTER TABLE " + SCHEMA + "." + table + " DISABLE TRIGGER " + trigger);
                    }
                }
                st.execute("UPDATE " + SCHEMA
                        + ".knowledge_publication_job SET lease_until=clock_timestamp()+interval '3 seconds' WHERE id='"
                        + l.jobId() + "'");
                st.execute("UPDATE " + SCHEMA
                        + ".knowledge_publication_run SET last_lease_until=(SELECT lease_until FROM " + SCHEMA
                        + ".knowledge_publication_job WHERE id='" + l.jobId() + "') WHERE id='" + l.runId() + "'");
                for (String table : List.of("knowledge_publication_job", "knowledge_publication_run")) {
                    for (String trigger : List.of("kp_guard", "kp_coherent")) {
                        st.execute("ALTER TABLE " + SCHEMA + "." + table + " ENABLE TRIGGER " + trigger);
                    }
                }
                db.commit();
            } catch (Exception e) {
                db.rollback();
                throw e;
            }
        }
        var pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> advancing;
            try (var blocker = TestDatabaseGuard.connection(); var st = blocker.createStatement()) {
                blocker.setAutoCommit(false);
                st.execute("SELECT id FROM " + SCHEMA + ".knowledge_source WHERE id='" + l.sourceId() + "' FOR UPDATE");
                advancing = pool.submit(() -> workerStore.progress(l, "EMBED"));
                awaitKpr3DatabaseLock(advancing);
                Thread.sleep(3_200);
                blocker.rollback();
            }
            assertThat(advancing.get(5, TimeUnit.SECONDS)).isFalse();
            assertThat(value("knowledge_publication_job", "phase", l.jobId())).isEqualTo("VALIDATE");
            workerStore.expireLeases();
            assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("EXPIRED");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void workerKpr3FenceLossAfterWaitCannotAdvance() throws Exception {
        var l = claim(queued());
        var pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> advancing;
            try (var blocker = TestDatabaseGuard.connection(); var st = blocker.createStatement()) {
                blocker.setAutoCommit(false);
                st.execute("SELECT id FROM " + SCHEMA + ".knowledge_source WHERE id='" + l.sourceId() + "' FOR UPDATE");
                advancing = pool.submit(() -> workerStore.progress(l, "EMBED"));
                awaitKpr3DatabaseLock(advancing);
                st.execute("UPDATE " + SCHEMA
                        + ".knowledge_publication_job SET status='CANCELLED',fence=fence+1,lease_owner=null,lease_until=null,current_run_id=null WHERE id='"
                        + l.jobId() + "'");
                st.execute("UPDATE " + SCHEMA
                        + ".knowledge_publication_run SET status='CANCELLED',finished_at=clock_timestamp(),error_code='CANCELLED' WHERE id='"
                        + l.runId() + "'");
                st.execute("INSERT INTO " + SCHEMA
                        + ".knowledge_publication_event(id,source_id,publication_id,job_id,run_id,actor_kind,occurred_at,action) VALUES ('"
                        + UUID.randomUUID() + "','" + l.sourceId() + "','" + l.publicationId() + "','" + l.jobId()
                        + "','" + l.runId() + "','WORKER',clock_timestamp(),'CANCELLED')");
                blocker.commit();
            }
            assertThat(advancing.get(5, TimeUnit.SECONDS)).isFalse();
            assertThat(value("knowledge_publication_job", "status", l.jobId())).isEqualTo("CANCELLED");
            assertThat(value("knowledge_publication_job", "phase", l.jobId())).isEqualTo("VALIDATE");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void workerKpr3OwnedLockWaitRetainsTenSecondTransactionDeadline() throws Exception {
        var l = claim(queued());
        var pool = Executors.newSingleThreadExecutor();
        try {
            try (var blocker = TestDatabaseGuard.connection(); var st = blocker.createStatement()) {
                blocker.setAutoCommit(false);
                st.execute("SELECT id FROM " + SCHEMA + ".knowledge_source WHERE id='" + l.sourceId() + "' FOR UPDATE");
                var advancing = pool.submit(() -> workerStore.progress(l, "EMBED"));
                awaitKpr3DatabaseLock(advancing);
                Throwable error = catchThrowable(() -> advancing.get(14, TimeUnit.SECONDS));
                assertThat(error).isInstanceOf(ExecutionException.class);
                Throwable root = error;
                while (root.getCause() != null) {
                    root = root.getCause();
                }
                assertThat(root).isInstanceOf(SQLException.class);
                assertThat(((SQLException) root).getSQLState()).isEqualTo("57014");
                blocker.rollback();
            }
            assertThat(value("knowledge_publication_job", "phase", l.jobId())).isEqualTo("VALIDATE");
            assertThat(value("knowledge_publication_run", "status", l.runId())).isEqualTo("RUNNING");
        } finally {
            pool.shutdownNow();
        }
    }

    record Kpr5Active(JsonNode request, PublicationWork.Lease orphan, PublicationWork.Lease accepted,
            Provider provider) {
    }

    Kpr5Active activeKpr5WithOrphan() throws Exception {
        openTestGate();
        var first = queued();
        var orphan = claim(first);
        assertThat(workerStore.fail(orphan, "VECTOR_UNAVAILABLE", true)).isTrue();
        age(orphan.jobId(), orphan.runId(), false, true); // Explicit fixture-only age, no wall-clock claim.
        var retried = expect("POST", pub(first) + "/retry", mutation(1), adminToken, 202);
        var accepted = claim(retried);
        var provider = new Provider();
        run(accepted, provider);
        // Model a late external response for the failed old namespace, never the live provider.
        provider.upsert(orphan.publicationId(), orphan.runId(), List.of(PublicationWorkerVerification.point(orphan,
                PublicationWorkerVerification.chunks(orphan).get(0), new float[]{1, 0, 0})));
        assertThat(value("knowledge_publication", "status", publication(first))).isEqualTo("ACTIVE");
        assertThat(value("knowledge_publication", "accepted_run_id", publication(first)))
                .isEqualTo(accepted.runId().toString());
        return new Kpr5Active(retried, orphan, accepted, provider);
    }

    long liveKpr5Jobs(UUID publication) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA
                + ".knowledge_publication_job WHERE publication_id=? AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                Long.class, publication);
    }

    String snapshotKpr5(UUID publication) {
        return jdbc.queryForObject(
                "SELECT jsonb_build_object('publication',to_jsonb(p),'head',to_jsonb(h),'jobs',(SELECT jsonb_agg(to_jsonb(j) ORDER BY j.id) FROM "
                        + SCHEMA
                        + ".knowledge_publication_job j WHERE j.publication_id=p.id),'runs',(SELECT jsonb_agg(to_jsonb(r) ORDER BY r.id) FROM "
                        + SCHEMA
                        + ".knowledge_publication_run r WHERE r.publication_id=p.id),'events',(SELECT jsonb_agg(to_jsonb(e) ORDER BY e.id) FROM "
                        + SCHEMA + ".knowledge_publication_event e WHERE e.publication_id=p.id))::text FROM " + SCHEMA
                        + ".knowledge_publication p JOIN " + SCHEMA
                        + ".knowledge_publication_head h ON h.source_id=p.source_id WHERE p.id=?",
                String.class, publication);
    }

    @Test
    void revokeKpr5QueuedCleanupCreatedAfterPreflightHandsOffAndCleansAllRuns() throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        var neighbor = queued();
        var neighborRun = claim(neighbor);
        run(neighborRun, active.provider());
        String protectedSnapshot = snapshotKpr5(publication(neighbor));
        assertThat(expect("GET", pub(q) + "/jobs?status=QUEUED", null, adminToken, 200).path("totalElements").asInt())
                .isZero();
        queueOrphansForFixture(workerStore); // Commit a real orphan job after the successful client GET.
        UUID oldCleanup = cleanupKpr3(q);
        String target = value("knowledge_publication_job", "cleanup_target", oldCleanup);
        var body = mutation(3);
        var revoked = expect("POST", pub(q) + "/revoke", body, adminToken, 200);
        assertThat(revoked.path("head").path("version").asLong()).isEqualTo(4);
        assertThat(revoked.path("head").path("activePublicationId").isNull()).isTrue();
        assertThat(revoked.path("publication").path("status").asText()).isEqualTo("REVOKED");
        assertThat(revoked.path("job").path("kind").asText()).isEqualTo("CLEANUP");
        assertThat(job(revoked)).isNotEqualTo(oldCleanup);
        assertThat(value("knowledge_publication_job", "status", oldCleanup)).isEqualTo("CANCELLED");
        assertThat(value("knowledge_publication_job", "cleanup_target", oldCleanup)).isEqualTo(target);
        assertThat(value("knowledge_publication_job", "fence", oldCleanup)).isEqualTo("1");
        assertThat(workerStore.claim(oldCleanup, UUID.randomUUID())).isNull();
        assertThat(liveKpr5Jobs(publication(q))).isEqualTo(1);
        var cleanup = claim(revoked);
        assertThat(cleanup.cleanupRuns()).containsExactlyInAnyOrder(active.orphan().runId(), active.accepted().runId());
        run(cleanup, active.provider());
        assertThat(active.provider().namespaces).doesNotContainKeys(active.orphan().runId(), active.accepted().runId());
        assertThat(active.provider().namespaces).containsKey(neighborRun.runId());
        assertThat(snapshotKpr5(publication(neighbor))).isEqualTo(protectedSnapshot);
        assertThat(value("knowledge_publication", "accepted_run_id", publication(q)))
                .isEqualTo(active.accepted().runId().toString());
        var replay = expect("POST", pub(q) + "/revoke", body, adminToken, 200);
        assertThat(replay.path("replayed").asBoolean()).isTrue();
        assertThat(job(replay)).isEqualTo(job(revoked));
        assertThat(replay.path("head").path("version").asLong()).isEqualTo(4);
        EVIDENCE.add(Map.of("case", "KPR5_REVOKE_AFTER_PREFLIGHT_CLEANUP", "receiptStatus", 200, "cancelledOldCleanup",
                oldCleanup.toString(), "newCleanup", job(revoked).toString(), "protectedNeighborUnchanged", true,
                "providerCalls", 0));
    }

    @Test
    void revokeKpr5RetryWaitCleanupRetainsFailedRunAndHistoricalTarget() throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        queueOrphansForFixture(workerStore);
        UUID old = cleanupKpr3(q);
        var lease = workerStore.claim(old, UUID.randomUUID());
        var failing = new Provider();
        failing.fault = "deleteFailure";
        run(lease, failing);
        assertThat(value("knowledge_publication_job", "status", old)).isEqualTo("RETRY_WAIT");
        String target = value("knowledge_publication_job", "cleanup_target", old);
        long fence = Long.parseLong(value("knowledge_publication_job", "fence", old));
        var revoked = expect("POST", pub(q) + "/revoke", mutation(3), adminToken, 200);
        assertThat(value("knowledge_publication_job", "status", old)).isEqualTo("CANCELLED");
        assertThat(value("knowledge_publication_job", "cleanup_target", old)).isEqualTo(target);
        assertThat(Long.parseLong(value("knowledge_publication_job", "fence", old))).isEqualTo(fence + 1);
        assertThat(value("knowledge_publication_run", "status", lease.runId())).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_publication_event WHERE job_id=? AND action='CANCELLED'",
                Long.class, old)).isZero();
        assertThat(liveKpr5Jobs(publication(q))).isEqualTo(1);
        assertThat(claim(revoked).cleanupRuns()).containsExactlyInAnyOrder(active.orphan().runId(),
                active.accepted().runId());
    }

    @Test
    void revokeKpr5RunningCleanupReturnsConflictWithoutPreemptionOrPartialRevoke() throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        queueOrphansForFixture(workerStore);
        UUID cleanup = cleanupKpr3(q);
        var lease = workerStore.claim(cleanup, UUID.randomUUID());
        String before = snapshotKpr5(publication(q));
        var response = expect("POST", pub(q) + "/revoke", mutation(3), adminToken, 409);
        assertThat(response.path("code").asText()).isEqualTo("live_job_exists");
        assertThat(snapshotKpr5(publication(q))).isEqualTo(before);
        assertThat(workerStore.renew(lease)).isEqualTo(PublicationWorkerStore.Renewal.RENEWED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STALE", "OWNER", "EXPERT"})
    void revokeKpr5ValidationPrecedesCleanupHandoff(String fault) throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        queueOrphansForFixture(workerStore);
        String before = snapshotKpr5(publication(q));
        String token = fault.equals("OWNER") ? ownerToken : fault.equals("EXPERT") ? aToken : adminToken;
        expect("POST", pub(q) + "/revoke", mutation(fault.equals("STALE") ? 2 : 3), token,
                fault.equals("STALE") ? 409 : 403);
        assertThat(snapshotKpr5(publication(q))).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ENQUEUE", "AUDIT", "DEFERRED_COMMIT"})
    void revokeKpr5FailureRollsBackCleanupHandoffPublicationHeadAndReceipt(String fault) throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        UUID pub = publication(q);
        queueOrphansForFixture(workerStore);
        String before = snapshotKpr5(pub);
        if (fault.equals("ENQUEUE")) {
            doThrow(new DataAccessResourceFailureException("TEST enqueue failure")).when(publicationWrites)
                    .enqueue(eq(pub), eq("CLEANUP"), isNull(), anyString(), any());
        } else if (fault.equals("AUDIT")) {
            doThrow(new DataAccessResourceFailureException("TEST audit failure")).when(publicationWrites).event(any(),
                    anyLong(), anyString(), eq("ACTIVE"), eq("REVOKED"), eq(200), anyString());
        } else {
            doAnswer(invocation -> {
                invocation.callRealMethod();
                jdbc.update("UPDATE " + SCHEMA + ".knowledge_publication_head SET version=version+1 WHERE source_id=?",
                        active.accepted().sourceId());
                return null;
            }).when(publicationWrites).event(any(), anyLong(), anyString(), eq("ACTIVE"), eq("REVOKED"), eq(200),
                    anyString());
        }
        assertThat(request("POST", pub(q) + "/revoke", mutation(3), adminToken).statusCode()).isIn(500, 503);
        assertThat(snapshotKpr5(pub)).isEqualTo(before);
    }

    @Test
    void revokeKpr5TwoAdminsHaveOneSuccessWithoutDuplicateCleanup() throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        queueOrphansForFixture(workerStore);
        UUID old = cleanupKpr3(q);
        String other = jwt.generateAccessToken(account(Role.ADMIN, null));
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> {
                start.await();
                return request("POST", pub(q) + "/revoke", mutation(3), adminToken).statusCode();
            });
            var two = pool.submit(() -> {
                start.await();
                return request("POST", pub(q) + "/revoke", mutation(3), other).statusCode();
            });
            assertThat(List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(liveKpr5Jobs(publication(q))).isEqualTo(1);
            assertThat(value("knowledge_publication_job", "status", old)).isEqualTo("CANCELLED");
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA
                            + ".knowledge_publication_event WHERE publication_id=? AND operation='REVOKE'",
                    Long.class, publication(q))).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void revokeKpr5ConcurrentSameUuidReplaysOneReceiptAndOneHeadAdvance() throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        queueOrphansForFixture(workerStore);
        var body = mutation(3);
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> {
                start.await();
                return expect("POST", pub(q) + "/revoke", body, adminToken, 200);
            });
            var two = pool.submit(() -> {
                start.await();
                return expect("POST", pub(q) + "/revoke", body, adminToken, 200);
            });
            var first = one.get(20, TimeUnit.SECONDS);
            var second = two.get(20, TimeUnit.SECONDS);
            assertThat(job(first)).isEqualTo(job(second));
            assertThat(first.path("replayed").asBoolean()).isNotEqualTo(second.path("replayed").asBoolean());
            assertThat(first.path("head").path("version").asLong()).isEqualTo(4);
            assertThat(liveKpr5Jobs(publication(q))).isEqualTo(1);
            var changed = body.deepCopy().put("reason", "TEST different body with same UUID");
            assertThat(expect("POST", pub(q) + "/revoke", changed, adminToken, 409).path("code").asText())
                    .isEqualTo("idempotency_key_reused");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void revokeKpr5ReconcilerAndWorkerCannotInsertOrClaimAcrossLockedHandoff() throws Exception {
        var active = activeKpr5WithOrphan();
        var q = active.request();
        queueOrphansForFixture(workerStore);
        UUID old = cleanupKpr3(q);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            entered.countDown();
            assertThat(release.await(12, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(publicationWrites).handoffPendingCleanup(eq(publication(q)), any());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var revoking = pool.submit(() -> request("POST", pub(q) + "/revoke", mutation(3), adminToken));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            queueOrphansForFixture(workerStore); // Must skip the source lock held by REVOKE.
            assertThat(workerStore.claim(old, UUID.randomUUID())).isNull();
            release.countDown();
            assertThat(revoking.get(15, TimeUnit.SECONDS).statusCode()).isEqualTo(200);
            assertThat(liveKpr5Jobs(publication(q))).isEqualTo(1);
            assertThat(value("knowledge_publication_job", "status", old)).isEqualTo("CANCELLED");
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

}
