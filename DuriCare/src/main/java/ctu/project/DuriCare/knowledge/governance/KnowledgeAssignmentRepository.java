package ctu.project.DuriCare.knowledge.governance;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

import java.util.*;

public interface KnowledgeAssignmentRepository extends JpaRepository<KnowledgeReviewAssignment, UUID> {
    @Query("select a from KnowledgeReviewAssignment a where a.id=:id and (:reviewer is null or (a.reviewerUserId=:reviewer and (a.status=ctu.project.DuriCare.knowledge.governance.AssignmentStatus.ACTIVE or (a.status=ctu.project.DuriCare.knowledge.governance.AssignmentStatus.COMPLETED and exists(select d.id from KnowledgeReviewDecision d where d.assignmentId=a.id)))))")
    Optional<KnowledgeReviewAssignment> visibleReview(UUID id, Long reviewer);

    Optional<KnowledgeReviewAssignment> findByRevisionIdAndStatus(UUID revisionId, AssignmentStatus status);

    Page<KnowledgeReviewAssignment> findByReviewerUserIdAndStatusIn(Long reviewerUserId, Collection<AssignmentStatus> statuses, Pageable page);
}
