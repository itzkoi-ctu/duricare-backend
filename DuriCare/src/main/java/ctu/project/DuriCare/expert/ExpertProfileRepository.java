package ctu.project.DuriCare.expert;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

import java.util.Optional;

public interface ExpertProfileRepository extends JpaRepository<ExpertProfile, Long> {
    @EntityGraph(attributePaths = "user")
    Optional<ExpertProfile> findByUser_Id(Long userId);

    @Override
    @EntityGraph(attributePaths = {"user", "verifiedBy", "suspendedBy"})
    Optional<ExpertProfile> findById(Long id);

    @Override
    @EntityGraph(attributePaths = {"user", "verifiedBy", "suspendedBy"})
    Page<ExpertProfile> findAll(org.springframework.data.domain.Pageable pageable);
}
