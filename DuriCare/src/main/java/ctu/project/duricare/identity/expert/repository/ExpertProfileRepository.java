package ctu.project.duricare.identity.expert.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.identity.expert.entity.ExpertProfile;

public interface ExpertProfileRepository extends JpaRepository<ExpertProfile, Long> {
    @EntityGraph(attributePaths = "user")
    Optional<ExpertProfile> findByUser_Id(Long userId);

    @Override
    @EntityGraph(attributePaths = {"user", "verifiedBy", "suspendedBy"})
    Optional<ExpertProfile> findById(Long id);

    @Override
    @EntityGraph(attributePaths = {"user", "verifiedBy", "suspendedBy"})
    Page<ExpertProfile> findAll(Pageable pageable);
}
