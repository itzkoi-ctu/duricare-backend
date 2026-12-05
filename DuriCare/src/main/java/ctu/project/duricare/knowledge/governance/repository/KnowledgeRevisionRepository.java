package ctu.project.duricare.knowledge.governance.repository;

import java.util.Collection;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRevision;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;

public interface KnowledgeRevisionRepository extends JpaRepository<KnowledgeSourceRevision, UUID> {
    Page<KnowledgeSourceRevision> findBySourceId(UUID sourceId, Pageable page);

    Page<KnowledgeSourceRevision> findByStatusIn(Collection<RevisionStatus> statuses, Pageable page);
}
