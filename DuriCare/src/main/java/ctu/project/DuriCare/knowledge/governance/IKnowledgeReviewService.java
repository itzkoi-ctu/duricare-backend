package ctu.project.DuriCare.knowledge.governance;

import java.util.UUID;

import static ctu.project.DuriCare.knowledge.governance.GovernanceDtos.*;

public interface IKnowledgeReviewService {
    PageResponse<RevisionSummary> submissions(int page, int size, RevisionStatus status);

    PageResponse<ReviewerCandidate> candidates(UUID revisionId, int page, int size);

    AssignmentDetail assign(UUID revisionId, AssignRequest request);

    AssignmentDetail reassign(UUID revisionId, ReassignRequest request);

    PageResponse<AssignmentSummary> assigned(int page, int size, AssignmentStatus status);

    AssignmentDetail review(UUID assignmentId);

    DecisionResponse decide(UUID assignmentId, DecisionRequest request);
}
