package ctu.project.DuriCare.knowledge.governance;

import io.qdrant.client.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Duration;
import java.util.*;

/**
 * Bounded helper for the approved private local namespace. Account tokens
 * remain in memory; output contains only allowlisted synthetic fixture evidence.
 */
public final class LiveFixture {
    static String PASSWORD; static LiveRecord RECORD; static LiveBudget BUDGET; static LiveTransports TRANSPORTS;
    static final String ADMIN = "test-rag-controlled-admin@example.invalid";
    static String SCHEMA;
    static String GOVERNED,LEGACY;

    static final List<Map<String, Object>> EVENTS = new ArrayList<>();
    static int calls;

    public static void main(String[] args){
        try{run(args);}catch(Exception failure){
            System.out.println("RAG_LIVE_REFUSED "+PublicationCanonical.JSON.writeValueAsString(Map.of("code",failure instanceof LiveBudget.Refusal f?f.code:"CONTROL_HELPER_FAILED","exceptionClass",failure.getClass().getName())));System.exit(2);
        }
    }
    static void run(String[] args)throws Exception {
        check(args.length==2,"CONTROL_RECORD_AND_MODE_REQUIRED");run(args,new LiveRecord(java.nio.file.Path.of(args[0])),null);
    }
    static void run(String[] args,LiveRecord supplied,java.util.function.Consumer<okhttp3.OkHttpClient.Builder> offlineTransport)throws Exception {
        RECORD=supplied;
        if(RECORD.real!=null)RECORD.real.entry(args[1]);
        RECORD.checkArtifacts(java.nio.file.Path.of(System.getProperty("rag.live.appJar","/app/app.jar")),java.nio.file.Path.of(System.getProperty("rag.live.helperJar","/app/worker-control.jar")));
        var ledger=java.nio.file.Path.of("/control/ledger-"+RECORD.hash+".json");
        if(args[1].equals("init-ledger")){
            LiveBudget.initializeWindow(ledger,RECORD);
            System.out.println("RAG_LIVE_RESULT {\"result\":{\"ledgerInitialized\":true},\"helperProviderCalls\":0}");return;
        }
        BUDGET=new LiveBudget(ledger,RECORD);TRANSPORTS=new LiveTransports(RECORD,BUDGET,offlineTransport);
        long providerBefore=LiveBudget.number(LiveBudget.object(BUDGET.snapshot().get("counts")).get("providerHttp"));
        PASSWORD=RECORD.credential("admin");SCHEMA=RECORD.text("target.schema");GOVERNED=RECORD.text("target.collection");LEGACY=RECORD.text("target.legacyCollection");
        Object result;
        try(var transports=TRANSPORTS){
            switch(args[1]){
                case "bootstrap-no-evidence" -> {check(RECORD.setup,"SETUP_APPROVAL_REQUIRED");bootstrap(false);result=Map.of("schema",SCHEMA,"bootstrapped",true);}
                case "expand-evidence" -> {check(RECORD.setup,"SETUP_APPROVAL_REQUIRED");execute(sql("governed-evidence-expand.sql"));collections();result=creationReceipt();}
                case "bootstrap" -> {check(RECORD.setup,"SETUP_APPROVAL_REQUIRED");bootstrap(true);result=creationReceipt();}
                case "serve" -> {call("GET","/api/auth/me",null,null,401);result=Map.of("served",true);}
                case "prepare" -> {check(RECORD.setup,"SETUP_APPROVAL_REQUIRED");result=prepare();}
                case "publish" -> {check(RECORD.setup,"SETUP_APPROVAL_REQUIRED");result=publish(input());}
                case "prepare-replacement" -> {check(RECORD.setup,"SETUP_APPROVAL_REQUIRED");result=prepareReplacement(input());}
                case "publish-replacement" -> result=publishReplacement(input());
                case "seed-legacy" -> result=seedLegacy();
                case "pair-receipt" -> result=pairReceipt(input());
                case "verify" -> result=verify(input());
                case "cleanup-verify" -> result=cleanupVerify(input());
                case "canaries" -> {var state=input();check(vectorCanaries().equals(state.path("vectorCanaries")),"VECTOR_CANARY_CHANGED");result=Map.of("unchanged",true);}
                case "revoke" -> {
                    var state=input();String pid=state.path("receipt").path("publication").path("id").asText();
                    if(RECORD.real!=null)check(RECORD.fixtures().values().stream().anyMatch(f->f.path("publicationId").asText().equals(pid)),"REVOKE_PUBLICATION_SCOPE");
                    String admin=login(ADMIN);
                    var detail=call("GET","/api/admin/knowledge/publications/"+pid,null,admin,200);
                    result=call("POST","/api/admin/knowledge/publications/"+pid+"/revoke",Map.of("requestId",UUID.randomUUID().toString(),"version",detail.path("head").path("version").asLong(),"reason","TEST bounded cleanup rehearsal"),admin,200);
                }
                default -> {
                    check(RECORD.real!=null&&args[1].startsWith("QUERY_"),"CONTROL_MODE_NOT_ALLOWED");
                    result=call("POST","/api/admin/rag-live/query",Map.of("queryId",args[1]),login(ADMIN),200);
                }
            }
            var snapshot=BUDGET.snapshot();long observed=LiveBudget.number(LiveBudget.object(snapshot.get("counts")).get("providerHttp"))-providerBefore;
            System.out.println("RAG_LIVE_RESULT "+PublicationCanonical.JSON.writeValueAsString(Map.of("result",result,"helperHttpResponses",calls,"events",EVENTS,"helperProviderCalls",observed,"providerAttribution","SHARED_STAGE_DELTA_NOT_EXCLUSIVE","sharedBudget",snapshot)));
        }
    }

    static JsonNode input() throws Exception {
        byte[] bytes = System.in.readNBytes(65_537);
        check(bytes.length <= 65_536, "OFFLINE_INPUT_SIZE");
        return PublicationCanonical.JSON.readTree(bytes);
    }
    static Map<String,Object> creationReceipt(){
        if(RECORD.real==null)return Map.of("schema",SCHEMA,"engine","RAG-LIVE-FAKE-1","dimension",3072,"collections",List.of(GOVERNED,LEGACY),"scope","DISPOSABLE_CREATED_BY_HARNESS");
        check(RECORD.real.canEmitRealReceipt(),"REAL_RECEIPT_NOT_FROM_FAKE");
        return Map.of("schema",SCHEMA,"engine","GOOGLE_GENAI_TEST_PAIR_PROFILE","dimension",3072,"collections",List.of(GOVERNED,LEGACY),"scope","REAL_TEST","executionId",RECORD.real.text("executionId"),"producerRecordSha256",RECORD.hash,"identityPolicySha256",RECORD.real.text("identityPolicy.policySha256"));
    }

    static void check(boolean condition, String code) {
        if (!condition) throw new IllegalStateException(code);
    }

    static String fingerprintHash(PublicationDtos.Fingerprint fingerprint) {
        return PublicationCanonical.hash("DURI-PUB-FINGERPRINT-1\n" + PublicationCanonical.encode(PublicationConfig.projection(fingerprint)));
    }

    static String receiptHash(Map<String, Object> receipt) {
        return PublicationCanonical.hash("DURI-PUB-RECEIPT-1\n" + PublicationCanonical.encode(receipt));
    }

    static Connection database()throws Exception {BUDGET.remainingMillis();return RECORD.database();}

    static void execute(String sql) throws Exception {
        try (var c = database(); var s = c.createStatement()) {
            s.execute(sql);
        }
    }

    static String sql(String name) throws Exception {
        return new String(Objects.requireNonNull(LiveFixture.class.getResourceAsStream("/db/" + name)).readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
    }

    static void bootstrap(boolean expanded) throws Exception {
        execute("CREATE SCHEMA " + SCHEMA);
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(RECORD.text("target.jdbcUrl"), RECORD.text("target.role"), RECORD.credential("database")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.DuriCare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", SCHEMA, "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
        } finally {
            factory.destroy();
        }
        execute("DROP TABLE " + SCHEMA + ".knowledge_review_decision," + SCHEMA + ".knowledge_review_assignment");
        for (String name : List.of("expert-phase1a.sql", "knowledge-phase1b1.sql", "knowledge-gov002.sql", "knowledge-gov002.sql"))
            execute(sql(name));
        execute("DROP TABLE " + SCHEMA + ".knowledge_publication_event," + SCHEMA + ".knowledge_publication_run," + SCHEMA + ".knowledge_publication_job," + SCHEMA + ".knowledge_publication," + SCHEMA + ".knowledge_publication_head CASCADE");
        execute(sql("knowledge-publication-foundation.sql"));
        execute(sql("knowledge-publication-worker.sql"));
        execute("ALTER TABLE " + SCHEMA + ".agent_message DROP COLUMN knowledge_evidence; ALTER TABLE " + SCHEMA + ".alert DROP COLUMN knowledge_evidence");
        if (expanded) execute(sql("governed-evidence-expand.sql"));
        for (String table : List.of("agent_conversation", "agent_message", "iotlab_stream_mapping", "iotlab_mapping_progress", "iotlab_run_log", "iotlab_health_notification_state"))
            execute("ALTER TABLE " + SCHEMA + "." + table + " ENABLE ROW LEVEL SECURITY; REVOKE ALL ON " + SCHEMA + "." + table + " FROM PUBLIC,anon,authenticated");
        // The application AdminSeedRunner creates the initial test administrator.
        execute("CREATE TABLE " + SCHEMA + ".test_unrelated_canary(id integer PRIMARY KEY,value text NOT NULL); INSERT INTO " + SCHEMA + ".test_unrelated_canary VALUES (1,'TEST retain history')");
        if (!expanded) return;
        collections();
    }
    static void collections()throws Exception {
        for (String collection : List.of(GOVERNED,LEGACY)) {
            check(collection.startsWith("rag_control_"), "CONTROL_COLLECTION");
            vector("PUT", "/collections/" + collection, Map.of("vectors", Map.of("size",3072,"distance","Cosine")));
        }
        if(RECORD.fake){
            var vector=new ArrayList<Double>(Collections.nCopies(3072,0.0));vector.set(0,1.0);
            // RAG-LIVE-FAKE-1 deterministically returns this exact vector for
            // DOCUMENT and QUERY; this proves only the synthetic test identity.
            vector("PUT", "/collections/" + LEGACY + "/points", Map.of("points", List.of(Map.of("id", "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "vector", vector, "payload", Map.of("kind", "TEST-legacy-canary","doc_content","TEST synthetic legacy canary","sourceName","TEST synthetic fixture","tier","UNKNOWN")))));
        }
        if(RECORD.fake)vector("PUT", "/collections/" + GOVERNED + "/points", Map.of("points", List.of(Map.of("id", "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", "vector", Collections.nCopies(3072,0.02), "payload", Map.of("kind", "TEST-unrelated-namespace", "publicationId", "cccccccc-cccc-4ccc-8ccc-cccccccccccc", "indexRunId", "dddddddd-dddd-4ddd-8ddd-dddddddddddd")))));
    }

    static JsonNode exchange(String base, String method, String path, Object body, String token, int expected) throws Exception {
        var response=TRANSPORTS.local(base,method,path,body,token,base.equals(RECORD.text("target.vectorRestOrigin")));calls++;
        String responseBody=response.body()==null?"":PublicationCanonical.JSON.writeValueAsString(response.body());
        boolean privateAccount = path.startsWith("/api/auth/") || path.startsWith("/api/admin/experts");
        var event = new LinkedHashMap<String, Object>();
        event.put("method", method);
        event.put("path", path);
        event.put("status", response.status());
        event.put("request", privateAccount ? "ACCOUNT_FIELDS_REDACTED" : body);
        event.put("response", privateAccount ? "ACCOUNT_FIELDS_REDACTED" : responseBody);
        event.put("location", null);
        EVENTS.add(event);
        check(response.status() == expected, "OFFLINE_HTTP_" + response.status() + "_EXPECTED_" + expected);
        return response.body()==null?PublicationCanonical.JSON.createObjectNode():response.body();
    }

    static JsonNode call(String method, String path, Object body, String token, int expected) throws Exception {
        return exchange(RECORD.text("target.apiOrigin"), method, path, body, token, expected);
    }

    static JsonNode vector(String method, String path, Object body) throws Exception {
        check(path.startsWith("/collections/rag_control_"),"CONTROL_VECTOR_PATH");
        return exchange(RECORD.text("target.vectorRestOrigin"), method, path, body, null, 200);
    }

    static ObjectNode vectorCanaries() throws Exception {
        var result = PublicationCanonical.JSON.createObjectNode();
        if(!RECORD.fake){
            String id=RECORD.real.text("inputs.legacyPointId");
            result.put(LEGACY,PublicationCanonical.hash(PublicationCanonical.JSON.writeValueAsString(vector("POST","/collections/"+LEGACY+"/points",Map.of("ids",List.of(id),"with_payload",true,"with_vector",true)).path("result"))));
            return result;
        }
        for (String collection : List.of(LEGACY, GOVERNED)) {
            String id = collection.equals(LEGACY) ? "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa" : "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
            result.put(collection,PublicationCanonical.hash(PublicationCanonical.JSON.writeValueAsString(vector("POST", "/collections/" + collection + "/points", Map.of("ids", List.of(id), "with_payload", true, "with_vector", true)).path("result"))));
        }
        return result;
    }

    static String login(String email) throws Exception {
        return call("POST", "/api/auth/login", Map.of("email", email, "password", PASSWORD), null, 200).path("accessToken").asText();
    }

    static JsonNode expert(String admin, String email) throws Exception {
        var p = call("POST", "/api/admin/experts", Map.of("email", email, "initialPassword", PASSWORD, "fullName", "TEST synthetic fixture account", "specialties", "TEST indexing protocol, not agronomic authority"), admin, 201);
        return call("POST", "/api/admin/experts/" + p.path("id").asText() + "/verify", Map.of("version", p.path("version").asLong(), "reason", "TEST offline workflow verification only"), admin, 200);
    }

    static ObjectNode sourceBody(String title, int count) {
        var body = PublicationCanonical.JSON.createObjectNode();
        var m = body.putObject("metadata");
        m.put("title", title);
        m.put("sourceType", "OTHER");
        m.put("authors", "TEST synthetic author");
        m.put("evidenceReference", "TEST generated content; no external source");
        m.put("provenanceNotes", "TEST disposable workflow only; not scientific gold");
        m.put("proposedTier", "UNKNOWN");
        var chunks = body.putArray("chunks");
        for (int i = 0; i < count; i++) {
            var chunk = chunks.addObject();
            chunk.put("title", "TEST chunk " + i);
            chunk.put("topic", "GENERAL");
            chunk.putNull("stage");
            chunk.put("content", RECORD.json.path("corpus").path(0).path("content").asText());
            chunk.put("originalExcerpt", "TEST generated excerpt " + i);
            chunk.put("locator", "TEST section " + i);
        }
        return body;
    }

    static JsonNode prepare() throws Exception {
        String admin = login(ADMIN), authorEmail = "test-rag-index-author@example.invalid", reviewerEmail = "test-rag-index-reviewer@example.invalid";
        var author = expert(admin, authorEmail);
        var reviewer = expert(admin, reviewerEmail);
        String authorToken = login(authorEmail);
        var source = call("POST", "/api/knowledge/sources", sourceBody("TEST indexing acceptance", 1), authorToken, 201);
        var unrelated = call("POST", "/api/knowledge/sources", sourceBody("TEST unrelated draft preservation", 1), authorToken, 201);
        // Baseline committed database values through GET. The create response
        // still holds the entity's nanoseconds; PostgreSQL persists microseconds.
        var unrelatedPersisted = call("GET", "/api/knowledge/revisions/" + unrelated.path("revision").path("id").asText(), null, admin, 200);
        var revision = call("POST", "/api/knowledge/revisions/" + source.path("revision").path("id").asText() + "/submit", Map.of("version", source.path("revision").path("version").asLong()), authorToken, 200);
        var assignment = call("POST", "/api/admin/knowledge/revisions/" + revision.path("id").asText() + "/assign", Map.of("version", revision.path("version").asLong(), "reviewerUserId", reviewer.path("userId").asLong(), "reason", "TEST synthetic workflow"), admin, 201);
        var assigned = assignment.path("revision");
        call("POST", "/api/knowledge/reviews/" + assignment.path("id").asText() + "/decision", Map.of("version", assigned.path("version").asLong(), "assignmentVersion", assignment.path("version").asLong(), "outcome", "APPROVED", "reason", "TEST simulated reviewer; not expert acceptance", "assessedTier", "C", "tierRationale", "TEST fixture only", "conflictOfInterestDeclared", false, "checkedSource", true, "checkedFaithfulness", true, "checkedApplicability", true), login(reviewerEmail), 200);
        var approved = call("GET", "/api/knowledge/revisions/" + revision.path("id").asText(), null, admin, 200);
        var result = PublicationCanonical.JSON.createObjectNode();
        result.set("revision", approved);
        result.put("reviewerUserId",reviewer.path("userId").asLong());
        result.set("unrelatedDraft", unrelated);
        result.put("requestId", UUID.randomUUID().toString());
        result.set("unrelatedPersistedRevision", unrelatedPersisted);
        result.set("vectorCanaries", vectorCanaries());
        result.put("fixtureDisclosure", "SYNTHETIC; simulated review is not scientific/provider acceptance");
        return result;
    }

    static JsonNode publish(JsonNode state) throws Exception {
        String admin = login(ADMIN);
        var revision = state.path("revision");
        var body = Map.of("requestId", state.path("requestId").asText(), "version", 0, "revisionId", revision.path("id").asText(), "revisionVersion", revision.path("version").asLong(), "reason", "TEST bounded offline index", "disclosureConfirmed", true);
        var identities = new ArrayList<Object>();
        for (var c : revision.path("chunks"))
            identities.add(Map.of("chunkId", c.path("chunkId").asText(), "contentSha256", PublicationCanonical.hash(c.path("content").asText())));
        System.out.println("RAG_INDEX_PREPUBLICATION " + PublicationCanonical.JSON.writeValueAsString(Map.of("sourceId", revision.path("sourceId").asText(), "revisionId", revision.path("id").asText(), "requestId", state.path("requestId").asText(), "chunks", identities)));
        String path = "/api/admin/knowledge/sources/" + revision.path("sourceId").asText() + "/publications";
        var receipt = call("POST", path, body, admin, 202);
        var replay = call("POST", path, body, admin, 202);
        check(replay.path("replayed").asBoolean() && receipt.path("publication").path("id").asText().equals(replay.path("publication").path("id").asText()), "OFFLINE_RECEIPT_REPLAY");
        var operation = call("GET", "/api/admin/knowledge/publication-operations/" + state.path("requestId").asText(), null, admin, 200);
        check(operation.path("responseStatus").asInt() == 202, "OFFLINE_OPERATION_RECEIPT");
        var result = state.deepCopy();
        ((ObjectNode) result).set("receipt", receipt);
        ((ObjectNode) result).set("operation", operation);
        return result;
    }

    static JsonNode prepareReplacement(JsonNode state)throws Exception{
        check(!state.path("receipt").path("publication").path("id").asText().isBlank(),"PUBLISH_PRIMARY_FIRST");
        String admin=login(ADMIN),author=login("test-rag-index-author@example.invalid");var base=state.path("revision");
        var revision=call("POST","/api/knowledge/sources/"+base.path("sourceId").asText()+"/revisions",Map.of("baseRevisionId",base.path("id").asText(),"baseVersion",base.path("version").asLong()),author,201);
        var body=sourceBody("TEST replacement acceptance",1);body.put("version",revision.path("version").asLong());
        String content=RECORD.real==null?RECORD.node("corpus").path(0).path("content").asText():RECORD.real.text("inputs.replacement.text");
        ((ObjectNode)body.path("chunks").path(0)).put("content",content);
        revision=call("PUT","/api/knowledge/revisions/"+revision.path("id").asText(),body,author,200);
        revision=call("POST","/api/knowledge/revisions/"+revision.path("id").asText()+"/submit",Map.of("version",revision.path("version").asLong()),author,200);
        var assignment=call("POST","/api/admin/knowledge/revisions/"+revision.path("id").asText()+"/assign",Map.of("version",revision.path("version").asLong(),"reviewerUserId",state.path("reviewerUserId").asLong(),"reason","TEST replacement"),admin,201);
        call("POST","/api/knowledge/reviews/"+assignment.path("id").asText()+"/decision",Map.of("version",assignment.path("revision").path("version").asLong(),"assignmentVersion",assignment.path("version").asLong(),"outcome","APPROVED","reason","TEST synthetic; not professional acceptance","assessedTier","C","tierRationale","TEST only","conflictOfInterestDeclared",false,"checkedSource",true,"checkedFaithfulness",true,"checkedApplicability",true),login("test-rag-index-reviewer@example.invalid"),200);
        var result=(ObjectNode)state.deepCopy();result.set("replacementRevision",call("GET","/api/knowledge/revisions/"+revision.path("id").asText(),null,admin,200));result.put("replacementRequestId",UUID.randomUUID().toString());return result;
    }
    static JsonNode publishReplacement(JsonNode state)throws Exception{
        if(RECORD.real!=null){var approved=parseApprovedFixture();check(state.path("replacementRevision").equals(approved.path("replacementRevision"))&&state.path("replacementRequestId").equals(approved.path("replacementRequestId")),"REPLACEMENT_FIXTURE_SCOPE");}
        String admin=login(ADMIN);var revision=state.path("replacementRevision");
        var old=call("GET","/api/admin/knowledge/publications/"+state.path("receipt").path("publication").path("id").asText(),null,admin,200);
        var receipt=call("POST","/api/admin/knowledge/sources/"+revision.path("sourceId").asText()+"/publications",Map.of("requestId",state.path("replacementRequestId").asText(),"version",old.path("head").path("version").asLong(),"revisionId",revision.path("id").asText(),"revisionVersion",revision.path("version").asLong(),"reason","TEST bounded replacement","disclosureConfirmed",true),admin,202);
        var result=(ObjectNode)receipt.deepCopy();result.put("producerRecordSha256",RECORD.hash);result.put("scope",RECORD.fake?"DISPOSABLE":RECORD.real.canEmitRealReceipt()?"REAL_TEST":"OFFLINE_REHEARSAL");result.put("requestId",state.path("replacementRequestId").asText());return result;
    }
    static JsonNode parseApprovedFixture()throws Exception{byte[] bytes=LiveRecord.local(RECORD.directory.resolve("fixtures.json"));check(LiveRecord.sha(bytes).equals(RECORD.real.text("bindings.fixturesSha256")),"FIXTURE_BYTES");return LiveRecord.parse(bytes);}
    static Map<String,Object> seedLegacy()throws Exception{
        check(RECORD.real!=null&&RECORD.real.seedLegacy(),"LEGACY_SEED_SCOPE");
        var input=RECORD.real.text("inputs.legacy.text");var value=TRANSPORTS.embedding().embed(input);
        vector("PUT","/collections/"+LEGACY+"/points",Map.of("points",List.of(Map.of("id",RECORD.real.text("inputs.legacyPointId"),"vector",value,"payload",Map.of("doc_content",input,"sourceName","TEST matched legacy","tier","UNKNOWN","topic","GENERAL")))));
        return Map.of("legacyVectorSha256",PublicationCanonical.hash(PublicationCanonical.JSON.writeValueAsString(value)),"legacyTextSha256",PublicationCanonical.hash(input),"vectorCanaries",vectorCanaries());
    }
    static Map<String,Object> pairReceipt(JsonNode state)throws Exception{
        check(RECORD.real!=null&&RECORD.real.stage().equals("S1")&&RECORD.real.canEmitRealReceipt(),"REAL_RECEIPT_NOT_FROM_FAKE");
        var verified=verify(state.path("verified"));var seed=state.path("seed");
        check(seed.path("legacyTextSha256").asText().equals(RECORD.real.text("inputs.legacy.sha256"))&&seed.path("legacyVectorSha256").asText().matches("[a-f0-9]{64}"),"LEGACY_SEED_RECEIPT");
        var result=new LinkedHashMap<String,Object>();result.put("format","RAG-LIVE-MATCHED-PAIR-2");result.put("scope","REAL_TEST");result.put("producerRecordSha256",RECORD.hash);result.put("executionId",RECORD.real.text("executionId"));result.put("identityPolicySha256",RECORD.real.text("identityPolicy.policySha256"));result.put("providerOrigin",RECORD.text("provider.origin"));result.put("measurementMode","REAL_TRANSPORT");result.put("immutableServedRevisionVerified",false);result.put("legacyCollection",LEGACY);result.put("governedCollection",GOVERNED);result.put("legacyTextSha256",seed.path("legacyTextSha256").asText());result.put("legacyVectorSha256",seed.path("legacyVectorSha256").asText());result.put("governedReceiptHash",verified.path("jobDetail").path("runs").path("content").path(0).path("receiptHash").asText());return result;
    }

    static JsonNode verify(JsonNode state) throws Exception {
        String admin = login(ADMIN), publication = state.path("receipt").path("publication").path("id").asText();
        var detail = call("GET", "/api/admin/knowledge/publications/" + publication, null, admin, 200);
        var job = detail.path("jobs").path("content").get(0);
        boolean active=RECORD.bool("flags.activation");
        check(active?detail.path("publication").path("status").asText().equals("ACTIVE")&&detail.path("head").path("activePublicationId").asText().equals(publication):detail.path("publication").path("status").asText().equals("PENDING") && detail.path("head").path("activePublicationId").isNull() && detail.path("acceptedIndexRunId").isNull(), "ACTIVATION_STATE");
        check(job.path("status").asText().equals(active?"SUCCEEDED":"WAITING_GATE") && job.path("claimCount").asInt() >= 1 && job.path("claimCount").asInt() <= 5, "INDEX_TERMINAL_REQUIRED");
        var jobDetail = call("GET", "/api/admin/knowledge/publication-jobs/" + job.path("id").asText(), null, admin, 200);
        var run = jobDetail.path("runs").path("content").get(0);
        check(run.path("status").asText().equals(active?"SUCCEEDED":"VERIFIED"), "VERIFIED_OR_ACCEPTED_RUN_REQUIRED");
        var fp = PublicationCanonical.JSON.treeToValue(detail.path("fingerprint"), PublicationDtos.Fingerprint.class);
        @SuppressWarnings("unchecked") Map<String, Object> manifest = PublicationCanonical.JSON.treeToValue(detail.path("manifest"), Map.class);
        var lease = new PublicationWork.Lease(UUID.fromString(detail.path("publication").path("sourceId").asText()), UUID.fromString(publication), UUID.fromString(job.path("id").asText()), UUID.fromString(run.path("id").asText()), new UUID(0, 0), run.path("fence").asLong(), job.path("claimCount").asInt(), detail.path("publication").path("generation").asLong(), "INDEX", fp, manifest, detail.path("publication").path("manifestHash").asText(), fingerprintHash(fp), List.of());
        Map<String,Object> verification;var readback=new ArrayList<Map<String,Object>>();
        BUDGET.requireRun(lease.publicationId(),lease.runId());
        try(var client=TRANSPORTS.vectorClient()){
            var adapter=new QdrantPublicationVector(client,fp,LEGACY);
            var ids=PublicationWorkerVerification.chunks(lease).stream().map(c->PublicationWorkerVerification.pointId(lease.publicationId(),lease.runId(),UUID.fromString(c.get("chunkId").toString()))).toList();
            var actual=adapter.read(lease.publicationId(),lease.runId(),ids);var byId=new HashMap<UUID,PublicationWork.Point>();actual.forEach(p->byId.put(p.id(),p));
            var expected=PublicationWorkerVerification.chunks(lease).stream().map(c->{var id=PublicationWorkerVerification.pointId(lease.publicationId(),lease.runId(),UUID.fromString(c.get("chunkId").toString()));check(byId.containsKey(id),"MISSING_NATIVE_POINT");return PublicationWorkerVerification.point(lease,c,byId.get(id).vector());}).toList();
            verification=PublicationWorkerVerification.verify(lease,expected,actual,adapter.countNamespace(lease.publicationId(),lease.runId()));
            for(var point:actual)readback.add(Map.of("pointId",point.id().toString(),"payload",point.payload(),"dimension",point.vector().length,"vectorSha256",PublicationCanonical.hash(PublicationCanonical.JSON.writeValueAsString(point.vector()))));
        }
        check(receiptHash(verification).equals(run.path("receiptHash").asText()), "OFFLINE_RECEIPT_HASH");
        var unrelated = call("GET", "/api/knowledge/revisions/" + state.path("unrelatedDraft").path("revision").path("id").asText(), null, admin, 200);
        check(unrelated.equals(state.path("unrelatedPersistedRevision")), "OFFLINE_UNRELATED_DRAFT_CHANGED");
        check(vectorCanaries().equals(state.path("vectorCanaries")), "OFFLINE_VECTOR_CANARY_CHANGED");
        var events = call("GET", "/api/admin/knowledge/publications/" + publication + "/events", null, admin, 200);
        var result = state.deepCopy();
        ((ObjectNode) result).set("detail", detail);
        ((ObjectNode) result).set("jobDetail", jobDetail);
        ((ObjectNode) result).set("events", events);
        ((ObjectNode) result).set("readbackVerification", PublicationCanonical.JSON.valueToTree(verification));
        ((ObjectNode) result).set("nativeReadback",PublicationCanonical.JSON.valueToTree(readback));
        return result;
    }

    static Map<String,Object> cleanupVerify(JsonNode state)throws Exception {
        check(RECORD.text("stage").equals("CLEANUP"),"CLEANUP_SCOPE_REQUIRED");
        UUID publication=UUID.fromString(state.path("receipt").path("publication").path("id").asText());
        var counts=new TreeMap<String,Long>();
        try(var client=TRANSPORTS.vectorClient()){
            var adapter=TRANSPORTS.vectors(client);
            for(var entry:LiveBudget.object(BUDGET.snapshot().get("runs")).entrySet()){
                var run=LiveBudget.object(entry.getValue());
                if(publication.toString().equals(run.get("publicationId"))){
                    long count=adapter.countNamespace(publication,UUID.fromString(entry.getKey()));
                    check(count==0,"CLEANUP_NATIVE_NAMESPACE_NOT_EMPTY");counts.put(entry.getKey(),count);
                }
            }
        }
        check(!counts.isEmpty()&&vectorCanaries().equals(state.path("vectorCanaries")),"CLEANUP_CANARIES");
        return Map.of("nativeNamespaceCounts",counts,"canariesUnchanged",true,"providerCalls",0);
    }
}
