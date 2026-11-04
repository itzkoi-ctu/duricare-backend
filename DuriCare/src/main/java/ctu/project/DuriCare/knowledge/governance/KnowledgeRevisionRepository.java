package ctu.project.DuriCare.knowledge.governance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;

import java.util.UUID;

public interface KnowledgeRevisionRepository extends JpaRepository<KnowledgeSourceRevision, UUID> {
    Page<KnowledgeSourceRevision> findBySourceId(UUID sourceId, Pageable page);

    Page<KnowledgeSourceRevision> findByStatusIn(java.util.Collection<RevisionStatus> statuses, Pageable page);
}
