package ctu.project.duricare.care.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.care.entity.CareLog;
import ctu.project.duricare.care.service.CareLogZoneLookup;

@Repository
public interface CareLogRepository extends CareLogZoneLookup, JpaRepository<CareLog, Long> {
    List<CareLog> findByZoneIdOrderByPerformedAtDesc(Long zoneId);

    List<CareLog> findByZone_Farm_IdOrderByPerformedAtDesc(Long farmId);

    @Query("select c.zone.code from CareLog c where c.id = :id")
    Optional<String> findZoneCodeById(@Param("id") Long id);
}
