package ctu.project.DuriCare.knowledge.governance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;

import java.util.UUID;

public interface KnowledgeAuditRepository extends JpaRepository<KnowledgeAuditEvent, UUID> {
    Page<KnowledgeAuditEvent> findBySourceId(UUID sourceId, Pageable page);
}
