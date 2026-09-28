package ctu.project.DuriCare.device.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.enums.AlertSource;

public interface AlertRepository extends JpaRepository<Alert, Long> {
    List<Alert> findByZoneIdAndResolvedFalse(Long zoneId);

    @EntityGraph(attributePaths = "zone")
    List<Alert> findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(Long zoneId);

    @EntityGraph(attributePaths = "zone")
    List<Alert> findByResolvedFalseOrderByCreatedAtDesc();

    boolean existsByZoneIdAndSourceAndTypeAndResolvedFalse(Long zoneId, AlertSource source, String type);

    List<Alert> findByZoneIdAndSourceAndTypeAndResolvedFalse(Long zoneId, AlertSource source, String type);

    @EntityGraph(attributePaths = "zone")
    Optional<Alert> findFirstBySourceOrderByCreatedAtDesc(AlertSource source);
}
