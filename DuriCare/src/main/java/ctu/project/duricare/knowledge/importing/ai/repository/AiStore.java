package ctu.project.duricare.knowledge.importing.ai.repository;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiJobState.Dispatch;
import ctu.project.duricare.knowledge.importing.ai.dto.AiJobState.Job;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.dto.AiProtocol;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.AiCanonical;
import ctu.project.duricare.knowledge.importing.ai.service.AiPolicy;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.repository.ImportStore;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** JDBC operations inside a caller-owned primary short READ COMMITTED transaction. */
public final class AiStore {
    public record Key(long actor, UUID id, String kind, UUID importId, UUID target, String requestHash,
            JsonNode receipt) {
    }
    public final JdbcTemplate jdbc;
    public final String schema, appSchema;
    private final ImportStore imports;
    public AiStore(JdbcTemplate jdbc, String schema, String appSchema) {
        this.jdbc = jdbc;
        this.schema = AiCatalog.identifier(schema);
        this.appSchema = AiCatalog.identifier(appSchema);
        imports = new ImportStore(jdbc, appSchema);
    }
    public String table(String name) {
        return schema + "." + name;
    }
    public Instant now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", (r, n) -> r.getTimestamp(1).toInstant());
    }
    static JsonNode json(String value) {
        return value == null ? null : AiCanonical.parse(value.getBytes(StandardCharsets.UTF_8), 262144);
    }
    static String encode(Object value) {
        return AiCanonical.canonical(value);
    }
    public ImportStore.Session preview(long actor, UUID id, boolean lock) {
        try {
            return imports.owned(id, actor, lock);
        } catch (ImportFailure e) {
            if (e.status() == 404) {
                return null;
            }
            throw e;
        }
    }
    public static void ready(ImportStore.Session s, Instant now) {
        if (s == null) {
            throw new AiFailure(404, "import_not_found");
        }
        if (!now.isBefore(s.expires()) || s.state().equals("EXPIRED")) {
            throw new AiFailure(410, "import_expired");
        }
        if (!s.state().equals("READY")) {
            throw new AiFailure(409, s.state().equals("CONSUMED") ? "import_consumed" : "import_cancelled");
        }
    }
    /** Also used by background work: lock account before expert profile, then import/gate/job/slot. */
    public boolean actor(long actor, String expectedRole) {
        var users = jdbc.queryForList(
                "SELECT role,enabled,farm_id FROM " + appSchema + ".app_user WHERE id=? FOR SHARE", actor);
        if (users.size() != 1) {
            return false;
        }
        var u = users.get(0);
        String role = (String) u.get("role");
        boolean valid = Boolean.TRUE.equals(u.get("enabled")) && u.get("farm_id") == null
                && Objects.equals(role, expectedRole) && Set.of("ADMIN", "EXPERT").contains(role);
        if ("EXPERT".equals(role)) {
            var profiles = jdbc.queryForList(
                    "SELECT verification_status FROM " + appSchema + ".expert_profile WHERE user_id=? FOR UPDATE",
                    actor);
            valid &= profiles.size() == 1 && "VERIFIED".equals(profiles.get(0).get("verification_status"));
        }
        return valid;
    }
    public Key key(long actor, UUID id, boolean lock) {
        var rows = jdbc.query(
                "SELECT *,encode(request_sha256,'hex') AS request_hash FROM " + table("operation_key")
                        + " WHERE actor_id=? AND operation_id=?" + (lock ? " FOR UPDATE" : ""),
                (r, n) -> new Key(r.getLong("actor_id"), r.getObject("operation_id", UUID.class), r.getString("kind"),
                        r.getObject("import_id", UUID.class), r.getObject("target_operation_id", UUID.class),
                        r.getString("request_hash"), json(r.getString("minimal_receipt"))),
                actor, id);
        return rows.isEmpty() ? null : rows.get(0);
    }
    public Job job(long actor, UUID id, boolean lock) {
        var rows = jdbc.query(
                "SELECT *,encode(extraction_hash,'hex') AS eh,encode(block_map_hash,'hex') AS mh,encode(selection_hash,'hex') AS sh,encode(result_hash,'hex') AS rh FROM "
                        + table("job") + " WHERE actor_id=? AND operation_id=?" + (lock ? " FOR UPDATE" : ""),
                (r, n) -> new Job(r.getLong("actor_id"), r.getObject("operation_id", UUID.class),
                        r.getObject("import_id", UUID.class), r.getString("state"), r.getLong("version"),
                        r.getTimestamp("accepted_at").toInstant(), r.getTimestamp("updated_at").toInstant(),
                        r.getTimestamp("deadline_at").toInstant(), r.getTimestamp("content_expires_at").toInstant(),
                        r.getInt("attempts"), r.getString("eh"), r.getString("mh"), r.getString("sh"),
                        r.getString("rh"), r.getString("safe_reason"), json(r.getString("binding")),
                        json(r.getString("summary"))),
                actor, id);
        return rows.isEmpty() ? null : rows.get(0);
    }
    private void gate(long actor) {
        jdbc.update("INSERT INTO " + table("actor_gate") + "(actor_id) VALUES(?) ON CONFLICT DO NOTHING", actor);
        jdbc.queryForMap(
                "SELECT actor_id,active_operation FROM " + table("actor_gate") + " WHERE actor_id=? FOR UPDATE", actor);
    }
    private Map<String, Object> slot() {
        return jdbc.queryForMap("SELECT * FROM " + table("provider_slot") + " WHERE id=1 FOR UPDATE");
    }
    private void budget(String scope, String key) {
        jdbc.update("INSERT INTO " + table("budget")
                + "(scope,scope_key,jobs,reserved_usd) VALUES(?,?,0,0) ON CONFLICT DO NOTHING", scope, key);
        jdbc.queryForMap(
                "SELECT jobs,reserved_usd FROM " + table("budget") + " WHERE scope=? AND scope_key=? FOR UPDATE", scope,
                key);
    }
    private long count(String scope, String key) {
        Long n = jdbc.queryForObject("SELECT jobs FROM " + table("budget") + " WHERE scope=? AND scope_key=?",
                Long.class, scope, key);
        return n == null ? 0 : n;
    }
    public long remaining(String scope, String key, int cap) {
        return Math.max(0,
                cap - jdbc.queryForObject(
                        "SELECT coalesce((SELECT jobs FROM " + table("budget") + " WHERE scope=? AND scope_key=?),0)",
                        Long.class, scope, key));
    }
    public static String day(Instant now) {
        return now.atOffset(ZoneOffset.UTC).toLocalDate().toString();
    }
    public static String requestHash(long actor, AiProtocol.Create request, String policy) {
        return AiCanonical.hash("CREATE_REQUEST",
                Map.of("actorId", Long.toString(actor), "request", request, "policyHash", policy));
    }
    /** Immutable actor-key identity is safe to read before any new budget/gate reservation. */
    public boolean replay(long actor, UUID importId, AiProtocol.Create request) {
        Key existing = key(actor, request.operationId(), false);
        if (existing == null) {
            return false;
        }
        String policy = existing.receipt().path("policyHash").asString();
        if (!existing.kind().equals("CREATE") || !existing.importId().equals(importId)
                || !existing.requestHash().equals(requestHash(actor, request, policy))) {
            throw new AiFailure(409, "idempotency_conflict");
        }
        return true;
    }
    public boolean admit(long actor, String role, ImportStore.Session preview, AiProtocol.Create request,
            AiBlocks.Selected selected, String envelope) {
        if (replay(actor, preview.id(), request)) {
            return true;
        }
        Instant now = now(),
                deadline = now.plusSeconds(300).isBefore(preview.expires()) ? now.plusSeconds(300) : preview.expires();
        if (Duration.between(now, deadline).getSeconds() < 65) {
            throw new AiFailure(409, "preview_near_expiry");
        }
        String day = day(now), actorDay = actor + ":" + day, previewKey = actor + ":" + preview.id();
        budget("FEATURE_DAY", day);
        budget("ACTOR_DAY", actorDay);
        budget("PREVIEW", previewKey);
        gate(actor);
        if (replay(actor, preview.id(), request)) {
            return true;
        }
        UUID active = jdbc.queryForObject("SELECT active_operation FROM " + table("actor_gate") + " WHERE actor_id=?",
                UUID.class, actor);
        if (active != null) {
            throw new AiFailure(429, "actor_busy");
        }
        var slot = slot();
        if (Boolean.TRUE.equals(slot.get("quarantined"))) {
            throw new AiFailure(503, "ai_recovery_required");
        }
        if (jdbc.queryForObject("SELECT count(*) FROM " + table("job") + " WHERE state IN('QUEUED','RETRY_WAIT')",
                Long.class) >= 10) {
            throw new AiFailure(429, "queue_full");
        }
        if (count("FEATURE_DAY", day) >= 20 || count("ACTOR_DAY", actorDay) >= 6 || count("PREVIEW", previewKey) >= 3) {
            throw new AiFailure(429, "job_limit");
        }
        for (var pair : List.of(Map.entry("FEATURE_DAY", day), Map.entry("ACTOR_DAY", actorDay),
                Map.entry("PREVIEW", previewKey))) {
            jdbc.update(
                    "UPDATE " + table("budget")
                            + " SET jobs=jobs+1,reserved_usd=reserved_usd+0.075000 WHERE scope=? AND scope_key=?",
                    pair.getKey(), pair.getValue());
        }
        String hash = requestHash(actor, request, AiPolicy.POLICY_HASH);
        jdbc.update("INSERT INTO " + table("operation_key")
                + "(actor_id,operation_id,kind,import_id,request_sha256,minimal_receipt) VALUES(?,?,'CREATE',?,decode(?,'hex'),?::jsonb)",
                actor, request.operationId(), preview.id(), hash, encode(Map.of("policyHash", AiPolicy.POLICY_HASH)));
        var binding = Map.of("role", role, "request", request, "model", AiPolicy.MODEL, "policyHash",
                AiPolicy.POLICY_HASH, "admissionHash", AiCanonical.hash("ADMISSION", Map.of("actorId",
                        Long.toString(actor), "role", role, "requestHash", hash, "policyHash", AiPolicy.POLICY_HASH)));
        jdbc.update("INSERT INTO " + table("job")
                + "(actor_id,operation_id,import_id,state,extraction_hash,block_map_hash,selection_hash,binding,accepted_at,deadline_at,content_expires_at,updated_at,reserved_usd,summary) VALUES(?,?,?,'QUEUED',decode(?,'hex'),decode(?,'hex'),decode(?,'hex'),?::jsonb,?,?,?,?,0.075000,'{}')",
                actor, request.operationId(), preview.id(), selected.map().extractionIdentityHash(),
                selected.map().blockMapHash(), selected.selectionHash(), encode(binding), Timestamp.from(now),
                Timestamp.from(deadline), Timestamp.from(preview.expires()), Timestamp.from(now));
        jdbc.update(
                "INSERT INTO " + table("content")
                        + "(actor_id,operation_id,selected_input,expires_at) VALUES(?,?,?::jsonb,?)",
                actor, request.operationId(), envelope, Timestamp.from(preview.expires()));
        jdbc.update("UPDATE " + table("actor_gate") + " SET active_operation=? WHERE actor_id=?", request.operationId(),
                actor);
        return false;
    }
    public JsonNode result(Job j) {
        var rows = jdbc.query("SELECT validated_result::text FROM " + table("content")
                + " WHERE actor_id=? AND operation_id=? AND scrubbed_at IS NULL AND expires_at>clock_timestamp()",
                (r, n) -> json(r.getString(1)), j.actor(), j.id());
        return rows.isEmpty() ? null : rows.get(0);
    }
    public List<Map<String, Object>> due() {
        return jdbc.queryForList("SELECT actor_id,operation_id FROM " + table("job")
                + " WHERE state IN('QUEUED','RETRY_WAIT') AND (summary->>'retryAt' IS NULL OR (summary->>'retryAt')::timestamptz<=clock_timestamp()) ORDER BY accepted_at,actor_id,operation_id LIMIT 10");
    }
    private record Locked(Job job, ImportStore.Session preview, boolean actorValid, Map<String, Object> slot) {
    }
    private Locked locked(long actor, UUID id) {
        Job hint = job(actor, id, false);
        if (hint == null) {
            return null;
        }
        boolean allowed = actor(actor, hint.binding().path("role").asString());
        var preview = preview(actor, hint.importId(), true);
        gate(actor);
        key(actor, id, true);
        Job current = job(actor, id, true);
        if (current == null) {
            return null;
        }
        return new Locked(current, preview, allowed, slot());
    }
    private static String invalid(Locked l, Instant now) {
        if (!l.actorValid()) {
            return "actor_changed";
        }
        if (l.preview() == null || !l.preview().state().equals("READY") || !now.isBefore(l.preview().expires())) {
            return "import_expired";
        }
        return null;
    }
    private void update(Job j, String state, String reason, JsonNode summary, String hash, boolean incrementAttempt) {
        jdbc.update("UPDATE " + table("job")
                + " SET state=?,safe_reason=?,summary=?::jsonb,result_hash=coalesce(decode(?,'hex'),result_hash),version=version+1,updated_at=clock_timestamp(),attempts=attempts+? WHERE actor_id=? AND operation_id=? AND version=?",
                state, reason, encode(summary), hash, incrementAttempt ? 1 : 0, j.actor(), j.id(), j.version());
    }
    private void release(Job j, boolean actorGate) {
        jdbc.update("UPDATE " + table("provider_slot")
                + " SET actor_id=NULL,operation_id=NULL,quarantined=false WHERE id=1 AND actor_id=? AND operation_id=?",
                j.actor(), j.id());
        if (actorGate) {
            jdbc.update("UPDATE " + table("actor_gate")
                    + " SET active_operation=NULL WHERE actor_id=? AND active_operation=?", j.actor(), j.id());
        }
    }
    private void scrub(Job j) {
        jdbc.update("UPDATE " + table("content")
                + " SET selected_input=NULL,validated_result=NULL,scrubbed_at=coalesce(scrubbed_at,clock_timestamp()) WHERE actor_id=? AND operation_id=?",
                j.actor(), j.id());
    }
    public Dispatch claim(long actor, UUID id) {
        Locked l = locked(actor, id);
        if (l == null) {
            return null;
        }
        Job j = l.job();
        if (!Set.of("QUEUED", "RETRY_WAIT").contains(j.state())) {
            return null;
        }
        if (!AiPolicy.POLICY_HASH.equals(j.binding().path("policyHash").asString())) {
            update(j, "STALE", "stale_selection", j.summary(), null, false);
            scrub(j);
            release(j, true);
            return null;
        }
        Instant now = now();
        String invalid = invalid(l, now);
        if (invalid != null || Duration.between(now, j.deadline()).getSeconds() < 65 || j.attempts() >= 3) {
            update(j, invalid == null ? "FAILED" : "EXPIRED", invalid == null ? "job_deadline" : invalid, j.summary(),
                    null, false);
            scrub(j);
            release(j, true);
            return null;
        }
        if (l.slot().get("actor_id") != null) {
            return null;
        }
        String input = jdbc.queryForObject("SELECT selected_input::text FROM " + table("content")
                + " WHERE actor_id=? AND operation_id=? AND scrubbed_at IS NULL", String.class, actor, id);
        if (input == null) {
            update(j, "STALE", "stale_selection", j.summary(), null, false);
            release(j, true);
            return null;
        }
        boolean repair = j.summary() != null && j.summary().path("repairUsed").asBoolean(false);
        try {
            AiPolicy.messages(input, repair);
        } catch (AiFailure invalidSize) {
            update(j, "FAILED", "selection_too_large", j.summary(), null, false);
            scrub(j);
            release(j, true);
            return null;
        }
        long epoch = ((Number) l.slot().get("epoch")).longValue() + 1;
        jdbc.update("UPDATE " + table("provider_slot")
                + " SET actor_id=?,operation_id=?,epoch=?,quarantined=false WHERE id=1", actor, id, epoch);
        jdbc.update("INSERT INTO " + table("attempt")
                + "(actor_id,operation_id,ordinal,epoch,state,reserved_at) VALUES(?,?,?,?,'RESERVED',clock_timestamp())",
                actor, id, j.attempts() + 1, epoch);
        update(j, "RUNNING", null, j.summary(), null, true);
        return new Dispatch(job(actor, id, false), epoch, j.attempts() + 1, input, repair);
    }
    public AiOutput.Result reconstruct(Dispatch d, AiProvider.Reply reply) {
        var p = preview(d.job().actor(), d.job().importId(), false);
        ready(p, now());
        var map = AiBlocks.build(p.preview().extraction(), p.expires());
        if (!map.blockMapHash().equals(d.job().mapHash())) {
            throw new AiFailure(409, "stale_selection");
        }
        var request = AiProtocol.create(AiCanonical.bytes(d.job().binding().get("request")));
        var selected = AiBlocks.select(map, request.selection());
        if (!selected.selectionHash().equals(d.job().selectionHash())) {
            throw new AiFailure(409, "stale_selection");
        }
        return AiOutput.validate(reply.content() == null ? null : reply.content().getBytes(StandardCharsets.UTF_8),
                reply.finish(), p.preview().extraction(), selected);
    }
    public void finish(Dispatch d, AiProvider.Reply reply, AiOutput.Result result) {
        Locked l = locked(d.job().actor(), d.job().id());
        if (l == null) {
            return;
        }
        Job j = l.job();
        if (!Objects.equals(l.slot().get("actor_id"), j.actor())
                || !Objects.equals(l.slot().get("operation_id"), j.id())
                || ((Number) l.slot().get("epoch")).longValue() != d.epoch()) {
            return;
        }
        if (!Set.of("RUNNING", "CANCEL_REQUESTED", "OUTCOME_UNKNOWN").contains(j.state())) {
            return;
        }
        Instant now = now();
        String invalid = invalid(l, now);
        boolean cancelled = j.state().equals("CANCEL_REQUESTED");
        var summary = ImportJson.JSON.createObjectNode();
        if (j.summary() != null) {
            summary.setAll((ObjectNode) j.summary());
        }
        if (reply.returnedModel() != null && !reply.returnedModel().isBlank()
                && reply.returnedModel().length() <= 200) {
            summary.put("returnedModel", reply.returnedModel());
        } else {
            summary.putNull("returnedModel");
        }
        if (reply.inputTokens() != null && reply.inputTokens() >= 0) {
            summary.put("inputTokens", summary.path("inputTokens").asLong(0) + reply.inputTokens());
        }
        if (reply.outputTokens() != null && reply.outputTokens() >= 0) {
            summary.put("outputTokens", summary.path("outputTokens").asLong(0) + reply.outputTokens());
        }
        if (reply.inputTokens() == null || reply.outputTokens() == null) {
            summary.put("usageIncomplete", true);
        }
        boolean unknown = reply.disposition().equals("UNKNOWN");
        jdbc.update("UPDATE " + table("attempt")
                + " SET state=?,completed_at=clock_timestamp(),usage=?::jsonb WHERE actor_id=? AND operation_id=? AND ordinal=? AND epoch=?",
                unknown ? "UNKNOWN" : reply.disposition().equals("RETRY") ? "REJECTED" : "COMPLETED", encode(summary),
                j.actor(), j.id(), d.ordinal(), d.epoch());
        if (unknown) {
            update(j, cancelled ? "CANCEL_REQUESTED" : "OUTCOME_UNKNOWN",
                    invalid == null ? "provider_outcome_unknown" : invalid, summary, null, false);
            jdbc.update("UPDATE " + table("provider_slot") + " SET quarantined=true WHERE id=1", new Object[0]);
            if (cancelled || invalid != null) {
                scrub(j);
            }
            return;
        }
        if (cancelled || invalid != null || !now.isBefore(j.deadline())) {
            update(j, cancelled ? "CANCELLED_AFTER_DISPATCH" : "STALE",
                    invalid == null ? (cancelled ? "cancelled" : "job_deadline") : invalid, summary, null, false);
            scrub(j);
            release(j, true);
            return;
        }
        if (result != null) {
            String hash = AiPolicy.resultHash(result, summary.path("returnedModel").asString(null));
            jdbc.update("UPDATE " + table("content")
                    + " SET validated_result=?::jsonb WHERE actor_id=? AND operation_id=? AND scrubbed_at IS NULL",
                    encode(result), j.actor(), j.id());
            update(j, result.suggestions().isEmpty() ? "NO_SUGGESTIONS" : "SUCCEEDED", null, summary, hash, false);
            release(j, true);
            return;
        }
        boolean repairUsed = summary.path("repairUsed").asBoolean(false),
                repair = reply.disposition().equals("INVALID") && !repairUsed;
        int delay = Math.max(j.attempts() == 1 ? 5 : 10, reply.retryAfterSeconds());
        if (((reply.disposition().equals("RETRY") && !d.repair()) || repair) && j.attempts() < 3
                && Duration.between(now, j.deadline()).getSeconds() >= 65 + delay) {
            if (repair) {
                summary.put("repairUsed", true);
            }
            summary.put("retryAt", now.plusSeconds(delay).toString());
            update(j, "RETRY_WAIT", repair ? "invalid_output" : "provider_rate_limited", summary, null, false);
            release(j, false);
        } else {
            update(j, "FAILED", reply.disposition().equals("FATAL") ? "ai_provider_unavailable" : "invalid_output",
                    summary, null, false);
            scrub(j);
            release(j, true);
        }
    }
    public boolean cancel(long actor, UUID importId, UUID target, AiProtocol.Cancel request) {
        Locked l = locked(actor, target);
        if (l == null || !l.job().importId().equals(importId)) {
            throw new AiFailure(404, "job_not_found");
        }
        Job j = l.job();
        String digest = AiCanonical.hash("CREATE_REQUEST", Map.of("actorId", Long.toString(actor), "importId",
                importId.toString(), "target", target.toString(), "cancel", request));
        Key existing = key(actor, request.cancelOperationId(), true);
        if (existing != null) {
            if (!existing.kind().equals("CANCEL") || !existing.requestHash().equals(digest)) {
                throw new AiFailure(409, "idempotency_conflict");
            }
            return true;
        }
        if (j.version() != request.expectedJobVersion()) {
            throw new AiFailure(409, "stale_version");
        }
        jdbc.update("INSERT INTO " + table("operation_key")
                + "(actor_id,operation_id,kind,import_id,target_operation_id,request_sha256,minimal_receipt) VALUES(?,?,'CANCEL',?,?,decode(?,'hex'),?::jsonb)",
                actor, request.cancelOperationId(), importId, target, digest,
                encode(Map.of("attemptsUsed", j.attempts(), "wasState", j.state())));
        if (Set.of("QUEUED", "RETRY_WAIT").contains(j.state())) {
            update(j, j.attempts() == 0 ? "CANCELLED_BEFORE_DISPATCH" : "CANCELLED_AFTER_DISPATCH", "cancelled",
                    j.summary(), null, false);
            release(j, true);
        } else if (Set.of("RUNNING", "OUTCOME_UNKNOWN").contains(j.state())) {
            update(j, "CANCEL_REQUESTED", "cancelled", j.summary(), null, false);
        }
        scrub(j);
        return false;
    }
    public List<Map<String, Object>> sweepCandidates() {
        return jdbc.queryForList("SELECT j.actor_id,j.operation_id FROM " + table("job") + " j LEFT JOIN "
                + table("content") + " c USING(actor_id,operation_id) " + "LEFT JOIN " + appSchema
                + ".knowledge_import_session s ON s.id=j.import_id AND s.owner_user_id=j.actor_id " + "LEFT JOIN "
                + appSchema + ".app_user u ON u.id=j.actor_id LEFT JOIN " + appSchema
                + ".expert_profile e ON e.user_id=u.id "
                + "WHERE (c.scrubbed_at IS NULL AND (s.id IS NULL OR s.state<>'READY' OR s.expires_at<=clock_timestamp() OR c.expires_at<=clock_timestamp() "
                + "OR u.id IS NULL OR NOT u.enabled OR u.role<>j.binding->>'role' OR (u.role='EXPERT' AND e.verification_status IS DISTINCT FROM 'VERIFIED'))) "
                + "OR j.state IN('RUNNING','CANCEL_REQUESTED') OR (j.updated_at<clock_timestamp()-interval '30 days' AND j.state NOT IN('QUEUED','RETRY_WAIT','OUTCOME_UNKNOWN')) ORDER BY j.accepted_at LIMIT 100");
    }
    public void disableQueued(long actor, UUID id) {
        Locked l = locked(actor, id);
        if (l != null && Set.of("QUEUED", "RETRY_WAIT").contains(l.job().state())) {
            update(l.job(), "FAILED", "ai_disabled", l.job().summary(), null, false);
            scrub(l.job());
            release(l.job(), true);
        }
    }
    public void sweepOne(long actor, UUID id) {
        Locked l = locked(actor, id);
        if (l == null) {
            return;
        }
        Job j = l.job();
        Instant now = now();
        String invalid = invalid(l, now);
        if (invalid != null) {
            scrub(j);
            if (Set.of("QUEUED", "RETRY_WAIT").contains(j.state())) {
                update(j, "EXPIRED", invalid, j.summary(), null, false);
                release(j, true);
            }
        }
        if (Set.of("RUNNING", "CANCEL_REQUESTED").contains(j.state())) {
            Boolean overdue = jdbc.queryForObject("SELECT EXISTS(SELECT FROM " + table("attempt")
                    + " WHERE actor_id=? AND operation_id=? AND ordinal=? AND state IN('RESERVED','DISPATCHED') AND reserved_at<clock_timestamp()-interval '65 seconds')",
                    Boolean.class, actor, id, j.attempts());
            if (Boolean.TRUE.equals(overdue)) {
                jdbc.update(
                        "UPDATE " + table("attempt")
                                + " SET state='UNKNOWN' WHERE actor_id=? AND operation_id=? AND ordinal=?",
                        actor, id, j.attempts());
                update(j, j.state().equals("CANCEL_REQUESTED") ? j.state() : "OUTCOME_UNKNOWN",
                        "provider_outcome_unknown", j.summary(), null, false);
                jdbc.update("UPDATE " + table("provider_slot")
                        + " SET quarantined=true WHERE id=1 AND actor_id=? AND operation_id=?", actor, id);
            }
        }
        if (j.updated().isBefore(now.minus(Duration.ofDays(30))) && !Set
                .of("QUEUED", "RUNNING", "RETRY_WAIT", "OUTCOME_UNKNOWN", "CANCEL_REQUESTED").contains(j.state())) {
            var key = key(actor, id, true);
            var minimal = ImportJson.JSON.createObjectNode();
            minimal.put("compacted", true);
            minimal.put("state", j.state());
            minimal.put("version", j.version());
            minimal.put("acceptedAt", j.accepted().toString());
            minimal.put("updatedAt", j.updated().toString());
            minimal.put("attemptsUsed", j.attempts());
            if (j.resultHash() != null) {
                minimal.put("resultHash", j.resultHash());
            }
            minimal.put("policyHash", key.receipt().path("policyHash").asString());
            jdbc.update(
                    "UPDATE " + table("operation_key")
                            + " SET minimal_receipt=?::jsonb WHERE actor_id=? AND operation_id=?",
                    encode(minimal), actor, id);
            jdbc.update("DELETE FROM " + table("content") + " WHERE actor_id=? AND operation_id=?", actor, id);
            jdbc.update("DELETE FROM " + table("attempt") + " WHERE actor_id=? AND operation_id=?", actor, id);
            jdbc.update("DELETE FROM " + table("job") + " WHERE actor_id=? AND operation_id=?", actor, id);
        }
    }
}
