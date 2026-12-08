package ctu.project.duricare.care.planning.ai.repository;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;

/** Bound SQL only; lifecycle service owns transaction, authorization and lock order. */
public final class CareAiProposalRepository {
    private final CarePlanRepository care;

    public CareAiProposalRepository(CarePlanRepository care) {
        this.care = care;
    }

    public String table(String name) {
        return care.table(name);
    }

    public String adoptionOperation(long actor, UUID proposal) {
        return care.one("SELECT operation_id FROM " + table("ccp_ai_adoption") + " WHERE actor_id=? AND proposal_id=?",
                actor, proposal).map(row -> row.get("operation_id").toString()).orElse(null);
    }

    public boolean installed() {
        return Boolean.TRUE.equals(
                care.jdbc().queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, table("ccp_ai_job")));
    }

    public Map<String, Object> actor(long actor) {
        return care
                .one("SELECT email,role,farm_id,enabled,owner_auth_version FROM " + table("app_user") + " WHERE id=?",
                        actor)
                .orElseThrow(() -> new CareAiFailure(403, "forbidden"));
    }

    public void adopt(long actor, UUID proposal, long farm, long zone, String resultHash, String contextHash, UUID plan,
            UUID operation, String requestHash, Instant now) {
        care.jdbc().update("INSERT INTO " + table("ccp_ai_adoption")
                + "(actor_id,proposal_id,farm_id,zone_id,result_hash,context_hash,draft_plan_id,operation_id,request_hash,adopted_at)"
                + " VALUES(?,?,?,?,?,?,?,?,?,?)", actor, proposal, farm, zone, resultHash, contextHash, plan, operation,
                requestHash, Timestamp.from(now));
    }

    public Optional<Map<String, Object>> find(long actor, UUID id, boolean lock) {
        return care.one("SELECT * FROM " + table("ccp_ai_job") + " WHERE actor_id=? AND proposal_id=?"
                + (lock ? " FOR UPDATE" : ""), actor, id);
    }

    public void reserveAdmission(long actor, LocalDate day, int actorLimit) {
        // Distinct 2-int advisory lock namespaces and exact actor hash; collisions only serialize, never bypass.
        care.jdbc().queryForObject("SELECT pg_advisory_xact_lock(1129333071,?) IS NULL", Boolean.class,
                Math.toIntExact(day.toEpochDay()));
        long global = care.jdbc().queryForObject(
                "SELECT count(*) FROM " + table("ccp_ai_job") + " WHERE admitted_day=?", Long.class, day);
        long own = care.jdbc().queryForObject(
                "SELECT count(*) FROM " + table("ccp_ai_job") + " WHERE admitted_day=? AND actor_id=?", Long.class, day,
                actor);
        long running = care.jdbc().queryForObject(
                "SELECT count(*) FROM " + table("ccp_ai_job")
                        + " WHERE actor_id=? AND state IN('ACCEPTED','CAPTURING','GENERATING','VALIDATING')",
                Long.class, actor);
        if (global >= 50 || own >= actorLimit || running > 0) {
            throw new CareAiFailure(429, "CCPA_BUDGET_EXHAUSTED");
        }
    }

    public void create(long actor, UUID id, long farm, long zone, String hash, String canonical, JsonNode request,
            Instant now) {
        care.jdbc().update("INSERT INTO " + table("ccp_ai_job")
                + "(actor_id,actor_auth_version,proposal_id,farm_id,zone_id,request_hash,canonical_request,request_document,admitted_day,"
                + "state,version,fence_epoch,created_at,updated_at) VALUES(?,(SELECT owner_auth_version FROM "
                + table("app_user") + " WHERE id=?),?,?,?,?,?,?::jsonb,?,'ACCEPTED',1,1,?,?)", actor, actor, id, farm,
                zone, hash, canonical.getBytes(StandardCharsets.UTF_8), request.toString(),
                now.atOffset(ZoneOffset.UTC).toLocalDate(), Timestamp.from(now), Timestamp.from(now));
    }

    public void transition(Map<String, Object> job, String state, Instant now, JsonNode context, JsonNode result,
            String error) {
        int changed = care.jdbc().update("UPDATE " + table("ccp_ai_job")
                + " SET state=?,version=version+1,updated_at=?,"
                + "context_document=coalesce(?::jsonb,context_document),context_hash=coalesce(?,context_hash),"
                + "captured_at=coalesce(captured_at,?),expires_at=coalesce(expires_at,?),"
                + "result_document=coalesce(?::jsonb,result_document),result_hash=coalesce(?,result_hash),safe_error=?"
                + " WHERE actor_id=? AND proposal_id=? AND version=? AND fence_epoch=?", state, Timestamp.from(now),
                context == null ? null : context.toString(), context == null ? null : hash("CCP-AI-CONTEXT-1", context),
                context == null ? null : Timestamp.from(now),
                context == null ? null : Timestamp.from(now.plusSeconds(1800)),
                result == null ? null : result.toString(), result == null ? null : hash("CCP-AI-RESULT-1", result),
                error, job.get("actor_id"), job.get("proposal_id"), job.get("version"), job.get("fence_epoch"));
        if (changed != 1) {
            throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
        }
    }

    public boolean claim(Map<String, Object> hint, Instant now) {
        // Nonblocking global dispatcher fence stored in a unique running lease under one advisory lock.
        care.jdbc().queryForObject("SELECT pg_advisory_xact_lock(1129333072,0) IS NULL", Boolean.class);
        long running = care.jdbc().queryForObject("SELECT count(*) FROM " + table("ccp_ai_job")
                + " WHERE state IN('CAPTURING','GENERATING','VALIDATING')", Long.class);
        if (running != 0) {
            return false;
        }
        return care.jdbc().update("UPDATE " + table("ccp_ai_job")
                + " SET state='CAPTURING',version=version+1,fence_epoch=fence_epoch+1,lease_until=?,updated_at=?"
                + " WHERE actor_id=? AND proposal_id=? AND state='ACCEPTED' AND version=?",
                Timestamp.from(now.plusSeconds(120)), Timestamp.from(now), hint.get("actor_id"),
                hint.get("proposal_id"), hint.get("version")) == 1;
    }

    public List<Map<String, Object>> due() {
        return care.jdbc().queryForList("SELECT actor_id,proposal_id,farm_id,zone_id,version FROM "
                + table("ccp_ai_job") + " WHERE state='ACCEPTED' ORDER BY created_at,proposal_id LIMIT 10");
    }

    public void reserveAttempt(Map<String, Object> job, String kind, Instant now) {
        care.jdbc().update("INSERT INTO " + table("ccp_ai_attempt")
                + "(actor_id,proposal_id,kind,ordinal,fence_epoch,status,reserved_at) VALUES(?,?,?,1,?,'RESERVED',?)",
                job.get("actor_id"), job.get("proposal_id"), kind, job.get("fence_epoch"), Timestamp.from(now));
    }

    public void settleAttempt(Map<String, Object> job, String kind, String status, String model, Long input,
            Long output, Instant now) {
        care.jdbc()
                .update("UPDATE " + table("ccp_ai_attempt")
                        + " SET status=?,returned_model=?,input_tokens=?,output_tokens=?,settled_at=?"
                        + " WHERE actor_id=? AND proposal_id=? AND kind=? AND ordinal=1 AND status='RESERVED'", status,
                        model, input, output, Timestamp.from(now), job.get("actor_id"), job.get("proposal_id"), kind);
    }

    public void cancel(Map<String, Object> job, Instant now) {
        care.jdbc()
                .update("UPDATE " + table("ccp_ai_job")
                        + " SET state='CANCELLED',version=version+1,fence_epoch=fence_epoch+1,updated_at=?"
                        + " WHERE actor_id=? AND proposal_id=? AND version=?", Timestamp.from(now), job.get("actor_id"),
                        job.get("proposal_id"), job.get("version"));
    }

    public void sweep(Instant now) {
        care.jdbc().update("UPDATE " + table("ccp_ai_job")
                + " SET state='UNKNOWN',version=version+1,fence_epoch=fence_epoch+1,updated_at=?,safe_error='CCPA_PROVIDER_UNKNOWN'"
                + " WHERE state IN('CAPTURING','GENERATING','VALIDATING') AND lease_until<?", Timestamp.from(now),
                Timestamp.from(now));
        care.jdbc()
                .update("UPDATE " + table("ccp_ai_job")
                        + " SET state='EXPIRED',version=version+1,fence_epoch=fence_epoch+1,updated_at=?"
                        + " WHERE state='VALIDATED_DRAFT' AND expires_at<?", Timestamp.from(now), Timestamp.from(now));
        care.jdbc()
                .update("UPDATE " + table("ccp_ai_attempt")
                        + " a SET status='UNKNOWN',settled_at=? WHERE status='RESERVED' AND EXISTS(SELECT 1 FROM "
                        + table("ccp_ai_job") + " j WHERE j.actor_id=a.actor_id AND j.proposal_id=a.proposal_id"
                        + " AND j.state IN('UNKNOWN','CANCELLED','EXPIRED'))", Timestamp.from(now));
        care.jdbc().update("UPDATE " + table("ccp_ai_job")
                + " SET canonical_request=null,request_document=null,context_document=null,result_document=null,payload_redacted_at=?,version=version+1,updated_at=?"
                + " WHERE payload_redacted_at IS NULL AND created_at<? AND state NOT IN('ACCEPTED','CAPTURING','GENERATING','VALIDATING')",
                Timestamp.from(now), Timestamp.from(now), Timestamp.from(now.minusSeconds(86400)));
    }

    private static String hash(String domain, JsonNode value) {
        return CareCommandCodec.hash(domain + "\n" + CareCommandCodec.canonical(value));
    }
}
