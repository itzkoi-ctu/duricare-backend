package ctu.project.DuriCare.expert;

import org.springframework.data.repository.Repository;

/**
 * Append-only repository: deliberately has no delete/update API.
 */
public interface ExpertStatusAuditRepository extends Repository<ExpertStatusAudit, Long> {
    ExpertStatusAudit save(ExpertStatusAudit audit);
}
