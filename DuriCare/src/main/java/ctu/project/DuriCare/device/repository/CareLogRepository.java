package ctu.project.DuriCare.device.repository;

import ctu.project.DuriCare.device.entity.CareLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CareLogRepository extends JpaRepository<CareLog, Long> {
    List<CareLog> findByZoneIdOrderByPerformedAtDesc(Long zoneId);
}
