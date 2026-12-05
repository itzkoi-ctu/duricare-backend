package ctu.project.duricare.knowledge.governance.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.entity.AssignmentStatus;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewAssignment;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewDecision;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRepository;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRevision;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceAccountRepository;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeAssignmentRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeDecisionRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeRevisionRepository;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentDetail;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentSummary;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.Chunk;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.PageResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ReassignRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ReviewerCandidate;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionSummary;

@Service
@Transactional
public class KnowledgeReviewService implements IKnowledgeReviewService {
    private final KnowledgeDraftService drafts;
    private final KnowledgeSourceRepository sources;
    private final KnowledgeRevisionRepository revisions;
    private final KnowledgeAssignmentRepository assignments;
    private final GovernanceAccountRepository accounts;
    private final KnowledgeDecisionRepository decisions;
    private final GovernanceWorkflowAccess access;
    private final GovernanceWorkflowSchema schema;
    private final EntityManager em;
    private final Clock clock;

    public KnowledgeReviewService(KnowledgeDraftService drafts, KnowledgeSourceRepository sources,
            KnowledgeRevisionRepository revisions, KnowledgeAssignmentRepository assignments,
            GovernanceAccountRepository accounts, GovernanceWorkflowAccess access, GovernanceWorkflowSchema schema,
            KnowledgeDecisionRepository decisions, EntityManager em,
            @Qualifier("knowledgeGovernanceClock") Clock clock) {
        this.drafts = drafts;
        this.sources = sources;
        this.revisions = revisions;
        this.assignments = assignments;
        this.accounts = accounts;
        this.access = access;
        this.schema = schema;
        this.em = em;
        this.clock = clock;
        this.decisions = decisions;
    }

    public PageResponse<RevisionSummary> submissions(int page, int size, RevisionStatus status) {
        access.actor(Role.ADMIN, null);
        schema.requireReady();
        if (status == RevisionStatus.DRAFT) {
            throw new GovernanceException(400, "invalid_status");
        }
        var found = revisions.findByStatusIn(
                status == null ? List.of(RevisionStatus.SUBMITTED, RevisionStatus.IN_REVIEW) : List.of(status),
                drafts.paging(page, size, "submittedAt"));
        return new PageResponse<>(found.stream().map(drafts::summary).toList(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    public PageResponse<ReviewerCandidate> candidates(UUID id, int page, int size) {
        access.actor(Role.ADMIN, null);
        schema.requireReady();
        var r = revisions.findById(id).orElseThrow(GovernanceException::missing);
        var s = sources.findById(r.getSourceId()).orElseThrow(GovernanceException::missing);
        var found = accounts.candidates(s.getOwnerUserId(), drafts.paging(page, size, "id"));
        return new PageResponse<>(
                found.stream()
                        .map(p -> new ReviewerCandidate(p.getUser().getId(), p.getFullName(), p.getAffiliation(),
                                p.getSpecialties()))
                        .toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    public AssignmentDetail assign(UUID id, AssignRequest request) {
        var actor = access.actor(Role.ADMIN, request == null ? null : request.reviewerUserId());
        schema.requireReady();
        var r = lockRevision(id);
        KnowledgeDraftService.expected(r, request == null ? null : request.version());
        if (r.getStatus() != RevisionStatus.SUBMITTED) {
            throw GovernanceException.conflict("invalid_transition");
        }
        var owner = sources.findById(r.getSourceId()).orElseThrow(GovernanceException::missing).getOwnerUserId();
        access.candidate(request.reviewerUserId(), owner);
        if (origins != null) {
            origins.requireIndependentReviewer(id, request.reviewerUserId());
        }
        String reason = GovernanceValidation.reason(request.reason());
        long old = r.getVersion();
        var a = newAssignment(r, request.reviewerUserId(), actor, reason, null);
        r.setStatus(RevisionStatus.IN_REVIEW);
        r.setUpdatedAt(clock.instant());
        revisions.flush();
        drafts.workflowEvent(r, actor, "ASSIGNED", RevisionStatus.SUBMITTED, old, reason, a.getId());
        return detail(a);
    }

    public AssignmentDetail reassign(UUID id, ReassignRequest request) {
        var actor = access.actor(Role.ADMIN, request == null ? null : request.reviewerUserId());
        schema.requireReady();
        var r = lockRevision(id);
        KnowledgeDraftService.expected(r, request == null ? null : request.version());
        if (r.getStatus() != RevisionStatus.IN_REVIEW) {
            throw GovernanceException.conflict("invalid_transition");
        }
        var a = assignments.findByRevisionIdAndStatus(id, AssignmentStatus.ACTIVE)
                .orElseThrow(() -> GovernanceException.conflict("assignment_changed"));
        em.refresh(a, LockModeType.PESSIMISTIC_WRITE);
        if (request.activeAssignmentId() == null) {
            throw new GovernanceException(400, "validation");
        }
        if (!a.getId().equals(request.activeAssignmentId())) {
            throw GovernanceException.conflict("assignment_changed");
        }
        if (Objects.equals(a.getReviewerUserId(), request.reviewerUserId())) {
            throw new GovernanceException(400, "invalid_reviewer");
        }
        access.candidate(request.reviewerUserId(),
                sources.findById(r.getSourceId()).orElseThrow(GovernanceException::missing).getOwnerUserId());
        if (origins != null) {
            origins.requireIndependentReviewer(id, request.reviewerUserId());
        }
        String reason = GovernanceValidation.reason(request.reason());
        long old = r.getVersion();
        close(a, AssignmentStatus.REPLACED, actor, reason);
        var next = newAssignment(r, request.reviewerUserId(), actor, reason, a.getId());
        r.setUpdatedAt(clock.instant());
        revisions.flush();
        if (r.getVersion() == old) {
            em.lock(r, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        drafts.workflowEvent(r, actor, "REASSIGNED", RevisionStatus.IN_REVIEW, old, reason, next.getId());
        return detail(next);
    }

    private OriginService origins;

    @Autowired
    public void configureOrigins(OriginService origins) {
        this.origins = origins;
    }

    public DecisionResponse decide(UUID id, DecisionRequest request) {
        var actor = access.actor(Role.EXPERT, null);
        schema.requireReady();
        var a = assignments.findById(id).orElseThrow(GovernanceException::missing);
        if (!a.getReviewerUserId().equals(actor.getId())
                || (a.getStatus() != AssignmentStatus.ACTIVE && a.getStatus() != AssignmentStatus.COMPLETED)) {
            throw GovernanceException.missing();
        }
        var r = lockRevision(a.getRevisionId());
        em.refresh(a, LockModeType.PESSIMISTIC_WRITE);
        KnowledgeDraftService.expected(r, request == null ? null : request.version());
        if (a.getStatus() != AssignmentStatus.ACTIVE || r.getStatus() != RevisionStatus.IN_REVIEW) {
            throw GovernanceException.conflict("assignment_changed");
        }
        GovernanceValidation.version(request.assignmentVersion());
        if (!request.assignmentVersion().equals(a.getVersion())) {
            throw GovernanceException.conflict("assignment_changed");
        }
        if (sources.findById(r.getSourceId()).orElseThrow(GovernanceException::missing).getOwnerUserId()
                .equals(actor.getId())) {
            throw new ForbiddenException();
        }
        if (!"DURI-1B-v1".equals(r.getTierPolicyVersion())) {
            throw GovernanceException.conflict("invalid_transition");
        }
        var valid = GovernanceValidation.decision(request,
                drafts.chunkInputs(r.getId()).stream().map(Chunk::chunkId).collect(Collectors.toSet()));
        if (decisions.findByAssignmentId(id).isPresent()) {
            throw GovernanceException.conflict("decision_exists");
        }
        var d = new KnowledgeReviewDecision();
        d.setAssignmentId(id);
        d.setRevisionId(r.getId());
        d.setReviewerUserId(actor.getId());
        d.setDecidedAt(clock.instant());
        d.setOutcome(valid.outcome());
        d.setReason(valid.reason());
        d.setAssessedTier(valid.assessedTier());
        d.setTierRationale(valid.tierRationale());
        d.setConflictOfInterestDeclared(false);
        d.setCheckedSource(valid.checkedSource());
        d.setCheckedFaithfulness(valid.checkedFaithfulness());
        d.setCheckedApplicability(valid.checkedApplicability());
        d.setChunkComments(valid.chunkComments());
        decisions.saveAndFlush(d);
        if (origins != null) {
            origins.review(r, d, request);
        }
        long old = r.getVersion();
        close(a, AssignmentStatus.COMPLETED, actor, valid.reason());
        r.setStatus(valid.outcome());
        r.setClosedAt(clock.instant());
        r.setUpdatedAt(clock.instant());
        revisions.flush();
        drafts.workflowEvent(r, actor, "DECIDED", RevisionStatus.IN_REVIEW, old, valid.reason(), a.getId());
        return new DecisionResponse(drafts.decisionDto(d), drafts.revisionDto(r), drafts.assignmentDto(a));
    }

    KnowledgeSourceRevision lockRevision(UUID id) {
        var r = revisions.findById(id).orElseThrow(GovernanceException::missing);
        var s = sources.findById(r.getSourceId()).orElseThrow(GovernanceException::missing);
        em.refresh(s, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(r, LockModeType.PESSIMISTIC_WRITE);
        return r;
    }

    KnowledgeReviewAssignment newAssignment(KnowledgeSourceRevision r, Long reviewer, User actor, String reason,
            UUID previous) {
        var a = new KnowledgeReviewAssignment();
        a.setRevisionId(r.getId());
        a.setReviewerUserId(reviewer);
        a.setAssignedBy(actor.getId());
        a.setAssignedAt(clock.instant());
        a.setAssignmentReason(reason);
        a.setReplacesAssignmentId(previous);
        return assignments.saveAndFlush(a);
    }

    void close(KnowledgeReviewAssignment a, AssignmentStatus status, User actor, String reason) {
        a.setStatus(status);
        a.setClosedAt(clock.instant());
        a.setClosedBy(actor.getId());
        a.setClosureReason(reason);
        assignments.flush();
    }

    public PageResponse<AssignmentSummary> assigned(int page, int size, AssignmentStatus status) {
        var actor = access.actor(Role.EXPERT, null);
        schema.requireReady();
        if (status != null && status != AssignmentStatus.ACTIVE && status != AssignmentStatus.COMPLETED) {
            throw new GovernanceException(400, "invalid_status");
        }
        var found = assignments.findByReviewerUserIdAndStatusIn(actor.getId(),
                status == null ? List.of(AssignmentStatus.ACTIVE, AssignmentStatus.COMPLETED) : List.of(status),
                drafts.paging(page, size, "assignedAt"));
        var names = drafts.labels(List.of(actor.getId()));
        return new PageResponse<>(found.stream().map(a -> summary(a, names)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    public AssignmentDetail review(UUID id) {
        var identity = drafts.actor(false);
        if (identity.getRole() == Role.EXPERT) {
            access.actor(Role.EXPERT, null);
        }
        schema.requireReady();
        var a = assignments.visibleReview(id, identity.getRole() == Role.ADMIN ? null : identity.getId())
                .orElseThrow(GovernanceException::missing);
        return detail(a);
    }

    AssignmentSummary summary(KnowledgeReviewAssignment a, Map<Long, String> names) {
        return new AssignmentSummary(a.getId(), a.getRevisionId(), a.getReviewerUserId(),
                names.get(a.getReviewerUserId()), a.getAssignedBy(), a.getAssignedAt(), a.getAssignmentReason(),
                a.getStatus(), a.getVersion(), a.getClosedAt(), a.getClosureReason(), a.getReplacesAssignmentId(),
                a.getClosedBy());
    }

    AssignmentDetail detail(KnowledgeReviewAssignment a) {
        return new AssignmentDetail(a.getId(), a.getRevisionId(), a.getReviewerUserId(),
                drafts.labels(List.of(a.getReviewerUserId())).get(a.getReviewerUserId()), a.getAssignedBy(),
                a.getAssignedAt(), a.getAssignmentReason(), a.getStatus(), a.getVersion(), a.getClosedAt(),
                a.getClosureReason(), a.getReplacesAssignmentId(), a.getClosedBy(),
                drafts.revisionDto(revisions.findById(a.getRevisionId()).orElseThrow(GovernanceException::missing)),
                decisions.findByAssignmentId(a.getId()).map(drafts::decisionDto).orElse(null));
    }
}
