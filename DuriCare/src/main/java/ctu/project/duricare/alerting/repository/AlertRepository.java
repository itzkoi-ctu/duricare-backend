package ctu.project.duricare.alerting.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;

public interface AlertRepository extends JpaRepository<Alert, Long> {
    List<Alert> findByZoneIdAndResolvedFalse(Long zoneId);

    @EntityGraph(attributePaths = "zone")
    List<Alert> findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(Long zoneId);

    @EntityGraph(attributePaths = "zone")
    List<Alert> findByResolvedFalseOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "zone")
    List<Alert> findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(Long farmId);

    @EntityGraph(attributePaths = "zone")
    Optional<Alert> findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(Long farmId, AlertSource source);

    boolean existsByZoneIdAndSourceAndTypeAndResolvedFalse(Long zoneId, AlertSource source, String type);

    List<Alert> findByZoneIdAndSourceAndTypeAndResolvedFalse(Long zoneId, AlertSource source, String type);

    @EntityGraph(attributePaths = "zone")
    Optional<Alert> findFirstBySourceOrderByCreatedAtDesc(AlertSource source);
}
