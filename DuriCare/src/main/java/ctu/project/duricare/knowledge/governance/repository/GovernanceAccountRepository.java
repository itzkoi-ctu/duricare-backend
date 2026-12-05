package ctu.project.duricare.knowledge.governance.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.expert.entity.ExpertProfile;

/**
 * Batch labels and locking queries only; existing auth/profile services remain authoritative.
 */
public interface GovernanceAccountRepository extends Repository<User, Long> {
    interface Label {
        Long getId();

        String getName();
    }

    @Query("select u.id as id, ep.fullName as name from User u left join ExpertProfile ep on ep.user.id=u.id where u.id in :ids")
    List<Label> labels(Collection<Long> ids);

    @Query("select ep from ExpertProfile ep where ep.user.id=:id")
    Optional<ExpertProfile> profile(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ep from ExpertProfile ep where ep.user.id=:id")
    Optional<ExpertProfile> lockProfile(Long id);

    @Query("select ep from ExpertProfile ep where ep.user.enabled=true and ep.user.role=ctu.project.duricare.identity.entity.Role.EXPERT and ep.user.farm is null and ep.verificationStatus=ctu.project.duricare.identity.expert.entity.VerificationStatus.VERIFIED and ep.user.id<>:owner")
    Page<ExpertProfile> candidates(Long owner, Pageable page);
}
