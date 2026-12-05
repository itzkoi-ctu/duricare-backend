package ctu.project.duricare.knowledge.importing.ai.service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.config.AiReadiness;
import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiJobState;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.dto.AiProtocol;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.port.AiJobLifecycle;
import ctu.project.duricare.knowledge.importing.ai.repository.AiStore;
import ctu.project.duricare.knowledge.importing.repository.ImportStore;

/** HTTP authority and short primary transactions, separate from provider execution. */
public final class AiSuggestionService implements IAiSuggestionService, AiJobLifecycle {
    public record Created(boolean replayed, Map<String, Object> value) {
    }
    private final ImportGovernanceAccess access;
    private final AiStore store;
    private final AiReadiness readiness;
    private final TransactionTemplate tx;
    private volatile BiConsumer<Long, UUID> cancelTransport = (actor, id) -> {
    };
    public AiSuggestionService(ImportGovernanceAccess access, AiStore store, AiReadiness readiness,
            TransactionTemplate template) {
        this.access = access;
        this.store = store;
        this.readiness = readiness;
        this.tx = new TransactionTemplate(template.getTransactionManager());
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(3);
    }
    public void cancellation(BiConsumer<Long, UUID> action) {
        cancelTransport = action;
    }
    <T> T transaction(Supplier<T> action) {
        try {
            return tx.execute(status -> {
                readiness.transaction();
                store.jdbc.execute("SET LOCAL lock_timeout='1s'");
                store.jdbc.execute("SET LOCAL statement_timeout='2s'");
                return action.get();
            });
        } catch (AiFailure | ForbiddenException e) {
            throw e;
        } catch (DataAccessException | TransactionException unavailable) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    /** Ownership precedes feature/config/schema/provider disclosure. No request body read yet. */
    private <T> T scoped(UUID id, boolean dispatch, boolean lock,
            BiFunction<ImportGovernanceAccess.Actor, ImportStore.Session, T> action) {
        // This outer primary transaction is also used by the existing actor/profile/import locks.
        try {
            return tx.execute(status -> {
                store.jdbc.execute("SET LOCAL lock_timeout='1s'");
                store.jdbc.execute("SET LOCAL statement_timeout='2s'");
                var actor = access.actor(true);
                var preview = store.preview(actor.id(), id, lock);
                if (preview == null) {
                    throw new AiFailure(404, "import_not_found");
                }
                readiness.require(dispatch);
                readiness.transaction();
                store.jdbc.execute("SET LOCAL lock_timeout='1s'");
                store.jdbc.execute("SET LOCAL statement_timeout='2s'");
                if (!store.actor(actor.id(), actor.role().name())) {
                    throw new ForbiddenException();
                }
                return action.apply(actor, preview);
            });
        } catch (AiFailure | ForbiddenException e) {
            throw e;
        } catch (DataAccessException | TransactionException unavailable) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    public static Map<String, Object> obj(Object... fields) {
        var out = new LinkedHashMap<String, Object>();
        for (int i = 0; i < fields.length; i += 2) {
            out.put((String) fields[i], fields[i + 1]);
        }
        return out;
    }
    @Override
    public Map<String, Object> capabilities(UUID id) {
        return scoped(id, true, false, (actor, p) -> {
            Instant now = store.now();
            AiStore.ready(p, now);
            return obj("contractVersion", "KIA-1", "enabled", true, "provider", "DEEPSEEK", "model", AiPolicy.MODEL,
                    "promptVersion", "KIA-PROMPT-1", "outputSchemaVersion", "KIA-OUTPUT-1", "blockMapVersion",
                    "KIA-BLOCK-1", "budgetPolicyVersion", "KIA-BUDGET-1", "externalProcessing", true, "manualAvailable",
                    true, "limits",
                    obj("selectionUtf16", 16000, "selectionBlocks", 320, "messageUtf8", 32768, "maxSuggestions", 20,
                            "maxAttempts", 3, "outputTokens", 4096, "jobWallSeconds", 300, "remainingPreviewJobs",
                            store.remaining("PREVIEW", actor.id() + ":" + id, 3), "remainingActorDayJobs",
                            store.remaining("ACTOR_DAY", actor.id() + ":" + AiStore.day(now), 6)),
                    "sessionExpiresAt", p.expires(), "observedAt", now, "readiness", "READY");
        });
    }
    @Override
    public AiBlocks.SourceMap sourceMap(UUID id) {
        return scoped(id, true, false, (actor, p) -> {
            AiStore.ready(p, store.now());
            return AiBlocks.build(p.preview().extraction(), p.expires());
        });
    }
    @Override
    public Created create(UUID id, Supplier<AiProtocol.Create> supplied) {
        record Identity(UUID id, boolean replay) {
        }
        scoped(id, true, false, (actor, p) -> null);
        // Read/validate the bounded HTTP body with NO JDBC resource or row lock held.
        // Recheck every authority/source pin in the subsequent admission transaction.
        var request = supplied.get();
        Identity result = scoped(id, true, true, (actor, p) -> {
            // Exact accepted-key replay uses its original policy pins, not new-admission limits.
            if (store.replay(actor.id(), id, request)) {
                return new Identity(request.operationId(), true);
            }
            AiStore.ready(p, store.now());
            if (request.importVersion() != p.version()) {
                throw new AiFailure(409, "stale_version");
            }
            var map = AiBlocks.build(p.preview().extraction(), p.expires());
            var selected = AiBlocks.select(map, request.selection());
            if (!map.extractionIdentityHash().equals(request.extractionIdentityHash())
                    || !map.blockMapHash().equals(request.blockMapHash())
                    || !selected.selectionHash().equals(request.selectionHash())) {
                throw new AiFailure(409, "stale_selection");
            }
            String envelope = AiPolicy.envelope(p.preview().extraction(), selected);
            return new Identity(request.operationId(),
                    store.admit(actor.id(), actor.role().name(), p, request, selected, envelope));
        });
        return new Created(result.replay(), get(id, result.id()));
    }
    @Override
    public Map<String, Object> get(UUID importId, UUID id) {
        try {
            return tx.execute(status -> {
                store.jdbc.execute("SET LOCAL lock_timeout='1s'");
                store.jdbc.execute("SET LOCAL statement_timeout='2s'");
                var actor = access.actor(true);
                var p = store.preview(actor.id(), importId, false);
                if (p == null && !readiness.healthy()) {
                    throw new AiFailure(404, "import_not_found");
                }
                readiness.require(false);
                readiness.transaction();
                var key = store.key(actor.id(), id, false);
                if (!store.actor(actor.id(), actor.role().name())) {
                    throw new ForbiddenException();
                }
                if (key == null || !key.kind().equals("CREATE") || !key.importId().equals(importId)) {
                    throw new AiFailure(404, "job_not_found");
                }
                if (p == null) {
                    return obj("operationId", id, "importId", importId, "contentAvailable", false, "applyEligible",
                            false, "receipt", key.receipt());
                }
                var job = store.job(actor.id(), id, false);
                if (job == null) {
                    return obj("operationId", id, "importId", importId, "contentAvailable", false, "applyEligible",
                            false, "receipt", key.receipt());
                }
                if (!actor.role().name().equals(job.binding().path("role").asString())) {
                    throw new AiFailure(409, "actor_changed");
                }
                return view(job, p);
            });
        } catch (AiFailure | ForbiddenException e) {
            throw e;
        } catch (DataAccessException | TransactionException unavailable) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    private Map<String, Object> view(AiJobState.Job j, ImportStore.Session p) {
        Instant now = store.now();
        String reason = j.reason();
        boolean valid = p.state().equals("READY") && now.isBefore(p.expires());
        if (!valid) {
            reason = "import_expired";
        }
        if (valid && !AiBlocks.build(p.preview().extraction(), p.expires()).blockMapHash().equals(j.mapHash())) {
            valid = false;
            reason = "stale_selection";
        }
        var result = valid && readiness.enabled() && Set.of("SUCCEEDED", "NO_SUGGESTIONS").contains(j.state())
                ? store.result(j)
                : null;
        var summary = j.summary();
        String model = summary == null ? null : summary.path("returnedModel").asString(null);
        if (result != null && !AiPolicy.resultHash(result, model).equals(j.resultHash())) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
        return obj("operationId", j.id(), "importId", j.importId(), "version", j.version(), "state", j.state(),
                "acceptedAt", j.accepted(), "updatedAt", j.updated(), "deadlineAt", j.deadline(),
                "extractionIdentityHash", j.extractionHash(), "blockMapHash", j.mapHash(), "selectionHash",
                j.selectionHash(), "resultHash", j.resultHash(), "contentAvailable", result != null, "applyEligible",
                result != null && !result.path("suggestions").isEmpty(), "safeReason", reason, "progress",
                obj("phase",
                        j.state().equals("QUEUED")
                                ? "QUEUED"
                                : j.state().equals("RUNNING") ? "WAITING_PROVIDER" : "FINISHED",
                        "attemptsUsed", j.attempts(), "maxAttempts", 3),
                "provider", obj("name", "DEEPSEEK", "requestedModel", AiPolicy.MODEL, "returnedModel", model), "usage",
                obj("inputTokens", summary == null ? null : summary.get("inputTokens"), "outputTokens",
                        summary == null ? null : summary.get("outputTokens"), "costEstimateUsd", "0.075000",
                        "costBasis", "RESERVATION_ONLY"),
                "result", result);
    }
    @Override
    public Map<String, Object> cancel(UUID importId, UUID id, Supplier<AiProtocol.Cancel> supplied) {
        scoped(importId, false, false, (actor, p) -> null);
        var request = supplied.get();
        long actorId = scoped(importId, false, true, (actor, p) -> {
            store.cancel(actor.id(), importId, id, request);
            return actor.id();
        });
        cancelTransport.accept(actorId, id);
        var result = get(importId, id);
        int attempts = ((Number) ((Map<?, ?>) result.get("progress")).get("attemptsUsed")).intValue();
        result.put("cancellation", obj("nextAttemptPrevented", true, "possiblyDispatched", attempts > 0,
                "priorAttemptsUsed", attempts, "remoteCancellationConfirmed", false, "providerCostStatus", "UNKNOWN"));
        return result;
    }

    @Override
    public boolean healthy() {
        return readiness.healthy();
    }
    @Override
    public boolean enabled() {
        return readiness.enabled();
    }
    @Override
    public void failed() {
        readiness.failed();
    }
    private static List<AiJobState.JobKey> jobKeys(List<Map<String, Object>> hints) {
        return hints.stream().map(hint -> new AiJobState.JobKey(((Number) hint.get("actor_id")).longValue(),
                (UUID) hint.get("operation_id"))).toList();
    }
    @Override
    public List<AiJobState.JobKey> dueJobs() {
        return jobKeys(transaction(() -> store.due()));
    }
    @Override
    public AiJobState.Dispatch claim(AiJobState.JobKey key) {
        return transaction(() -> store.claim(key.actor(), key.operationId()));
    }
    @Override
    public AiJobState.Job currentJob(AiJobState.Dispatch dispatch) {
        return transaction(() -> store.job(dispatch.job().actor(), dispatch.job().id(), false));
    }
    @Override
    public AiOutput.Result reconstruct(AiJobState.Dispatch dispatch, AiProvider.Reply reply) {
        return transaction(() -> store.reconstruct(dispatch, reply));
    }
    @Override
    public void finish(AiJobState.Dispatch dispatch, AiProvider.Reply reply, AiOutput.Result result) {
        transaction(() -> {
            store.finish(dispatch, reply, result);
            return null;
        });
    }
    @Override
    public List<AiJobState.JobKey> sweepJobs() {
        return jobKeys(transaction(() -> store.sweepCandidates()));
    }
    @Override
    public void sweep(AiJobState.JobKey key) {
        transaction(() -> {
            store.sweepOne(key.actor(), key.operationId());
            return null;
        });
    }
    @Override
    public void disableQueued(AiJobState.JobKey key) {
        transaction(() -> {
            store.disableQueued(key.actor(), key.operationId());
            return null;
        });
    }
}
