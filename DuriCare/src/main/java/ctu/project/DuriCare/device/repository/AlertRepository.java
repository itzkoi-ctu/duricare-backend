package ctu.project.DuriCare.device.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import ctu.project.DuriCare.device.entity.Alert;

public interface AlertRepository extends JpaRepository<Alert, Long>{
        List<Alert> findByZoneIdAndResolvedFalse(Long zoneId);

        @EntityGraph(attributePaths = "zone")
        List<Alert> findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(Long zoneId);

        @EntityGraph(attributePaths = "zone")
        List<Alert> findByResolvedFalseOrderByCreatedAtDesc();

}
