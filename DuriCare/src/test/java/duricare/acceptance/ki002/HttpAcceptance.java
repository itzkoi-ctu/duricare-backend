package duricare.acceptance.ki002;

import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import static duricare.acceptance.ki002.FixtureSupport.JSON;
import static duricare.acceptance.ki002.FixtureSupport.connection;
import static duricare.acceptance.ki002.FixtureSupport.env;
import static duricare.acceptance.ki002.FixtureSupport.guard;
import static duricare.acceptance.ki002.FixtureSupport.schema;
import static duricare.acceptance.ki002.FixtureSupport.state;
import static duricare.acceptance.ki002.FixtureSupport.write;

/** Operator companion: real HTTP/JWT/transactions/child parser, synthetic data only. */
public final class HttpAcceptance {
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    static final List<Map<String, Object>> CHECKS = new ArrayList<>();
    static JsonNode actors;
    static String base;
    static HttpResponse<String> send(String method, String path, Object body, String actor) throws Exception {
        return sendAt(base, method, path, body, actor);
    }
    static HttpResponse<String> sendAt(String target, String method, String path, Object body, String actor)
            throws Exception {
        var b = HttpRequest.newBuilder(URI.create(target + path)).timeout(Duration.ofSeconds(45));
        if (actor != null) {
            b.header("Authorization", "Bearer " + actors.path(actor).path("token").asString());
        }
        if (body != null) {
            b.header("Content-Type", "application/json");
        }
        return HTTP.send(
                b.method(method,
                        body == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
    static JsonNode expect(String name, HttpResponse<String> r, int status) throws Exception {
        boolean pass = r.statusCode() == status;
        CHECKS.add(Map.of("name", name, "expectedStatus", status, "actualStatus", r.statusCode(), "result",
                pass ? "PASS" : "FAIL"));
        if (!pass) {
            throw new IllegalStateException(name + ": HTTP " + r.statusCode() + " expected " + status + " code="
                    + JSON.readTree(r.body()).path("code").asString());
        }
        return JSON.readTree(r.body().isBlank() ? "null" : r.body());
    }
    static void check(String name, boolean condition) {
        CHECKS.add(Map.of("name", name, "result", condition ? "PASS" : "FAIL"));
        if (!condition) {
            throw new IllegalStateException(name);
        }
    }
    static HttpResponse<String> upload(String actor, String name, String mime, byte[] bytes) throws Exception {
        String boundary = "KI002-" + UUID.randomUUID();
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        var request = HttpRequest.newBuilder(URI.create(base + "/api/knowledge/imports"))
                .timeout(Duration.ofSeconds(45)).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Authorization", "Bearer " + actors.path(actor).path("token").asString())
                .POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(head),
                        HttpRequest.BodyPublishers.ofByteArray(bytes), HttpRequest.BodyPublishers.ofByteArray(tail)))
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }
    static ObjectNode confirming(JsonNode p) {
        var q = JSON.createObjectNode();
        q.put("requestId", UUID.randomUUID().toString());
        q.put("version", p.path("version").asLong());
        q.put("reviewConfirmed", true);
        var m = q.putObject("metadata");
        for (String k : List.of("title", "authors", "publisher", "sourceType", "year", "edition", "sourceUrl",
                "evidenceReference", "provenanceNotes", "proposedTier", "proposedTierRationale")) {
            m.putNull(k);
        }
        m.put("title", "TEST KI002 synthetic draft");
        m.put("sourceType", "OTHER");
        m.put("proposedTier", "UNKNOWN");
        var proposal = p.path("proposals").get(0);
        String key = UUID.randomUUID().toString();
        var c = q.putArray("chunks").addObject();
        c.put("clientChunkKey", key);
        c.put("title", "TEST KI002");
        c.put("topic", "GENERAL");
        c.putNull("stage");
        c.put("content", proposal.path("content").asString());
        c.put("originalExcerpt", proposal.path("content").asString());
        c.put("locator", proposal.path("locator").asString());
        c.putNull("applicabilityNotes");
        c.putNull("measurementNotes");
        var b = q.putArray("bindings").addObject();
        b.put("clientChunkKey", key);
        b.set("selectedSpans", proposal.path("selectedSpans").deepCopy());
        b.put("locatorStatus", "EXACT_SPAN");
        return q;
    }
    static String session(JsonNode p) {
        return "/api/knowledge/imports/" + p.path("id").asString();
    }
    static ObjectNode saveBody(JsonNode revision) {
        var b = JSON.createObjectNode();
        b.put("version", revision.path("version").asLong());
        b.set("metadata", revision.path("metadata").deepCopy());
        var list = b.putArray("chunks");
        for (var c : revision.path("chunks")) {
            var x = list.addObject();
            for (String k : List.of("chunkId", "title", "topic", "stage", "content", "originalExcerpt", "locator",
                    "applicabilityNotes", "measurementNotes")) {
                x.set(k, c.path(k));
            }
        }
        return b;
    }
    public static void main(String[] args) throws Exception {
        guard();
        if (args.length != 1) {
            throw new IllegalArgumentException("off|on|restart|rollback|after-rollback");
        }
        actors = JSON.readTree(Files.readAllBytes(state().resolve("identities-private.json")));
        base = "http://127.0.0.1:" + env("KI002_PORT");
        try {
            switch (args[0]) {
                case "off" -> off();
                case "on" -> on();
                case "restart" -> restart();
                case "rollback" -> rollback();
                case "after-rollback" -> afterRollback();
                default -> throw new IllegalArgumentException("Unknown fixture phase");
            }
        } finally {
            write("http-" + args[0],
                    Map.of("checks", CHECKS, "scope", "MODULE_JAR_REAL_HTTP_SYNTHETIC_LOCAL", "providerCalls", 0));
        }
    }
    static void off() throws Exception {
        var cap = expect("OFF capabilities", send("GET", "/api/knowledge/imports/capabilities", null, "admin"), 200);
        check("OFF explicit false", !cap.path("enabled").asBoolean());
        expect("OFF list unavailable", send("GET", "/api/knowledge/imports", null, "admin"), 503);
        expect("OFF unauthenticated", send("GET", "/api/knowledge/imports/capabilities", null, null), 401);
        expect("OFF OWNER forbidden", send("GET", "/api/knowledge/imports/capabilities", null, "owner"), 403);
        try (var c = connection();
                var s = c.createStatement();
                var r = s.executeQuery("SELECT count(*) FROM " + schema() + ".knowledge_source")) {
            r.next();
            if (r.getLong(1) == 0) {
                var metadata = new LinkedHashMap<String, Object>();
                metadata.put("title", "TEST historical Vietnamese – 2 giờ");
                metadata.put("sourceType", "OTHER");
                metadata.put("proposedTier", "UNKNOWN");
                var chunk = new LinkedHashMap<String, Object>();
                for (String k : List.of("chunkId", "title", "topic", "stage", "content", "originalExcerpt", "locator",
                        "applicabilityNotes", "measurementNotes")) {
                    chunk.put(k, null);
                }
                chunk.put("title", "TEST historical");
                chunk.put("topic", "GENERAL");
                chunk.put("content", "TEST <30% – 2 giờ");
                expect("Pre-expansion manual draft", send("POST", "/api/knowledge/sources",
                        Map.of("metadata", metadata, "chunks", List.of(chunk)), "expert-a"), 201);
            }
        }
    }
    static void on() throws Exception {
        var cap = expect("ON capabilities", send("GET", "/api/knowledge/imports/capabilities", null, "expert-a"), 200);
        check("ON formats four; OCR false",
                cap.path("enabled").asBoolean() && cap.path("formats").size() == 4 && !cap.path("ocr").asBoolean());
        for (String actor : List.of("owner", "disabled")) {
            expect("ON rejected " + actor, send("GET", "/api/knowledge/imports/capabilities", null, actor),
                    actor.equals("disabled") ? 401 : 403);
        }
        expect("ON anonymous", send("GET", "/api/knowledge/imports", null, null), 401);
        for (String actor : List.of("pending", "suspended")) {
            expect("Unverified upload " + actor,
                    upload(actor, "test.txt", "text/plain", "TEST".getBytes(StandardCharsets.UTF_8)), 403);
        }
        JsonNode p = null;
        for (String[] fixture : List.of(new String[]{"test.txt", "text/plain"},
                new String[]{"test.md", "text/markdown"}, new String[]{"test.pdf", "application/pdf"},
                new String[]{"test.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"})) {
            var r = upload("expert-a", fixture[0], fixture[1], Files.readAllBytes(Path.of("/fixtures", fixture[0])));
            p = expect("Real parser " + fixture[0], r, 201);
            check("No store " + fixture[0], r.headers().firstValue("Cache-Control").orElse("").equals("no-store"));
            check("Not truncated " + fixture[0], !p.path("extraction").path("truncated").asBoolean()
                    && !p.path("extraction").path("text").asString().isBlank());
            if (!fixture[0].equals("test.docx")) {
                expect("Cancel " + fixture[0],
                        send("DELETE", session(p) + "?version=" + p.path("version").asLong(), null, "expert-a"), 204);
            }
        }
        expect("Creator preview", send("GET", session(p), null, "expert-a"), 200);
        expect("Other expert preview hidden", send("GET", session(p), null, "expert-b"), 404);
        expect("ADMIN foreign preview hidden", send("GET", session(p), null, "admin"), 404);
        expect("Creator recovery list", send("GET", "/api/knowledge/imports", null, "expert-a"), 200);
        crossReplicaAdmission();
        var q = confirming(p);
        var bad = q.deepCopy();
        bad.withObject("/metadata").putNull("sourceType");
        expect("Reject null classification", send("POST", session(p) + "/confirm", bad, "expert-a"), 400);
        bad = q.deepCopy();
        bad.put("reviewConfirmed", false);
        expect("Require review", send("POST", session(p) + "/confirm", bad, "expert-a"), 400);
        String confirmPath = session(p) + "/confirm";
        final ObjectNode frozen = q;
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> send("POST", confirmPath, frozen, "expert-a"));
            var b = pool.submit(() -> sendAt("http://127.0.0.1:" + env("KI002_PEER_PORT"), "POST", confirmPath, frozen,
                    "expert-a"));
            var ra = a.get(60, TimeUnit.SECONDS);
            var rb = b.get(60, TimeUnit.SECONDS);
            check("Concurrent cross-replica confirm 201/200",
                    new HashSet<>(List.of(ra.statusCode(), rb.statusCode())).equals(Set.of(200, 201)));
            var receipt = JSON.readTree((ra.statusCode() == 201 ? ra : rb).body());
            check("Concurrent single source",
                    JSON.readTree(ra.body()).path("created").equals(JSON.readTree(rb.body()).path("created")));
            write("confirmed", receipt);
            write("confirm-request", q);
            write("confirmed-preview", p);
        } finally {
            pool.shutdownNow();
        }
        var receipt = JSON.readTree(Files.readAllBytes(state().resolve("confirmed.json")));
        String rid = receipt.path("created").path("revision").path("id").asString();
        var view = expect("Imported provenance",
                send("GET", "/api/knowledge/revisions/" + rid + "/import-provenance", null, "expert-a"), 200);
        check("Current exact-span evidence", view.path("status").asString().equals("CURRENT")
                && view.path("snapshot").path("chunks").get(0).path("locatorStatus").asString().equals("EXACT_SPAN"));
        expect("Same event replay", send("POST", confirmPath, q, "expert-a"), 200);
        bad = q.deepCopy();
        bad.withObject("/metadata").put("title", "TEST changed body");
        expect("Frozen id conflict", send("POST", confirmPath, bad, "expert-a"), 409);
        expect("Unsupported HTML",
                upload("expert-a", "test.html", "text/html", "<html>TEST</html>".getBytes(StandardCharsets.UTF_8)),
                415);
        var manual = JSON.createObjectNode();
        manual.set("metadata", q.path("metadata"));
        manual.set("chunks", saveBody(receipt.path("created").path("revision")).path("chunks"));
        for (var chunk : manual.path("chunks")) {
            ((ObjectNode) chunk).putNull("chunkId");
        }
        var created = expect("Manual draft remains available",
                send("POST", "/api/knowledge/sources", manual, "expert-a"), 201);
        var manualView = expect(
                "Manual provenance", send("GET", "/api/knowledge/revisions/"
                        + created.path("revision").path("id").asString() + "/import-provenance", null, "expert-a"),
                200);
        check("Manual origin", manualView.path("origin").asString().equals("MANUAL"));
    }
    static void crossReplicaAdmission() throws Exception {
        check("Admission initially drained", locks() == 0);
        try (var socket = new Socket("127.0.0.1", Integer.parseInt(env("KI002_PORT")))) {
            String boundary = "KI002-held";
            String prefix = "--" + boundary
                    + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"held.txt\"\r\nContent-Type: text/plain\r\n\r\nTEST";
            String headers = "POST /api/knowledge/imports HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer "
                    + actors.path("expert-a").path("token").asString()
                    + "\r\nContent-Type: multipart/form-data; boundary=" + boundary
                    + "\r\nContent-Length: 10000\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write((headers + prefix).getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().flush();
            for (int i = 0; i < 100 && locks() == 0; i++) {
                Thread.sleep(50);
            }
            check("Held multipart owns physical PostgreSQL actor lock", locks() == 1);
            expect("Peer rejects same actor while reception held", sendAt("http://127.0.0.1:" + env("KI002_PEER_PORT"),
                    "POST", "/api/knowledge/imports", Map.of(), "expert-a"), 429);
        }
        for (int i = 0; i < 100 && locks() != 0; i++) {
            Thread.sleep(100);
        }
        check("Disconnect releases cross-replica actor lock", locks() == 0);
    }
    static long locks() throws Exception {
        try (var c = connection();
                var s = c.createStatement();
                var r = s.executeQuery(
                        "SELECT count(*) FROM pg_locks l JOIN pg_stat_activity a ON a.pid=l.pid WHERE l.locktype='advisory' AND l.granted AND a.usename=current_user")) {
            r.next();
            return r.getLong(1);
        }
    }
    static void restart() throws Exception {
        var p = JSON.readTree(Files.readAllBytes(state().resolve("confirmed-preview.json")));
        var q = JSON.readTree(Files.readAllBytes(state().resolve("confirm-request.json")));
        var r = JSON.readTree(Files.readAllBytes(state().resolve("confirmed.json")));
        var replay = expect("Replay after restart", send("POST", session(p) + "/confirm", q, "expert-a"), 200);
        check("Frozen receipt survives restart", replay.path("created").equals(r.path("created")));
        String rid = r.path("created").path("revision").path("id").asString();
        expect("Provenance survives restart",
                send("GET", "/api/knowledge/revisions/" + rid + "/import-provenance", null, "expert-a"), 200);
    }
    static void rollback() throws Exception {
        var r = JSON.readTree(Files.readAllBytes(state().resolve("confirmed.json")));
        String path = "/api/knowledge/revisions/" + r.path("created").path("revision").path("id").asString();
        var current = expect("OFF rollback draft readable", send("GET", path, null, "expert-a"), 200);
        var body = saveBody(current);
        body.withObject("/metadata").put("title", "TEST saved while import OFF");
        expect("OFF rollback manual save", send("PUT", path, body, "expert-a"), 200);
    }
    static void afterRollback() throws Exception {
        var r = JSON.readTree(Files.readAllBytes(state().resolve("confirmed.json")));
        String path = "/api/knowledge/revisions/" + r.path("created").path("revision").path("id").asString();
        var p = expect("Retained provenance after OFF save", send("GET", path + "/import-provenance", null, "expert-a"),
                200);
        check("OFF save marks snapshot stale", p.path("status").asString().equals("STALE_SNAPSHOT"));
        restart();
    }
}
