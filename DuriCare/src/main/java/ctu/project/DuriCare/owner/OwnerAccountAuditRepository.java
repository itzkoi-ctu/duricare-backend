package ctu.project.DuriCare.owner;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface OwnerAccountAuditRepository extends JpaRepository<OwnerAccountAudit, Long> {
    Page<OwnerAccountAudit> findByOwnerUserId(Long ownerUserId, Pageable page);
}
