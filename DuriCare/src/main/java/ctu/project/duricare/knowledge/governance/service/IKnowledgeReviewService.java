package ctu.project.duricare.knowledge.governance.service;

import java.util.UUID;

import ctu.project.duricare.knowledge.governance.entity.AssignmentStatus;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentDetail;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentSummary;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.PageResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ReassignRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ReviewerCandidate;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionSummary;

public interface IKnowledgeReviewService {
    PageResponse<RevisionSummary> submissions(int page, int size, RevisionStatus status);

    PageResponse<ReviewerCandidate> candidates(UUID revisionId, int page, int size);

    AssignmentDetail assign(UUID revisionId, AssignRequest request);

    AssignmentDetail reassign(UUID revisionId, ReassignRequest request);

    PageResponse<AssignmentSummary> assigned(int page, int size, AssignmentStatus status);

    AssignmentDetail review(UUID assignmentId);

    DecisionResponse decide(UUID assignmentId, DecisionRequest request);
}
