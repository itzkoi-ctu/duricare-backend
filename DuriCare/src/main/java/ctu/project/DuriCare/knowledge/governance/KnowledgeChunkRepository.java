package ctu.project.DuriCare.knowledge.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunkRevision, UUID> {
    List<KnowledgeChunkRevision> findByRevisionIdOrderByPosition(UUID revisionId);
}
