package ctu.project.DuriCare.knowledge.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface KnowledgeDecisionRepository extends JpaRepository<KnowledgeReviewDecision, UUID> {
    Optional<KnowledgeReviewDecision> findByAssignmentId(UUID assignmentId);

    Optional<KnowledgeReviewDecision> findByRevisionId(UUID revisionId);
}
