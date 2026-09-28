package ctu.project.DuriCare.device.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.enums.SensorType;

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

    @Query("SELECT r FROM SensorReading r JOIN FETCH r.sensor s WHERE r.id IN (SELECT MAX(r2.id) FROM SensorReading r2 GROUP BY r2.sensor.id)")
    List<SensorReading> findLatestReadingsPerSensor();

    @Query(value = """
            SELECT s.zone_id AS zone_id,
                   date_trunc('hour', r.record_at) AS t,
                   AVG(r.value) AS v
            FROM sensor_reading r
            JOIN sensor s ON r.sensor_id = s.id
            WHERE s.type = 'SOIL_MOISTURE'
              AND r.record_at >= :since
            GROUP BY s.zone_id, date_trunc('hour', r.record_at)
            ORDER BY s.zone_id, t ASC
            """, nativeQuery = true)
    List<ZoneSoilMoistureTrendProjection> findSoilMoistureHourlyAveragesSince(@org.springframework.data.repository.query.Param("since") Instant since);
}

