package ctu.project.duricare.knowledge.governance.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewDecision;

public interface KnowledgeDecisionRepository extends JpaRepository<KnowledgeReviewDecision, UUID> {
    Optional<KnowledgeReviewDecision> findByAssignmentId(UUID assignmentId);

    Optional<KnowledgeReviewDecision> findByRevisionId(UUID revisionId);
}
