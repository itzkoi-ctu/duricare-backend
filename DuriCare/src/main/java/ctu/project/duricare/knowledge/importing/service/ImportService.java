package ctu.project.duricare.knowledge.importing.service;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;
import ctu.project.duricare.knowledge.governance.service.IKnowledgeDraftService;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.controller.ImportMultipart;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.repository.ImportCatalog;
import ctu.project.duricare.knowledge.importing.repository.ImportProvenance;
import ctu.project.duricare.knowledge.importing.repository.ImportStore;
import ctu.project.duricare.knowledge.importing.worker.ImportChildProcess;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ChunkMapping;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ConfirmReceipt;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ConfirmRequest;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.PreviewSession;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ProvenanceView;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.SessionPage;

/** Authenticated import lifecycle. No provider, publication or activation dependency. */
public final class ImportService {
    private final ImportStore store;
    private final ImportProvenance provenance;
    private final ImportGovernanceAccess access;
    private final IKnowledgeDraftService drafts;
    private final TransactionTemplate tx;
    private final ImportAdmission admission;
    private final ImportPrivateRoot root;
    private final ImportChildProcess child;
    private final Clock clock;
    public ImportService(ImportStore store, ImportProvenance provenance, ImportGovernanceAccess access,
            IKnowledgeDraftService drafts, TransactionTemplate tx, ImportAdmission admission, ImportPrivateRoot root,
            ImportChildProcess child, Clock clock) {
        this.store = store;
        this.provenance = provenance;
        this.access = access;
        this.drafts = drafts;
        this.tx = tx;
        this.admission = admission;
        this.root = root;
        this.child = child;
        this.clock = clock;
    }
    public void requireReady() {
        store.requireReady();
    }
    public PreviewSession upload(HttpServletRequest request) {
        var actor = access.actor(true);
        admission.requireHealthy();
        root.requireHealthy();
        PreviewSession result;
        try (var lease = admission.acquire(actor.id())) {
            ImportMultipart.Upload file;
            Extraction extraction;
            lease.resourcesClean(false);
            var task = root.create();
            try {
                file = ImportMultipart.read(request, task, lease);
                extraction = child.extract(task, lease, file.format());
            } catch (IOException failed) {
                throw new ImportFailure(400, "invalid_request");
            } finally {
                task.close();
                lease.resourcesClean(true);
            }
            // Task.close has reaped the child and removed every original/scratch byte.
            lease.check();
            var proposal = ImportChunking.propose(extraction);
            if (proposal.status().equals("MANUAL_REQUIRED")
                    && !extraction.warnings().contains("MANUAL_CHUNKING_REQUIRED")) {
                var warnings = new ArrayList<>(extraction.warnings());
                warnings.add("MANUAL_CHUNKING_REQUIRED");
                extraction = new Extraction(extraction.parser(), extraction.parserVersion(), extraction.normalization(),
                        extraction.text(), extraction.textSha256(), extraction.segments(), List.copyOf(warnings),
                        extraction.counters(), false);
            }
            final Extraction ready = extraction;
            result = lease.finish(c -> store.on(c).insert(actor, file.file(), ready, proposal).dto());
        }
        // Never return success until exact unlock + physical close have completed.
        return result;
    }
    private record Outcome<T>(T value, ImportFailure failure) {
    }
    private <T> T complete(Outcome<T> outcome) {
        if (outcome.failure() != null) {
            throw outcome.failure();
        }
        return outcome.value();
    }
    private ImportStore.Session locked(UUID id, long owner) {
        store.purge(owner);
        return store.expireIfDue(store.owned(id, owner, true));
    }
    private static ImportFailure expired(ImportStore.Session s) {
        return s.state().equals("EXPIRED") ? new ImportFailure(410, "import_expired") : null;
    }
    public SessionPage list(int page, int size) {
        return tx.execute(t -> {
            var actor = access.actor(false);
            return store.list(actor.id(), page, size);
        });
    }
    public PreviewSession get(UUID id) {
        return complete(tx.execute(t -> {
            var a = access.actor(false);
            var s = locked(id, a.id());
            return new Outcome<>(s.dto(), expired(s));
        }));
    }
    public void cancel(UUID id, long version) {
        complete(tx.execute(t -> {
            var a = access.actor(false);
            var s = locked(id, a.id());
            if (expired(s) != null) {
                return new Outcome<Void>(null, expired(s));
            }
            if (s.state().equals("CONSUMED")) {
                throw new ImportFailure(409, "import_consumed");
            }
            if (version < 0) {
                throw new ImportFailure(400, "invalid_request");
            }
            if (s.state().equals("CANCELLED")) {
                if (version != 0 && version != 1) {
                    throw new ImportFailure(409, "stale_version");
                }
            } else {
                if (s.version() != version) {
                    throw new ImportFailure(409, "stale_version");
                }
                store.cancel(id);
            }
            return new Outcome<Void>(null, null);
        }));
    }
    public ConfirmReceipt confirm(UUID id, HttpServletRequest http) {
        try {
            return complete(tx.execute(t -> {
                var actor = access.actor(true);
                var session = locked(id, actor.id());
                if (expired(session) != null) {
                    return new Outcome<ConfirmReceipt>(null, expired(session));
                }
                if (session.state().equals("CANCELLED")) {
                    throw new ImportFailure(409, "invalid_transition");
                }
                ConfirmRequest request;
                try {
                    request = ImportJson.confirm(
                            ImportPolicy.read(http.getInputStream(), ImportPolicy.JSON_BYTES, "request_too_large"));
                } catch (IOException failure) {
                    throw new ImportFailure(400, "invalid_request");
                }
                return new Outcome<>(confirmLocked(session, actor.id(), request), null);
            }));
        } catch (DataIntegrityViolationException conflict) {
            var cause = conflict.getMostSpecificCause();
            if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState()) && sql.getMessage() != null
                    && sql.getMessage().contains("ki_session_request")) {
                throw new ImportFailure(409, "idempotency_conflict");
            }
            throw new ImportFailure(500, "internal_error");
        }
    }
    /** Also used by disposable transaction tests, after the same actor/session lock ordering. */
    ConfirmReceipt confirmLocked(ImportStore.Session session, long actor, ConfirmRequest request) {
        if (request == null || request.requestId() == null) {
            throw new ImportFailure(400, "invalid_request");
        }
        String digest = ImportJson.requestDigest(session.id(), actor, request);
        if (session.state().equals("CONSUMED")) {
            if (!request.requestId().equals(session.requestId())) {
                throw new ImportFailure(409, "import_consumed");
            }
            if (!digest.equals(session.digest())) {
                throw new ImportFailure(409, "idempotency_conflict");
            }
            var r = session.receipt();
            return new ConfirmReceipt(r.importId(), r.documentId(), r.snapshotId(), r.confirmedAt(), r.requestId(),
                    true, r.created(), r.chunkMappings());
        }
        if (request.version() == null || request.version() < 0) {
            throw new ImportFailure(400, "validation");
        }
        if (request.version() != session.version()) {
            throw new ImportFailure(409, "stale_version");
        }
        if (store.requestUsed(actor, request.requestId(), session.id())) {
            throw new ImportFailure(409, "idempotency_conflict");
        }
        validate(request);
        var input = new ArrayList<GovernanceDtos.Chunk>();
        for (var c : request.chunks()) {
            try {
                input.add(new GovernanceDtos.Chunk(null, c.title(), Topic.valueOf(c.topic()),
                        c.stage() == null ? null : GrowthStage.valueOf(c.stage()), c.content(), c.originalExcerpt(),
                        c.locator(), c.applicabilityNotes(), c.measurementNotes()));
            } catch (IllegalArgumentException bad) {
                throw new ImportFailure(400, "validation");
            }
        }
        var valid = access.validate(new GovernanceDtos.CreateRequest(request.metadata(), input, request.origin()),
                clock);
        UUID doc = UUID.randomUUID(), snapshot = UUID.randomUUID();
        GovernanceDtos.CreatedResponse created;
        try (var scope = provenance.confirming(new ImportProvenance.Pending(session, request, doc, snapshot))) {
            created = drafts.create(valid);
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new ImportFailure(500, "internal_error");
        }
        var mappings = new ArrayList<ChunkMapping>();
        for (int i = 0; i < request.chunks().size(); i++) {
            mappings.add(new ChunkMapping(request.chunks().get(i).clientChunkKey(),
                    created.revision().chunks().get(i).chunkId()));
        }
        var receipt = new ConfirmReceipt(session.id(), doc, snapshot, store.now(), request.requestId(), false, created,
                List.copyOf(mappings));
        store.consumed(session, digest, receipt);
        return receipt;
    }
    static void validate(ConfirmRequest request) {
        if (!Boolean.TRUE.equals(request.reviewConfirmed()) || request.metadata() == null || request.chunks() == null
                || request.bindings() == null || request.chunks().isEmpty() || request.chunks().size() > 20
                || request.bindings().size() != request.chunks().size()) {
            throw new ImportFailure(400, "validation");
        }
        Set<UUID> keys = new HashSet<>();
        for (var c : request.chunks()) {
            if (c == null || c.clientChunkKey() == null || !keys.add(c.clientChunkKey()) || c.topic() == null
                    || c.content() == null || c.content().isBlank()) {
                throw new ImportFailure(400, "validation");
            }
        }
        Set<UUID> bound = new HashSet<>();
        for (var b : request.bindings()) {
            if (b == null || b.clientChunkKey() == null || !keys.contains(b.clientChunkKey())
                    || !bound.add(b.clientChunkKey()) || b.selectedSpans() == null || b.selectedSpans().size() > 100
                    || b.locatorStatus() == null) {
                throw new ImportFailure(400, "invalid_binding");
            }
        }
    }
    public ProvenanceView provenance(UUID revision) {
        return tx.execute(t -> provenance.view(revision));
    }
}
