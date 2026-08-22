package ctu.project.DuriCare.device.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.enums.SensorType;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface SensorReadingRepository extends JpaRepository<SensorReading, Long> {
    List<SensorReading> findBySensorZoneCodeAndSensorTypeOrderByRecordAtAsc(
            String zoneCode, SensorType type);

    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtGreaterThanEqualOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant from);

    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtLessThanEqualOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant to);

    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant from, Instant to);

    Optional<SensorReading> findFirstBySensorZoneCodeAndSensorTypeOrderByRecordAtDesc(
            String zoneCode, SensorType type);
}
