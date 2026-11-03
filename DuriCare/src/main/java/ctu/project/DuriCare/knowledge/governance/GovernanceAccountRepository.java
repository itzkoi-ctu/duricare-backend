package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.auth.User;
import ctu.project.DuriCare.expert.ExpertProfile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

import java.util.*;

/**
 * Batch labels and locking queries only; existing auth/profile services remain authoritative.
 */
public interface GovernanceAccountRepository extends org.springframework.data.repository.Repository<User, Long> {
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

    @Query("select ep from ExpertProfile ep where ep.user.enabled=true and ep.user.role=ctu.project.DuriCare.auth.Role.EXPERT and ep.user.farm is null and ep.verificationStatus=ctu.project.DuriCare.expert.VerificationStatus.VERIFIED and ep.user.id<>:owner")
    org.springframework.data.domain.Page<ExpertProfile> candidates(Long owner, org.springframework.data.domain.Pageable page);
}
