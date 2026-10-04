package ctu.project.DuriCare.device.repository;

import ctu.project.DuriCare.device.entity.CareLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CareLogRepository extends JpaRepository<CareLog, Long> {
    List<CareLog> findByZoneIdOrderByPerformedAtDesc(Long zoneId);

    List<CareLog> findByZone_Farm_IdOrderByPerformedAtDesc(Long farmId);

    @org.springframework.data.jpa.repository.Query("select c.zone.code from CareLog c where c.id = :id")
    java.util.Optional<String> findZoneCodeById(@org.springframework.data.repository.query.Param("id") Long id);
}
