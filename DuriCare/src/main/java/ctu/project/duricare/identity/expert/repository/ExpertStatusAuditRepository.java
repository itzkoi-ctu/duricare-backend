package ctu.project.duricare.identity.expert.repository;

import org.springframework.data.repository.Repository;

import ctu.project.duricare.identity.expert.entity.ExpertStatusAudit;

/**
 * Append-only repository: deliberately has no delete/update API.
 */
public interface ExpertStatusAuditRepository extends Repository<ExpertStatusAudit, Long> {
    ExpertStatusAudit save(ExpertStatusAudit audit);
}
