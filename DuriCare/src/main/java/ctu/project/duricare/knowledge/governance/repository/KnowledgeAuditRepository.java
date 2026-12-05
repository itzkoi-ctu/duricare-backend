package ctu.project.duricare.knowledge.governance.repository;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.knowledge.governance.entity.KnowledgeAuditEvent;

public interface KnowledgeAuditRepository extends JpaRepository<KnowledgeAuditEvent, UUID> {
    Page<KnowledgeAuditEvent> findBySourceId(UUID sourceId, Pageable page);
}
