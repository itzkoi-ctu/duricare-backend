package ctu.project.duricare.knowledge.governance.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.expert.service.ExpertAuthorization;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.governance.entity.AssignmentStatus;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeAuditEvent;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeChunkRevision;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewAssignment;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewDecision;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSource;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRepository;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRevision;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceAccountRepository;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeAssignmentRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeAuditRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeDecisionRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeRevisionRepository;
import ctu.project.duricare.knowledge.importing.service.ImportDraftHook;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentSummary;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AuditResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.Chunk;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ChunkResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreateRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreatedResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionDetail;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.NewRevisionRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.PageResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionSummary;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.SaveRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.SourceResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.SubmitRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.WithdrawRequest;

@Service
@Transactional(readOnly = true)
public class KnowledgeDraftService implements IKnowledgeDraftService {
    private final KnowledgeSourceRepository sources;
    private final KnowledgeRevisionRepository revisions;
    private final KnowledgeChunkRepository chunks;
    private final KnowledgeAuditRepository audits;
    private final UserRepository users;
    private final GovernanceAccountRepository accounts;
    private final CurrentUserContext context;
    private final ExpertAuthorization experts;
    private final EntityManager em;
    private final Clock clock;
    private final GovernanceSchemaCheck schema;
    private final KnowledgeAssignmentRepository assignments;
    private final KnowledgeDecisionRepository decisions;
    private final GovernanceWorkflowSchema workflowSchema;
    private ObjectProvider<ImportDraftHook> importHooks;

    @Autowired
    public KnowledgeDraftService(KnowledgeSourceRepository sources, KnowledgeRevisionRepository revisions,
            KnowledgeChunkRepository chunks, KnowledgeAuditRepository audits, UserRepository users,
            GovernanceAccountRepository accounts, CurrentUserContext context, ExpertAuthorization experts,
            EntityManager em, @Qualifier("knowledgeGovernanceClock") Clock clock, GovernanceSchemaCheck schema,
            KnowledgeAssignmentRepository assignments, KnowledgeDecisionRepository decisions,
            GovernanceWorkflowSchema workflowSchema, ObjectProvider<ImportDraftHook> importHooks) {
        this(sources, revisions, chunks, audits, users, accounts, context, experts, em, clock, schema, assignments,
                decisions, workflowSchema);
        this.importHooks = importHooks;
    }

    public KnowledgeDraftService(KnowledgeSourceRepository sources, KnowledgeRevisionRepository revisions,
            KnowledgeChunkRepository chunks, KnowledgeAuditRepository audits, UserRepository users,
            GovernanceAccountRepository accounts, CurrentUserContext context, ExpertAuthorization experts,
            EntityManager em, @Qualifier("knowledgeGovernanceClock") Clock clock, GovernanceSchemaCheck schema,
            KnowledgeAssignmentRepository assignments, KnowledgeDecisionRepository decisions,
            GovernanceWorkflowSchema workflowSchema) {
        this.sources = sources;
        this.revisions = revisions;
        this.chunks = chunks;
        this.audits = audits;
        this.users = users;
        this.accounts = accounts;
        this.context = context;
        this.experts = experts;
        this.em = em;
        this.clock = clock;
        this.schema = schema;
        this.assignments = assignments;
        this.decisions = decisions;
        this.workflowSchema = workflowSchema;
    }

    private OriginService origins;

    @Autowired
    public void configureOrigins(OriginService origins) {
        this.origins = origins;
    }

    User actor(boolean write) {
        var identity = context.getCurrentUser();
        if (identity.systemInvocation() || (identity.role() != Role.ADMIN && identity.role() != Role.EXPERT)) {
            throw new ForbiddenException();
        }
        User user = users.findByEmail(identity.email()).orElseThrow(ForbiddenException::new);
        // Refresh after obtaining the row lock; open-in-view may have cached an earlier account read.
        // SHARE blocks account changes while remaining compatible with the integrated
        // EXPERT profile guard's FOR SHARE on this account (profile -> account).
        if (write) {
            em.refresh(user, LockModeType.PESSIMISTIC_READ);
        }
        if (!user.isEnabled() || user.getRole() != identity.role() || user.getFarmId() != null) {
            throw new ForbiddenException();
        }
        if (write && user.getRole() == Role.EXPERT) {
            var profile = accounts.lockProfile(user.getId()).orElseThrow(ForbiddenException::new);
            em.refresh(profile, LockModeType.PESSIMISTIC_WRITE);
            experts.requireVerifiedExpert();
        } else if (user.getRole() == Role.EXPERT && accounts.profile(user.getId()).isEmpty()) {
            throw new ForbiddenException();
        }
        schema.requireReady();
        return user;
    }

    long revisionSequence(UUID id) {
        return revisions.findById(id).orElseThrow(GovernanceException::missing).getDraftSaveSequence();
    }
    void importBaselineReady() {
        schema.requireReady();
    }
    private Map<String, Object> importMetadata(KnowledgeSourceRevision revision, long actorId,
            Map<String, Object> metadata) {
        var hook = importHooks == null ? null : importHooks.getIfAvailable();
        if (hook == null) {
            return metadata;
        }
        var extra = hook.saved(revisionDto(revision), revision.getDraftSaveSequence(), actorId);
        if (extra.isEmpty()) {
            return metadata;
        }
        var result = new LinkedHashMap<String, Object>(metadata);
        result.putAll(extra);
        return Map.copyOf(result);
    }

    KnowledgeSource visible(UUID id, User actor) {
        return sources.visibleOne(id, actor.getRole() == Role.ADMIN ? null : actor.getId())
                .orElseThrow(GovernanceException::missing);
    }

    @Override
    @Transactional
    public CreatedResponse create(CreateRequest request) {
        User actor = actor(true);
        if (request == null) {
            throw new GovernanceException(400, "validation");
        }
        var valid = GovernanceValidation.draft(request.metadata(), request.chunks(), clock);
        if (valid.chunks().stream().anyMatch(c -> c.chunkId() != null)) {
            throw new GovernanceException(400, "invalid_chunk_id");
        }
        var now = clock.instant();
        var source = new KnowledgeSource();
        source.setOwnerUserId(actor.getId());
        source.setCreatedAt(now);
        source.setUpdatedAt(now);
        sources.saveAndFlush(source);
        var revision = new KnowledgeSourceRevision();
        revision.setSourceId(source.getId());
        revision.setMetadata(valid.metadata());
        revision.setCreatedAt(now);
        revision.setUpdatedAt(now);
        revisions.saveAndFlush(revision);
        replaceChunks(revision.getId(), valid.chunks());
        if (origins != null) {
            origins.save(revision, request.origin());
        }
        source.setLatestRevision(revision);
        sources.flush();
        event(source, revision, actor, "SOURCE_CREATED", null, Map.of("groups", List.of("metadata", "chunks")));
        return new CreatedResponse(sourceDto(source, labels(List.of(actor.getId()))), revisionDto(revision));
    }

    @Override
    public PageResponse<SourceResponse> list(int page, int size, RevisionStatus status) {
        User actor = actor(false);
        var found = sources.visible(actor.getRole() == Role.ADMIN ? null : actor.getId(), status,
                paging(page, size, "createdAt"));
        var names = labels(found.getContent().stream().map(KnowledgeSource::getOwnerUserId).distinct().toList());
        return new PageResponse<>(found.stream().map(s -> sourceDto(s, names)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Override
    public SourceResponse source(UUID id) {
        var source = visible(id, actor(false));
        return sourceDto(source, labels(List.of(source.getOwnerUserId())));
    }

    @Override
    public RevisionResponse revision(UUID id) {
        User actor = actor(false);
        var revision = revisions.findById(id).orElseThrow(GovernanceException::missing);
        visible(revision.getSourceId(), actor);
        return revisionDto(revision);
    }

    @Override
    @Transactional
    public RevisionResponse save(UUID id, SaveRequest request) {
        User actor = actor(true);
        var revision = revisions.findById(id).orElseThrow(GovernanceException::missing);
        var source = visible(revision.getSourceId(), actor);
        if (!source.getOwnerUserId().equals(actor.getId())) {
            throw new ForbiddenException();
        }
        em.refresh(source, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(revision, LockModeType.PESSIMISTIC_WRITE);
        if (revision.getStatus() != RevisionStatus.DRAFT) {
            throw GovernanceException.conflict("invalid_transition");
        }
        if (request == null) {
            throw new GovernanceException(400, "validation");
        }
        GovernanceValidation.version(request.version());
        if (!request.version().equals(revision.getVersion())) {
            throw GovernanceException.conflict("stale_version");
        }
        var valid = GovernanceValidation.draft(request.metadata(), request.chunks(), clock);
        var previous = chunks.findByRevisionIdOrderByPosition(id);
        Set<UUID> known = previous.stream().map(KnowledgeChunkRevision::getChunkId).collect(Collectors.toSet());
        if (valid.chunks().stream().anyMatch(c -> c.chunkId() != null && !known.contains(c.chunkId()))) {
            throw new GovernanceException(400, "invalid_chunk_id");
        }
        long oldVersion = revision.getVersion();
        chunks.deleteAll(previous);
        chunks.flush(); // Release unique positions before reinserting the new ordered draft.
        replaceChunks(id, valid.chunks());
        revision.setMetadata(valid.metadata());
        revision.setUpdatedAt(clock.instant());
        revision.setDraftSaveSequence(revision.getDraftSaveSequence() + 1);
        revisions.flush();
        if (origins != null) {
            origins.save(revision, request.origin());
        }
        source.setUpdatedAt(clock.instant());
        sources.flush();
        event(source, revision, actor, "DRAFT_SAVED", oldVersion, Map.of("groups", List.of("metadata", "chunks"),
                "previousChunkIds", known.stream().map(UUID::toString).sorted().toList(), "currentChunkIds",
                chunks.findByRevisionIdOrderByPosition(id).stream().map(c -> c.getChunkId().toString()).toList()));
        return revisionDto(revision);
    }

    KnowledgeSource ownedLocked(UUID sourceId, User actor) {
        var source = visible(sourceId, actor);
        if (!source.getOwnerUserId().equals(actor.getId())) {
            throw new ForbiddenException();
        }
        em.refresh(source, LockModeType.PESSIMISTIC_WRITE);
        return source;
    }

    KnowledgeSourceRevision lockedRevision(UUID id, User actor) {
        var r = revisions.findById(id).orElseThrow(GovernanceException::missing);
        ownedLocked(r.getSourceId(), actor);
        em.refresh(r, LockModeType.PESSIMISTIC_WRITE);
        return r;
    }

    static void expected(KnowledgeSourceRevision r, Long version) {
        GovernanceValidation.version(version);
        if (!version.equals(r.getVersion())) {
            throw GovernanceException.conflict("stale_version");
        }
    }

    List<Chunk> chunkInputs(UUID id) {
        return chunks.findByRevisionIdOrderByPosition(id).stream()
                .map(c -> new Chunk(c.getChunkId(), c.getTitle(), c.getTopic(), c.getStage(), c.getContent(),
                        c.getOriginalExcerpt(), c.getLocator(), c.getApplicabilityNotes(), c.getMeasurementNotes()))
                .toList();
    }

    @Override
    @Transactional
    public RevisionResponse submit(UUID id, SubmitRequest request) {
        var actor = actor(true);
        workflowSchema.requireReady();
        var r = lockedRevision(id, actor);
        expected(r, request == null ? null : request.version());
        if (r.getStatus() != RevisionStatus.DRAFT) {
            throw GovernanceException.conflict("invalid_transition");
        }
        if (origins != null) {
            origins.requireSubmission(r);
        }
        GovernanceValidation.submission(r.getMetadata(), chunkInputs(id), clock, origins != null && origins.expanded());
        long old = r.getVersion();
        r.setStatus(RevisionStatus.SUBMITTED);
        r.setSubmittedAt(clock.instant());
        r.setSubmittedBy(actor.getId());
        r.setTierPolicyVersion("DURI-1B-v1");
        r.setUpdatedAt(clock.instant());
        revisions.flush();
        workflowEvent(r, actor, "SUBMITTED", RevisionStatus.DRAFT, old, null, null);
        return revisionDto(r);
    }

    @Override
    @Transactional
    public RevisionResponse withdraw(UUID id, WithdrawRequest request) {
        var actor = actor(true);
        workflowSchema.requireReady();
        var r = lockedRevision(id, actor);
        expected(r, request == null ? null : request.version());
        if (r.getStatus() != RevisionStatus.SUBMITTED && r.getStatus() != RevisionStatus.IN_REVIEW) {
            throw GovernanceException.conflict("invalid_transition");
        }
        var previous = r.getStatus();
        String reason = GovernanceValidation.reason(request.reason());
        long old = r.getVersion();
        UUID assignmentId = null;
        if (previous == RevisionStatus.IN_REVIEW) {
            var a = assignments.findByRevisionIdAndStatus(id, AssignmentStatus.ACTIVE)
                    .orElseThrow(() -> GovernanceException.conflict("assignment_changed"));
            em.refresh(a, LockModeType.PESSIMISTIC_WRITE);
            a.setStatus(AssignmentStatus.CANCELLED);
            a.setClosedAt(clock.instant());
            a.setClosedBy(actor.getId());
            a.setClosureReason(reason);
            assignments.flush();
            assignmentId = a.getId();
        }
        r.setStatus(RevisionStatus.WITHDRAWN);
        r.setClosedAt(clock.instant());
        r.setUpdatedAt(clock.instant());
        r.setWithdrawalReason(reason);
        revisions.flush();
        workflowEvent(r, actor, "WITHDRAWN", previous, old, reason, assignmentId);
        return revisionDto(r);
    }

    @Override
    @Transactional
    public RevisionResponse nextRevision(UUID sourceId, NewRevisionRequest request) {
        var actor = actor(true);
        workflowSchema.requireReady();
        var source = ownedLocked(sourceId, actor);
        var base = source.getLatestRevision();
        em.refresh(base, LockModeType.PESSIMISTIC_WRITE);
        if (request == null || request.baseRevisionId() == null) {
            throw new GovernanceException(400, "validation");
        }
        if (!base.getId().equals(request.baseRevisionId())) {
            throw GovernanceException.conflict("active_revision_exists");
        }
        expected(base, request.baseVersion());
        if (Set.of(RevisionStatus.DRAFT, RevisionStatus.SUBMITTED, RevisionStatus.IN_REVIEW)
                .contains(base.getStatus())) {
            throw GovernanceException.conflict("active_revision_exists");
        }
        var r = new KnowledgeSourceRevision();
        r.setSourceId(sourceId);
        r.setRevisionNumber(base.getRevisionNumber() + 1);
        r.setBaseRevisionId(base.getId());
        r.setMetadata(base.getMetadata());
        r.setCreatedAt(clock.instant());
        r.setUpdatedAt(clock.instant());
        revisions.saveAndFlush(r);
        replaceChunks(r.getId(), chunkInputs(base.getId()));
        if (origins != null) {
            origins.copy(base, r);
        }
        source.setLatestRevision(r);
        source.setUpdatedAt(clock.instant());
        sources.flush();
        workflowEvent(r, actor, "REVISION_CREATED", null, null, null, null);
        return revisionDto(r);
    }

    @Override
    public PageResponse<RevisionSummary> revisions(UUID sourceId, int page, int size) {
        visible(sourceId, actor(false));
        var found = revisions.findBySourceId(sourceId, paging(page, size, "revisionNumber"));
        return new PageResponse<>(found.stream().map(this::summary).toList(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    void workflowEvent(KnowledgeSourceRevision r, User actor, String action, RevisionStatus previous, Long old,
            String reason, UUID assignmentId) {
        var a = new KnowledgeAuditEvent();
        a.setSourceId(r.getSourceId());
        a.setRevisionId(r.getId());
        a.setAssignmentId(assignmentId);
        a.setActorUserId(actor.getId());
        a.setOccurredAt(clock.instant());
        a.setAction(action);
        a.setPreviousStatus(previous);
        a.setNewStatus(r.getStatus());
        a.setPreviousVersion(old);
        a.setNewVersion(r.getVersion());
        a.setReason(reason);
        a.setMetadata(action.equals("REVISION_CREATED") ? importMetadata(r, actor.getId(), Map.of()) : Map.of());
        audits.saveAndFlush(a);
    }

    @Override
    public PageResponse<AuditResponse> history(UUID id, int page, int size) {
        visible(id, actor(false));
        var found = audits.findBySourceId(id, paging(page, size, "occurredAt"));
        var names = labels(found.stream().map(KnowledgeAuditEvent::getActorUserId).distinct().toList());
        return new PageResponse<>(
                found.stream()
                        .map(a -> new AuditResponse(a.getId(), a.getSourceId(), a.getRevisionId(), a.getAssignmentId(),
                                a.getActorUserId(), names.get(a.getActorUserId()), a.getOccurredAt(), a.getAction(),
                                a.getPreviousStatus(), a.getNewStatus(), a.getReason(), a.getPreviousVersion(),
                                a.getNewVersion(), a.getMetadata()))
                        .toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    Pageable paging(int page, int size, String timestamp) {
        if (page < 0 || size < 1 || size > 100) {
            throw new GovernanceException(400, "invalid_page");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Order.desc(timestamp), Sort.Order.desc("id")));
    }

    Map<Long, String> labels(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return accounts.labels(ids).stream().collect(Collectors.toMap(GovernanceAccountRepository.Label::getId,
                l -> l.getName() == null ? "Quản trị viên" : l.getName()));
    }

    private SourceResponse sourceDto(KnowledgeSource s, Map<Long, String> names) {
        var r = s.getLatestRevision();
        return new SourceResponse(s.getId(), s.getOwnerUserId(), names.get(s.getOwnerUserId()), s.getCreatedAt(),
                s.getUpdatedAt(), s.getVersion(), summary(r), r.getId());
    }

    RevisionSummary summary(KnowledgeSourceRevision r) {
        return new RevisionSummary(r.getId(), r.getSourceId(), r.getRevisionNumber(), r.getStatus(),
                r.getMetadata().title(), r.getVersion(), r.getSubmittedAt(), r.getUpdatedAt());
    }

    RevisionResponse revisionDto(KnowledgeSourceRevision r) {
        var decision = decisions.findByRevisionId(r.getId()).orElse(null);
        var origin = origins == null ? null : origins.declaration(r.getId());
        return new RevisionResponse(r.getId(), r.getSourceId(), r.getRevisionNumber(), r.getStatus(),
                r.getMetadata().title(), r.getVersion(), r.getSubmittedAt(), r.getUpdatedAt(), r.getBaseRevisionId(),
                r.getMetadata(),
                chunks.findByRevisionIdOrderByPosition(r.getId()).stream()
                        .map(c -> new ChunkResponse(c.getChunkId(), c.getPosition(), c.getTitle(), c.getTopic(),
                                c.getStage(), c.getContent(), c.getOriginalExcerpt(), c.getLocator(),
                                c.getApplicabilityNotes(), c.getMeasurementNotes()))
                        .toList(),
                r.getCreatedAt(), r.getClosedAt(), r.getTierPolicyVersion(),
                decision == null ? null : decision.getAssessedTier(),
                decision == null ? null : decision.getTierRationale(),
                assignments.findByRevisionIdAndStatus(r.getId(), AssignmentStatus.ACTIVE).map(this::assignmentDto)
                        .orElse(null),
                decision == null ? null : decisionDto(decision), origin, origin == null ? null : origin.originHash(),
                origins == null ? "LEGACY" : origins.reviewStatus(r.getId()));
    }

    DecisionDetail decisionDto(KnowledgeReviewDecision d) {
        return new DecisionDetail(d.getId(), d.getAssignmentId(), d.getRevisionId(), d.getReviewerUserId(),
                d.getDecidedAt(), d.getOutcome(), d.getReason(), d.getAssessedTier(), d.getTierRationale(),
                d.isConflictOfInterestDeclared(), d.isCheckedSource(), d.isCheckedFaithfulness(),
                d.isCheckedApplicability(), d.getChunkComments());
    }

    AssignmentSummary assignmentDto(KnowledgeReviewAssignment a) {
        return new AssignmentSummary(a.getId(), a.getRevisionId(), a.getReviewerUserId(),
                labels(List.of(a.getReviewerUserId())).get(a.getReviewerUserId()), a.getAssignedBy(), a.getAssignedAt(),
                a.getAssignmentReason(), a.getStatus(), a.getVersion(), a.getClosedAt(), a.getClosureReason(),
                a.getReplacesAssignmentId(), a.getClosedBy());
    }

    void replaceChunks(UUID revisionId, List<Chunk> inputs) {
        var result = new ArrayList<KnowledgeChunkRevision>();
        for (int i = 0; i < inputs.size(); i++) {
            var in = inputs.get(i);
            var c = new KnowledgeChunkRevision();
            c.setRevisionId(revisionId);
            c.setChunkId(in.chunkId() == null ? UUID.randomUUID() : in.chunkId());
            c.setPosition(i);
            c.setTitle(in.title());
            c.setTopic(in.topic());
            c.setStage(in.stage());
            c.setContent(in.content());
            c.setOriginalExcerpt(in.originalExcerpt());
            c.setLocator(in.locator());
            c.setApplicabilityNotes(in.applicabilityNotes());
            c.setMeasurementNotes(in.measurementNotes());
            result.add(c);
        }
        chunks.saveAllAndFlush(result);
    }

    private void event(KnowledgeSource s, KnowledgeSourceRevision r, User actor, String action, Long oldVersion,
            Map<String, Object> metadata) {
        var a = new KnowledgeAuditEvent();
        a.setSourceId(s.getId());
        a.setRevisionId(r.getId());
        a.setActorUserId(actor.getId());
        a.setOccurredAt(clock.instant());
        a.setAction(action);
        a.setPreviousStatus(oldVersion == null ? null : RevisionStatus.DRAFT);
        a.setNewStatus(RevisionStatus.DRAFT);
        a.setPreviousVersion(oldVersion);
        a.setNewVersion(r.getVersion());
        a.setMetadata(importMetadata(r, actor.getId(), metadata));
        audits.saveAndFlush(a);
    }
}
