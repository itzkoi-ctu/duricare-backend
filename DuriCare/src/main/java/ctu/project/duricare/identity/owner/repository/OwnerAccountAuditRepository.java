package ctu.project.duricare.identity.owner.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.identity.owner.entity.OwnerAccountAudit;

public interface OwnerAccountAuditRepository extends JpaRepository<OwnerAccountAudit, Long> {
    Page<OwnerAccountAudit> findByOwnerUserId(Long ownerUserId, Pageable page);
}
