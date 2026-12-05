package ctu.project.duricare.knowledge.governance.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.knowledge.governance.entity.KnowledgeChunkRevision;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunkRevision, UUID> {
    List<KnowledgeChunkRevision> findByRevisionIdOrderByPosition(UUID revisionId);
}
