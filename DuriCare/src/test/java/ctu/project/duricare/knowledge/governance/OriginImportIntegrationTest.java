package ctu.project.duricare.knowledge.governance;

import java.io.ByteArrayInputStream;
import java.net.Socket;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeAuditRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.knowledge.importing.config.ImportProperties;
import ctu.project.duricare.knowledge.importing.config.ImportTopology;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos.Span;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.repository.ImportProvenance;
import ctu.project.duricare.knowledge.importing.repository.ImportStore;
import ctu.project.duricare.knowledge.importing.service.ImportAdmission;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;
import ctu.project.duricare.knowledge.importing.worker.ImportChildProcess;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "knowledge.publication.api-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",
        "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3",
        "knowledge.import.enabled=true", "spring.sql.init.mode=never", "spring.profiles.active=local",
        "jwt.allow-ephemeral-key=true", "admin.seed-enabled=false", "knowledge.ingest-on-startup=false",
        "iotlab.enabled=false", "spring.ai.vectorstore.qdrant.initialize-schema=false",
        "spring.security.user.password=TEST-unused", "jwt.secret=", "mqtt.broker-url=tcp://localhost:1884",
        "mqtt.username=TEST", "mqtt.password=TEST", "mqtt.topic-filter=durian/+/sensors",
        "notification.telegram.bot-token=TEST", "notification.telegram.chat-id=TEST",
        "spring.ai.google.genai.api-key=TEST-placeholder", "spring.ai.google.genai.embedding.api-key=TEST-placeholder",
        "spring.ai.deepseek.api-key=TEST-placeholder", "spring.ai.vectorstore.qdrant.api-key=TEST-placeholder"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OriginImportIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/rag-origin/import");

    static String sql(String file) throws Exception {
        return new String(Objects.requireNonNull(OriginImportIntegrationTest.class.getResourceAsStream("/db/" + file))
                .readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        GovernanceHttpFixture.createModel(SCHEMA);
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
            s.execute(sql("knowledge-import-expand.sql"));
            s.execute("DROP TABLE " + SCHEMA + ".knowledge_publication_event," + SCHEMA + ".knowledge_publication_run,"
                    + SCHEMA + ".knowledge_publication_job," + SCHEMA + ".knowledge_publication," + SCHEMA
                    + ".knowledge_publication_head CASCADE");
            s.execute(sql("knowledge-publication-foundation.sql"));
            s.execute(sql("knowledge-publication-worker.sql"));
            s.execute(sql("knowledge-origin-expand.sql"));
            s.execute(sql("knowledge-origin-verifiers.sql"));
        }
        var root = Files.createTempDirectory("test-import-private-").resolve("root");
        var proof = new ImportTopology(1L, "DIRECT", "TEST-local-fixture",
                URI.create(System.getenv("IOTLAB_TEST_DB_URL").substring(5)).getPath().substring(1), SCHEMA,
                ImportPolicy.sha(System.getenv("IOTLAB_TEST_DB_URL")),
                ImportPolicy.sha(System.getenv("IOTLAB_TEST_DB_USERNAME")), Instant.now().toString(), "TEST-operator",
                "HUMAN-C0-v2-disposable", "TEST-disposable-proof", "loopback-fixture");
        var proofFile = root.getParent().resolve("topology.json");
        Files.write(proofFile, ImportJson.bytes(proof));
        registry.add("knowledge.import.private-root", () -> root.toString());
        registry.add("knowledge.import.admission.connection-mode", () -> "DIRECT");
        registry.add("knowledge.import.admission.jdbc-url", () -> System.getenv("IOTLAB_TEST_DB_URL"));
        registry.add("knowledge.import.admission.username", () -> System.getenv("IOTLAB_TEST_DB_USERNAME"));
        registry.add("knowledge.import.admission.password", () -> System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        registry.add("knowledge.import.admission.topology-file", () -> proofFile.toString());
        registry.add("knowledge.import.admission.topology-sha256", () -> ImportPolicy.sha(FilesRead.bytes(proofFile)));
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
    @Autowired
    ImportProperties importProperties;
    @MockitoSpyBean
    KnowledgeChunkRepository chunkWrites;
    @MockitoSpyBean
    ImportStore importWrites;
    @MockitoSpyBean
    ImportProvenance importProvenance;
    @MockitoSpyBean
    ImportAdmission importAdmission;
    @MockitoSpyBean
    ImportChildProcess importChild;
    @MockitoSpyBean
    KnowledgeAuditRepository auditWrites;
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
    JsonNode aProfile, bProfile, pendingProfile;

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

    static class FilesRead {
        static byte[] bytes(Path p) {
            try {
                return Files.readAllBytes(p);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
    JsonNode upload(String token, String text) throws Exception {
        var response = uploadResponse(token, "test.txt", "text/plain", text);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(response.headers().firstValue("cache-control")).contains("no-store");
        return JSON.readTree(response.body());
    }
    HttpResponse<String> uploadResponse(String token, String name, String mime, String text) throws Exception {
        String boundary = "test-boundary";
        String payload = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                + "\"\r\nContent-Type: " + mime + "\r\n\r\n" + text + "\r\n--" + boundary + "--\r\n";
        var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/knowledge/imports"))
                .timeout(Duration.ofSeconds(40)).header("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        var response = http.send(b.POST(HttpRequest.BodyPublishers.ofString(payload)).build(),
                HttpResponse.BodyHandlers.ofString());
        EVIDENCE.add(Map.of("method", "POST", "path", "/api/knowledge/imports", "status", response.statusCode(),
                "response", JSON.readTree(response.body())));
        return response;
    }
    ObjectNode confirming(JsonNode preview) {
        var q = JSON.createObjectNode();
        q.put("requestId", UUID.randomUUID().toString());
        q.put("version", 0);
        q.put("reviewConfirmed", true);
        var metadata = q.putObject("metadata");
        for (String k : List.of("title", "authors", "publisher", "sourceType", "year", "edition", "sourceUrl",
                "evidenceReference", "provenanceNotes", "proposedTier", "proposedTierRationale")) {
            metadata.putNull(k);
        }
        metadata.put("title", "TEST imported draft");
        metadata.put("sourceType", "OTHER");
        metadata.put("proposedTier", "UNKNOWN");
        String key = UUID.randomUUID().toString();
        var c = q.putArray("chunks").addObject();
        c.put("clientChunkKey", key);
        c.put("title", "TEST chunk");
        c.put("topic", "GENERAL");
        c.putNull("stage");
        var proposal = preview.path("proposals").get(0);
        c.put("content", proposal.path("content").asString());
        c.put("originalExcerpt", proposal.path("content").asString());
        c.put("locator", proposal.path("locator").asString());
        c.putNull("applicabilityNotes");
        c.putNull("measurementNotes");
        var binding = q.putArray("bindings").addObject();
        binding.put("clientChunkKey", key);
        binding.set("selectedSpans", proposal.path("selectedSpans").deepCopy());
        binding.put("locatorStatus", "EXACT_SPAN");
        return q;
    }
    JsonNode confirm(JsonNode p, Object body, String token, int status) throws Exception {
        return expect("POST", "/api/knowledge/imports/" + p.path("id").asString() + "/confirm", body, token, status);
    }
    String prov(JsonNode receipt) {
        return "/api/knowledge/revisions/" + receipt.path("created").path("revision").path("id").asString()
                + "/import-provenance";
    }
    @Test
    void fullPreviewConfirmReplayAndAtomicPrivateProvenance() throws Exception {
        long sources = count("knowledge_source"), sessions = count("knowledge_import_session");
        var p = upload(aToken, "TEST normalized\r\nsecond line");
        assertThat(count("knowledge_source")).isEqualTo(sources);
        assertThat(p.path("extraction").path("text").asString()).isEqualTo("TEST normalized\nsecond line");
        var q = confirming(p);
        var r = confirm(p, q, aToken, 201);
        assertThat(count("knowledge_source")).isEqualTo(sources + 1);
        assertThat(r.path("created").path("revision").path("status").asString()).isEqualTo("DRAFT");
        var view = expect("GET", prov(r), null, aToken, 200);
        assertThat(view.path("origin").asString()).isEqualTo("IMPORTED");
        assertThat(view.path("status").asString()).isEqualTo("CURRENT");
        assertThat(view.path("snapshot").path("chunks").get(0).path("locatorStatus").asString())
                .isEqualTo("EXACT_SPAN");
        var replay = confirm(p, q, aToken, 200);
        assertThat(replay.path("created")).isEqualTo(r.path("created"));
        assertThat(replay.path("replayed").asBoolean()).isTrue();
        assertThat(count("knowledge_source")).isEqualTo(sources + 1);
        assertThat(jdbc.queryForObject("SELECT preview IS NULL FROM " + SCHEMA + ".knowledge_import_session WHERE id=?",
                Boolean.class, UUID.fromString(p.path("id").asString()))).isTrue();
        var foreign = expect("GET", prov(r), null, bToken, 404);
        expect("GET", prov(r), null, adminToken, 200);
        var audit = jdbc.queryForObject(
                "SELECT metadata::text FROM " + SCHEMA + ".knowledge_audit_event WHERE source_id=?", String.class,
                UUID.fromString(r.path("created").path("source").path("id").asString()));
        assertThat(audit).contains("snapshotId").doesNotContain("test.txt", "TEST normalized");
    }
    @Test
    void authorizationPrecedesMalformedMultipartAndForeignTemporaryIds() throws Exception {
        for (var token : Arrays.asList(null, ownerToken, pendingToken)) {
            assertThat(uploadResponse(token, "../bad.txt", "text/plain", "invalid").statusCode())
                    .isEqualTo(token == null ? 401 : 403);
        }
        var p = upload(aToken, "TEST private");
        String path = "/api/knowledge/imports/" + p.path("id").asString();
        expect("GET", path, null, adminToken, 404);
        expect("GET", path, null, bToken, 404);
        confirm(p, confirming(p), adminToken, 404);
        transition(aProfile, "suspend");
        expect("GET", path, null, aToken, 200);
        confirm(p, confirming(p), aToken, 403);
        expect("DELETE", path + "?version=0", null, aToken, 204);
    }
    @Test
    void cancellationReplayAndCapacityDoNotCreateDrafts() throws Exception {
        long sources = count("knowledge_source");
        var p = upload(aToken, "TEST1");
        upload(aToken, "TEST2");
        upload(aToken, "TEST3");
        var busy = uploadResponse(aToken, "test.txt", "text/plain", "TEST4");
        assertThat(busy.statusCode()).as(busy.body()).isEqualTo(429);
        assertThat(busy.headers().firstValue("retry-after")).contains("5");
        String path = "/api/knowledge/imports/" + p.path("id").asString();
        expect("DELETE", path + "?version=0", null, aToken, 204);
        expect("DELETE", path + "?version=0", null, aToken, 204);
        expect("DELETE", path + "?version=1", null, aToken, 204);
        assertThat(expect("GET", path, null, aToken, 200).path("extraction").isNull()).isTrue();
        upload(aToken, "TEST replacement");
        assertThat(count("knowledge_source")).isEqualTo(sources);
    }
    @Test
    void rejectedLineageRollsBackEveryGovernanceWrite() throws Exception {
        var p = upload(aToken, "TEST original");
        var q = confirming(p);
        ((ObjectNode) q.path("chunks").get(0)).put("content", "changed");
        var before = new LinkedHashMap<String, Long>();
        for (String t : List.of("knowledge_source", "knowledge_source_revision", "knowledge_chunk_revision",
                "knowledge_audit_event", "knowledge_import_document", "knowledge_import_revision_snapshot")) {
            before.put(t, count(t));
        }
        confirm(p, q, aToken, 400);
        for (var e : before.entrySet()) {
            assertThat(count(e.getKey())).as(e.getKey()).isEqualTo(e.getValue());
        }
        assertThat(expect("GET", "/api/knowledge/imports/" + p.path("id").asString(), null, aToken, 200).path("state")
                .asString()).isEqualTo("READY");
        ((ObjectNode) q.path("bindings").get(0)).put("locatorStatus", "UNVERIFIED");
        confirm(p, q, aToken, 201);
    }
    @Test
    void importedEditsAppendSnapshotsAndOldReceiptStaysFrozen() throws Exception {
        var p = upload(aToken, "TEST original");
        var q = confirming(p);
        var r = confirm(p, q, aToken, 201);
        var created = r.path("created");
        var save = saving(created);
        String revision = "/api/knowledge/revisions/" + created.path("revision").path("id").asString();
        expect("PUT", revision, save, aToken, 200);
        var first = expect("GET", prov(r), null, aToken, 200);
        assertThat(first.path("snapshot").path("draftSaveSequence").asLong()).isEqualTo(1);
        assertThat(first.path("snapshot").path("chunks").get(0).path("locatorStatus").asString())
                .isEqualTo("EXACT_SPAN");
        var live = expect("GET", revision, null, aToken, 200);
        save.put("version", live.path("version").asLong());
        ((ObjectNode) save.path("chunks").get(0)).put("content", "TEST changed content");
        expect("PUT", revision, save, aToken, 200);
        var edited = expect("GET", prov(r), null, aToken, 200);
        assertThat(edited.path("snapshot").path("chunks").get(0).path("locatorStatus").asString())
                .isEqualTo("UNVERIFIED");
        assertThat(confirm(p, q, aToken, 200).path("created")).isEqualTo(created);
        assertThat(count("knowledge_import_revision_snapshot")).isGreaterThanOrEqualTo(3);
    }
    @Test
    void simultaneousConfirmHasOneWinnerAndSameReceipt() throws Exception {
        var p = upload(aToken, "TEST concurrent");
        var q = confirming(p);
        long before = count("knowledge_source");
        var pool = Executors.newFixedThreadPool(2);
        try {
            var start = new CountDownLatch(1);
            Callable<HttpResponse<String>> action = () -> {
                start.await();
                return request("POST", "/api/knowledge/imports/" + p.path("id").asString() + "/confirm", q, aToken);
            };
            var a = pool.submit(action);
            var b = pool.submit(action);
            start.countDown();
            var responses = List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
            assertThat(responses.stream().map(HttpResponse::statusCode)).containsExactlyInAnyOrder(200, 201);
            assertThat(JSON.readTree(responses.get(0).body()).path("created"))
                    .isEqualTo(JSON.readTree(responses.get(1).body()).path("created"));
            assertThat(count("knowledge_source")).isEqualTo(before + 1);
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void retryBodyAndTargetConflictsNeverCreateAnotherSource() throws Exception {
        var p = upload(aToken, "TEST one");
        var q = confirming(p);
        confirm(p, q, aToken, 201);
        long before = count("knowledge_source");
        var altered = q.deepCopy();
        altered.put("reviewConfirmed", false);
        assertThat(confirm(p, altered, aToken, 409).path("code").asString()).isEqualTo("idempotency_conflict");
        var next = upload(aToken, "TEST two");
        assertThat(confirm(next, q, aToken, 409).path("code").asString()).isEqualTo("idempotency_conflict");
        var another = q.deepCopy();
        another.put("requestId", UUID.randomUUID().toString());
        assertThat(confirm(p, another, aToken, 409).path("code").asString()).isEqualTo("import_consumed");
        assertThat(count("knowledge_source")).isEqualTo(before);
    }
    @Test
    void manualSourceHasNoImportAuthorityOrExtraSnapshot() throws Exception {
        var c = create();
        var result = expect("GET",
                "/api/knowledge/revisions/" + c.path("revision").path("id").asString() + "/import-provenance", null,
                aToken, 200);
        assertThat(result.path("origin").asString()).isEqualTo("MANUAL");
        assertThat(result.path("status").asString()).isEqualTo("NOT_APPLICABLE");
        assertThat(result.path("document").isNull()).isTrue();
    }
    void shiftReady(UUID id, String interval) {
        jdbc.execute("BEGIN; ALTER TABLE " + SCHEMA
                + ".knowledge_import_session DISABLE TRIGGER ki_session_transition; UPDATE " + SCHEMA
                + ".knowledge_import_session SET created_at=created_at-interval '" + interval
                + "',expires_at=expires_at-interval '" + interval + "',purge_after=purge_after-interval '" + interval
                + "' WHERE id='" + id + "'; ALTER TABLE " + SCHEMA
                + ".knowledge_import_session ENABLE TRIGGER ki_session_transition; COMMIT;");
    }
    @Test
    void pgClockExpiryScrubCommitsBeforeGoneAndRemainsPrivate() throws Exception {
        var p = upload(aToken, "TEST expiry content");
        String path = "/api/knowledge/imports/" + p.path("id").asString();
        UUID id = UUID.fromString(p.path("id").asString());
        var before = expect("GET", path, null, aToken, 200);
        assertThat(before.path("expiresAt")).isEqualTo(p.path("expiresAt"));
        shiftReady(id, "31 minutes");
        expect("GET", path, null, adminToken, 404);
        expect("GET", path, null, aToken, 410);
        assertThat(jdbc.queryForObject(
                "SELECT state='EXPIRED' AND preview IS NULL AND purge_after=transitioned_at+interval '30 days' FROM "
                        + SCHEMA + ".knowledge_import_session WHERE id=?",
                Boolean.class, id)).isTrue();
        confirm(p, confirming(p), aToken, 410);
        expect("DELETE", path + "?version=0", null, aToken, 410);
        assertThat(expect("GET", "/api/knowledge/imports", null, aToken, 200).path("content").get(0).path("state")
                .asString()).isEqualTo("EXPIRED");
    }
    @Test
    void provenanceGuardsRejectMutationAndStaleSnapshotIsHonest() throws Exception {
        var p = upload(aToken, "TEST provenance");
        var r = confirm(p, confirming(p), aToken, 201);
        String source = r.path("created").path("source").path("id").asString();
        for (String sql : List.of(
                "UPDATE knowledge_import_document SET parser_version=parser_version WHERE source_id='" + source + "'",
                "DELETE FROM knowledge_import_document WHERE source_id='" + source + "'",
                "TRUNCATE knowledge_import_document",
                "UPDATE knowledge_import_revision_snapshot SET chunks_sha256=chunks_sha256 WHERE source_id='" + source
                        + "'",
                "DELETE FROM knowledge_import_revision_snapshot WHERE source_id='" + source + "'",
                "TRUNCATE knowledge_import_revision_snapshot", "TRUNCATE knowledge_import_session")) {
            String qualified = sql.replace("knowledge_import_", SCHEMA + ".knowledge_import_");
            assertThatThrownBy(() -> jdbc.execute(qualified)).isInstanceOf(DataAccessException.class);
        }
        UUID revision = UUID.fromString(r.path("created").path("revision").path("id").asString());
        // Simulates an old/OFF writer without a hook, only on this owned disposable schema.
        jdbc.update("UPDATE " + SCHEMA
                + ".knowledge_source_revision SET draft_save_sequence=draft_save_sequence+1,version=version+1 WHERE id=?",
                revision);
        assertThat(expect("GET", prov(r), null, aToken, 200).path("status").asString()).isEqualTo("STALE_SNAPSHOT");
    }
    @Test
    void malformedConfirmAndBodyLimitsLeaveReadyAndCleanScratch() throws Exception {
        var p = upload(aToken, "TEST strict confirm");
        var q = confirming(p);
        String path = "/api/knowledge/imports/" + p.path("id").asString() + "/confirm";
        for (String raw : List.of(JSON.writeValueAsString(q).replace("\"version\":0", "\"version\":-0"),
                JSON.writeValueAsString(q).replace("\"version\":0", "\"version\":\"0\""),
                JSON.writeValueAsString(q).replace("\"version\":0", "\"version\":0,\"version\":0"),
                JSON.writeValueAsString(q).replace("\"requestId\":\"", "\"unexpected\":true,\"requestId\":\""))) {
            var response = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + aToken)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(raw)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        }
        var response = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(15))
                        .header("Authorization", "Bearer " + aToken).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers
                                .ofInputStream(() -> new ByteArrayInputStream(new byte[2097153])))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
        assertThat(uploadResponse(aToken, "test.txt", "text/plain", "\u0000invalid").statusCode()).isEqualTo(415);
        upload(aToken, "TEST parser recovered");
        try (var files = Files.list(Path.of(importProperties.getPrivateRoot()))) {
            assertThat(files.map(f -> f.getFileName().toString()).toList())
                    .containsExactlyInAnyOrder(".knowledge-import-owner.lock", ".knowledge-import-root-id");
        }
    }
    @Test
    void nextRevisionInheritsOnlyVerifiedUnchangedChunksAndZeroChunkSaveWorks() throws Exception {
        var p = upload(aToken, "TEST next revision");
        var r = confirm(p, confirming(p), aToken, 201);
        var c = r.path("created");
        String revision = "/api/knowledge/revisions/" + c.path("revision").path("id").asString();
        // Use the normal workflow API, never change review state directly.
        var save = saving(c);
        ((ObjectNode) save.path("metadata")).put("authors", "TEST author").put("evidenceReference", "TEST evidence")
                .put("provenanceNotes", "TEST fixture");
        var origin = save.putObject("origin");
        origin.put("originClass", "EXTERNAL_REFERENCE").put("authorState", "NAMED").put("publicAuthorName",
                "TEST author");
        origin.put("declarationConfirmed", true).put("displayAuthorized", true);
        origin.put("authorshipEvidence", "TEST imported fixture authorship").put("displayAuthorizationEvidence",
                "TEST synthetic public name permission");
        origin.putNull("originalExpertUserId");
        var edited = expect("PUT", revision, save, aToken, 200);
        var submitted = expect("POST", revision + "/submit", Map.of("version", edited.path("version").asLong()), aToken,
                200);
        var withdrawn = expect("POST", revision + "/withdraw",
                Map.of("version", submitted.path("version").asLong(), "reason", "TEST next revision"), aToken, 200);
        var next = expect("POST", "/api/knowledge/sources/" + c.path("source").path("id").asString() + "/revisions",
                Map.of("baseRevisionId", withdrawn.path("id").asString(), "baseVersion",
                        withdrawn.path("version").asLong()),
                aToken, 201);
        assertThat(next.path("origin").path("declarationConfirmed").asBoolean()).isFalse();
        var view = expect("GET", "/api/knowledge/revisions/" + next.path("id").asString() + "/import-provenance", null,
                aToken, 200);
        assertThat(view.path("status").asString()).isEqualTo("CURRENT");
        assertThat(view.path("snapshot").path("chunks").get(0).path("locatorStatus").asString())
                .isEqualTo("EXACT_SPAN");
        var empty = JSON.createObjectNode();
        empty.put("version", next.path("version").asLong());
        empty.set("metadata", next.path("metadata"));
        empty.putArray("chunks");
        expect("PUT", "/api/knowledge/revisions/" + next.path("id").asString(), empty, aToken, 200);
        assertThat(expect("GET", "/api/knowledge/revisions/" + next.path("id").asString() + "/import-provenance", null,
                aToken, 200).path("snapshot").path("chunks").size()).isZero();
    }
    @AfterAll
    static void evidence() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("responses.json"), JSON.writeValueAsString(EVIDENCE));
    }
    @Test
    void receiptSnapshotAndAuditFailuresRollBackSourceAndKeepReady() throws Exception {
        for (String stage : List.of("receipt", "snapshot", "audit")) {
            var p = upload(aToken, "TEST injected transaction failure");
            long sources = count("knowledge_source"), documents = count("knowledge_import_document"),
                    snapshots = count("knowledge_import_revision_snapshot");
            if (stage.equals("receipt")) {
                doThrow(new IllegalStateException("TEST injected receipt failure")).when(importWrites).consumed(any(),
                        anyString(), any());
            }
            if (stage.equals("snapshot")) {
                doAnswer(invocation -> {
                    invocation.callRealMethod();
                    throw new IllegalStateException("TEST injected snapshot failure");
                }).when(importProvenance).saved(any(), anyLong(), anyLong());
            }
            if (stage.equals("audit")) {
                doThrow(new IllegalStateException("TEST injected audit failure")).when(auditWrites).saveAndFlush(any());
            }
            try {
                confirm(p, confirming(p), aToken, 500);
            } finally {
                reset(importWrites, importProvenance, auditWrites);
            }
            assertThat(count("knowledge_source")).isEqualTo(sources);
            assertThat(count("knowledge_import_document")).isEqualTo(documents);
            assertThat(count("knowledge_import_revision_snapshot")).isEqualTo(snapshots);
            String path = "/api/knowledge/imports/" + p.path("id").asString();
            assertThat(expect("GET", path, null, aToken, 200).path("state").asString()).isEqualTo("READY");
            expect("DELETE", path + "?version=0", null, aToken, 204);
        }
    }
    @Test
    void realChunkedMultipartLimitsAndRuntimeCatalogDriftFailBeforeExtraction() throws Exception {
        for (int bytes : List.of(5242880, 5242881, 6291457)) {
            byte[] prefix = "--TEST-LIMIT\r\nContent-Disposition: form-data; name=\"file\"; filename=\"test.txt\"\r\nContent-Type: text/plain\r\n\r\n"
                    .getBytes(StandardCharsets.UTF_8);
            byte[] suffix = "\r\n--TEST-LIMIT--\r\n".getBytes(StandardCharsets.UTF_8);
            byte[] body = new byte[prefix.length + bytes + suffix.length];
            Arrays.fill(body, (byte) 'T');
            System.arraycopy(prefix, 0, body, 0, prefix.length);
            System.arraycopy(suffix, 0, body, prefix.length + bytes, suffix.length);
            var response = http.send(HttpRequest
                    .newBuilder(URI.create("http://localhost:" + port + "/api/knowledge/imports"))
                    .timeout(Duration.ofSeconds(40)).header("Authorization", "Bearer " + aToken)
                    .header("Content-Type", "multipart/form-data; boundary=TEST-LIMIT")
                    .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
            assertThat(JSON.readTree(response.body()).path("code").asString()).isEqualTo(bytes == 5242880
                    ? "extracted_text_limit"
                    : bytes == 5242881 ? "file_too_large" : "request_too_large");
        }
        jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_import_document DISABLE TRIGGER ki_document_immutable");
        try {
            assertThat(uploadResponse(aToken, "test.txt", "text/plain", "TEST no extraction").statusCode())
                    .isEqualTo(503);
        } finally {
            jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_import_document ENABLE TRIGGER ki_document_immutable");
        }
        upload(aToken, "TEST still healthy");
    }
    @Test
    void admissionFailureDoesNotBlockRecoveryReadsOrConfirmation() throws Exception {
        var p = upload(aToken, "TEST recoverable preview");
        doThrow(new ImportFailure(503, "import_worker_unavailable")).when(importAdmission).requireHealthy();
        try {
            assertThat(uploadResponse(aToken, "test.txt", "text/plain", "TEST refused upload").statusCode())
                    .isEqualTo(503);
            expect("GET", "/api/knowledge/imports", null, aToken, 200);
            expect("GET", "/api/knowledge/imports/" + p.path("id").asString(), null, aToken, 200);
            confirm(p, confirming(p), aToken, 201);
        } finally {
            reset(importAdmission);
        }
    }
    @Test
    void currentAccountIsRecheckedAfterExtractionBeforeReadyCommit() throws Exception {
        long sessions = count("knowledge_import_session"), sources = count("knowledge_source");
        doAnswer(invocation -> {
            Object extracted = invocation.callRealMethod();
            var user = users.findById(aProfile.path("userId").asLong()).orElseThrow();
            user.setEnabled(false);
            users.saveAndFlush(user);
            return extracted;
        }).when(importChild).extract(any(), any(), any());
        try {
            assertThat(
                    uploadResponse(aToken, "test.txt", "text/plain", "TEST account changed during parse").statusCode())
                    .isEqualTo(403);
        } finally {
            reset(importChild);
        }
        assertThat(count("knowledge_import_session")).isEqualTo(sessions);
        assertThat(count("knowledge_source")).isEqualTo(sources);
        assertThat(uploadResponse(aToken, "test.txt", "text/plain", "TEST disabled JWT").statusCode()).isEqualTo(401);
        try (var files = Files.list(Path.of(importProperties.getPrivateRoot()))) {
            assertThat(files.count()).isEqualTo(2);
        }
    }
    @Test
    void observableUploadDisconnectCleansScratchAndReleasesPhysicalSession() throws Exception {
        var acquired = new CountDownLatch(1);
        long sessions = count("knowledge_import_session");
        doAnswer(invocation -> {
            Object lease = invocation.callRealMethod();
            acquired.countDown();
            return lease;
        }).when(importAdmission).acquire(anyLong());
        try {
            try (var socket = new Socket("127.0.0.1", port)) {
                var out = socket.getOutputStream();
                String headers = "POST /api/knowledge/imports HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer "
                        + aToken
                        + "\r\nContent-Type: multipart/form-data; boundary=TEST-DISCONNECT\r\nContent-Length: 100000\r\nConnection: close\r\n\r\n--TEST-DISCONNECT\r\nContent-Disposition: form-data; name=\"file\"; filename=\"test.txt\"\r\n\r\nTEST partial";
                out.write(headers.getBytes(StandardCharsets.UTF_8));
                out.flush();
                assertThat(acquired.await(10, TimeUnit.SECONDS)).isTrue();
            }
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean clean = false;
            while (System.nanoTime() < until) {
                try (var files = Files.list(Path.of(importProperties.getPrivateRoot()))) {
                    clean = files.count() == 2;
                }
                clean &= jdbc.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE application_name='duricare-import-admission'",
                        Long.class) == 0;
                if (clean) {
                    break;
                }
                Thread.sleep(50);
            }
            assertThat(clean).isTrue();
            assertThat(count("knowledge_import_session")).isEqualTo(sessions);
        } finally {
            reset(importAdmission);
        }
        upload(aToken, "TEST after disconnect");
    }
    @Test
    void explicitReviewMergeOmissionsAndUserLocatorHaveDistinctAssurance() throws Exception {
        String text = "TEST first\nTEST middle\nTEST third";
        var p = upload(aToken, text);
        var q = confirming(p);
        q.put("reviewConfirmed", false);
        confirm(p, q, aToken, 400);
        q.put("reviewConfirmed", true);
        long first = text.indexOf('\n'), third = text.lastIndexOf('\n') + 1;
        var spans = List.of(new Span(0L, 0L, first), new Span(0L, third, (long) text.length()));
        var extraction = ImportJson.JSON.treeToValue(p.path("extraction"), Extraction.class);
        var chunk = (ObjectNode) q.path("chunks").get(0);
        chunk.put("content", "TEST first\nTEST third");
        chunk.put("originalExcerpt", "TEST first\nTEST third");
        chunk.put("locator", ImportChunking.locator(extraction, spans));
        ((ObjectNode) q.path("bindings").get(0)).set("selectedSpans", JSON.valueToTree(spans));
        var r = confirm(p, q, aToken, 201);
        var view = expect("GET", prov(r), null, aToken, 200);
        assertThat(view.path("snapshot").path("omittedUtf16Units").asLong()).isEqualTo(third - first);
        assertThat(view.path("snapshot").path("chunks").get(0).path("selectedSpans").size()).isEqualTo(2);
        var edited = upload(aToken, "TEST original attribution");
        var assertion = confirming(edited);
        ((ObjectNode) assertion.path("chunks").get(0)).put("content", "TEST fully edited")
                .put("originalExcerpt", "TEST actor assertion").put("locator", "TEST user-selected locator");
        ((ObjectNode) assertion.path("bindings").get(0)).put("locatorStatus", "USER_VERIFIED")
                .putArray("selectedSpans");
        var asserted = confirm(edited, assertion, aToken, 201);
        assertThat(expect("GET", prov(asserted), null, aToken, 200).path("snapshot").path("chunks").get(0)
                .path("locatorStatus").asString()).isEqualTo("USER_VERIFIED");
    }
    @Test
    void concurrentCancelAndConfirmChooseOneTerminalState() throws Exception {
        for (int iteration = 0; iteration < 3; iteration++) {
            var p = upload(aToken, "TEST cancel/confirm race");
            var q = confirming(p);
            String path = "/api/knowledge/imports/" + p.path("id").asString();
            long before = count("knowledge_source");
            var pool = Executors.newFixedThreadPool(2);
            var start = new CountDownLatch(1);
            try {
                var confirming = pool.submit(() -> {
                    start.await();
                    return request("POST", path + "/confirm", q, aToken);
                });
                var cancelling = pool.submit(() -> {
                    start.await();
                    return request("DELETE", path + "?version=0", null, aToken);
                });
                start.countDown();
                int created = confirming.get(30, TimeUnit.SECONDS).statusCode(),
                        cancelled = cancelling.get(30, TimeUnit.SECONDS).statusCode();
                assertThat(created == 201 && cancelled == 409 || created == 409 && cancelled == 204).isTrue();
                assertThat(count("knowledge_source")).isEqualTo(before + (created == 201 ? 1 : 0));
                String state = expect("GET", path, null, aToken, 200).path("state").asString();
                assertThat(state).isEqualTo(created == 201 ? "CONSUMED" : "CANCELLED");
            } finally {
                pool.shutdownNow();
            }
        }
    }
    @Test
    void pgExpiryAfterRowWaitWinsOverBothCancelAndConfirm() throws Exception {
        var p = upload(aToken, "TEST queued expiry race");
        var q = confirming(p);
        UUID id = UUID.fromString(p.path("id").asString());
        String path = "/api/knowledge/imports/" + id;
        long before = count("knowledge_source");
        jdbc.execute("BEGIN; ALTER TABLE " + SCHEMA
                + ".knowledge_import_session DISABLE TRIGGER ki_session_transition; WITH moment AS MATERIALIZED(SELECT clock_timestamp() AS at) UPDATE "
                + SCHEMA
                + ".knowledge_import_session SET created_at=moment.at-interval '29 minutes 59 seconds',expires_at=moment.at+interval '1 second',purge_after=moment.at+interval '1 second 30 days' FROM moment WHERE id='"
                + id + "'; ALTER TABLE " + SCHEMA
                + ".knowledge_import_session ENABLE TRIGGER ki_session_transition; COMMIT;");
        var pool = Executors.newFixedThreadPool(2);
        try (var lock = TestDatabaseGuard.connection(); var statement = lock.createStatement()) {
            lock.setAutoCommit(false);
            statement
                    .executeQuery(
                            "SELECT id FROM " + SCHEMA + ".knowledge_import_session WHERE id='" + id + "' FOR UPDATE")
                    .close();
            var confirming = pool.submit(() -> request("POST", path + "/confirm", q, aToken));
            var cancelling = pool.submit(() -> request("DELETE", path + "?version=0", null, aToken));
            Thread.sleep(1250);
            lock.commit();
            assertThat(confirming.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(410);
            assertThat(cancelling.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(410);
            assertThat(count("knowledge_source")).isEqualTo(before);
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void terminalRetentionPurgeNeverDeletesDurableDocumentOrRecreatesOldImportId() throws Exception {
        var p = upload(aToken, "TEST durable history");
        var q = confirming(p);
        var r = confirm(p, q, aToken, 201);
        UUID id = UUID.fromString(p.path("id").asString());
        long documents = count("knowledge_import_document"), snapshots = count("knowledge_import_revision_snapshot");
        jdbc.execute("BEGIN; ALTER TABLE " + SCHEMA
                + ".knowledge_import_session DISABLE TRIGGER ki_session_transition; UPDATE " + SCHEMA
                + ".knowledge_import_session SET created_at=created_at-interval '31 days',expires_at=expires_at-interval '31 days',transitioned_at=transitioned_at-interval '31 days',purge_after=purge_after-interval '31 days' WHERE id='"
                + id + "'; ALTER TABLE " + SCHEMA
                + ".knowledge_import_session ENABLE TRIGGER ki_session_transition; COMMIT;");
        expect("GET", "/api/knowledge/imports/" + id, null, aToken, 404);
        confirm(p, q, aToken, 404);
        assertThat(count("knowledge_import_document")).isEqualTo(documents);
        assertThat(count("knowledge_import_revision_snapshot")).isEqualTo(snapshots);
        assertThat(expect("GET", prov(r), null, aToken, 200).path("status").asString()).isEqualTo("CURRENT");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void externalImportOriginSurvivesReviewAndPublicationRegardlessOfUploader(boolean expertUploads) throws Exception {
        String contributor = expertUploads ? aToken : adminToken;
        var preview = upload(contributor, "TEST VietGAP synthetic reference text");
        var input = confirming(preview);
        var metadata = (ObjectNode) input.path("metadata");
        metadata.put("evidenceReference", "TEST original external reference");
        metadata.put("provenanceNotes", "TEST source origin");
        var origin = input.putObject("origin");
        origin.put("originClass", "EXTERNAL_REFERENCE");
        origin.put("authorState", "NAMED");
        origin.put("publicAuthorName", "TEST external authoring organization");
        origin.put("declarationConfirmed", true);
        origin.put("displayAuthorized", true);
        origin.put("authorshipEvidence", "TEST external responsibility evidence");
        origin.put("displayAuthorizationEvidence", "TEST permitted public name");
        origin.putNull("originalExpertUserId");
        var receipt = confirm(preview, input, contributor, 201);
        var revision = receipt.path("created").path("revision");
        assertThat(revision.path("origin").path("originClass").asString()).isEqualTo("EXTERNAL_REFERENCE");
        assertThat(confirm(preview, input, contributor, 200).path("replayed").asBoolean()).isTrue();
        var changed = input.deepCopy();
        ((ObjectNode) changed.path("origin")).put("publicAuthorName", "TEST changed name");
        confirm(preview, changed, contributor, 409);
        var submitted = expect("POST", "/api/knowledge/revisions/" + revision.path("id").asString() + "/submit",
                Map.of("version", revision.path("version").asLong()), contributor, 200);
        var assignment = expect("POST", "/api/admin/knowledge/revisions/" + revision.path("id").asString() + "/assign",
                Map.of("version", submitted.path("version").asLong(), "reviewerUserId",
                        bProfile.path("userId").asLong(), "reason", "TEST independent review"),
                adminToken, 201);
        var decision = JSON.createObjectNode();
        decision.put("version", assignment.path("revision").path("version").asLong());
        decision.put("assignmentVersion", assignment.path("version").asLong());
        decision.put("outcome", "APPROVED");
        decision.put("reason", "TEST review external document");
        decision.put("assessedTier", "A");
        decision.put("tierRationale", "TEST fixture tier");
        decision.put("conflictOfInterestDeclared", false);
        decision.put("checkedSource", true);
        decision.put("checkedFaithfulness", true);
        decision.put("checkedApplicability", true);
        decision.put("checkedOrigin", true);
        decision.put("originHash", revision.path("originHash").asString());
        var approved = expect("POST", "/api/knowledge/reviews/" + assignment.path("id").asString() + "/decision",
                decision, bToken, 200).path("revision");
        var publish = JSON.createObjectNode();
        publish.put("requestId", UUID.randomUUID().toString());
        publish.put("version", 0);
        publish.put("revisionId", revision.path("id").asString());
        publish.put("revisionVersion", approved.path("version").asLong());
        publish.put("reason", "TEST external document publication");
        publish.put("disclosureConfirmed", true);
        var publication = expect("POST",
                "/api/admin/knowledge/sources/" + approved.path("sourceId").asString() + "/publications", publish,
                adminToken, 202);
        var publicOrigin = jdbc.queryForObject(
                "SELECT public_origin::text FROM " + SCHEMA
                        + ".knowledge_publication_origin WHERE publication_id=?::uuid",
                String.class, publication.path("publication").path("id").asString());
        assertThat(JSON.readTree(publicOrigin).path("originClass").asString()).isEqualTo("EXTERNAL_REFERENCE");
        assertThat(JSON.readTree(publicOrigin).path("publicAuthorName").asString())
                .isEqualTo("TEST external authoring organization");
        assertThat(publicOrigin).doesNotContain("reviewerUserId", "originalExpertUserId", "authorshipEvidence",
                "permission");
    }

}
