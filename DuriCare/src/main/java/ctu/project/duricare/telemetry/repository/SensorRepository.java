package ctu.project.duricare.telemetry.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;

@Repository
public interface SensorRepository extends JpaRepository<Sensor, Long> {
    // Dung dung cho luong ingest: 1 zone + 1 type -> dung 1 sensor
    Optional<Sensor> findByZoneCodeAndType(String zoneCode, SensorType type);

    List<Sensor> findByZoneCode(String zoneCode);

    @EntityGraph(attributePaths = "zone")
    List<Sensor> findByZone_Farm_Id(Long farmId);

    @Override
    @EntityGraph(attributePaths = "zone")
    List<Sensor> findAll();
}
