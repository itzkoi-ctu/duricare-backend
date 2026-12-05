package ctu.project.duricare.knowledge.governance.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import ctu.project.duricare.knowledge.governance.entity.AssignmentStatus;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewAssignment;

public interface KnowledgeAssignmentRepository extends JpaRepository<KnowledgeReviewAssignment, UUID> {
    @Query("select a from KnowledgeReviewAssignment a where a.id=:id and (:reviewer is null or (a.reviewerUserId=:reviewer and (a.status=ctu.project.duricare.knowledge.governance.entity.AssignmentStatus.ACTIVE or (a.status=ctu.project.duricare.knowledge.governance.entity.AssignmentStatus.COMPLETED and exists(select d.id from KnowledgeReviewDecision d where d.assignmentId=a.id)))))")
    Optional<KnowledgeReviewAssignment> visibleReview(UUID id, Long reviewer);

    Optional<KnowledgeReviewAssignment> findByRevisionIdAndStatus(UUID revisionId, AssignmentStatus status);

    Page<KnowledgeReviewAssignment> findByReviewerUserIdAndStatusIn(Long reviewerUserId,
            Collection<AssignmentStatus> statuses, Pageable page);
}
