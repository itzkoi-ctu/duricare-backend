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
    default List<SensorReading> findSourceHistory(String zoneCode, SensorType type, Long streamId, Instant from, Instant to, org.springframework.data.domain.Pageable page) {
        if (from != null && to != null) return findSourceHistoryBetween(zoneCode, type, streamId, from, to, page);
        if (from != null) return findSourceHistoryFrom(zoneCode, type, streamId, from, page);
        if (to != null) return findSourceHistoryTo(zoneCode, type, streamId, to, page);
        return findSourceHistoryAll(zoneCode, type, streamId, page);
    }

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and (:streamId is null or r.sourceStreamId=:streamId) order by r.recordAt asc,r.id asc")
    List<SensorReading> findSourceHistoryAll(String zoneCode, SensorType type, Long streamId, org.springframework.data.domain.Pageable page);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and (:streamId is null or r.sourceStreamId=:streamId) and r.recordAt>=:from order by r.recordAt asc,r.id asc")
    List<SensorReading> findSourceHistoryFrom(String zoneCode, SensorType type, Long streamId, Instant from, org.springframework.data.domain.Pageable page);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and (:streamId is null or r.sourceStreamId=:streamId) and r.recordAt<=:to order by r.recordAt asc,r.id asc")
    List<SensorReading> findSourceHistoryTo(String zoneCode, SensorType type, Long streamId, Instant to, org.springframework.data.domain.Pageable page);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and (:streamId is null or r.sourceStreamId=:streamId) and r.recordAt between :from and :to order by r.recordAt asc,r.id asc")
    List<SensorReading> findSourceHistoryBetween(String zoneCode, SensorType type, Long streamId, Instant from, Instant to, org.springframework.data.domain.Pageable page);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and (:streamId is null or r.sourceStreamId=:streamId) order by r.recordAt desc,r.id desc")
    List<SensorReading> findSourceLatest(String zoneCode, SensorType type, Long streamId, org.springframework.data.domain.Pageable page);

    @Query("select r from SensorReading r join fetch r.sensor s where r.id=:id and s.zone.code=:zoneCode")
    Optional<SensorReading> findEvidenceReading(Long id, String zoneCode);

    // API-only bounded queries. Fetching the to-one sensor keeps DTO mapping independent of OSIV.
    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type order by r.recordAt asc, r.id asc")
    List<SensorReading> findApiHistory(String zoneCode, SensorType type, org.springframework.data.domain.Pageable pageable);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and r.recordAt>=:from order by r.recordAt asc, r.id asc")
    List<SensorReading> findApiHistoryFrom(String zoneCode, SensorType type, Instant from, org.springframework.data.domain.Pageable pageable);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and r.recordAt<=:to order by r.recordAt asc, r.id asc")
    List<SensorReading> findApiHistoryTo(String zoneCode, SensorType type, Instant to, org.springframework.data.domain.Pageable pageable);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type=:type and r.recordAt between :from and :to order by r.recordAt asc, r.id asc")
    List<SensorReading> findApiHistoryBetween(String zoneCode, SensorType type, Instant from, Instant to, org.springframework.data.domain.Pageable pageable);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type in :types and not exists (select 1 from SensorReading x where x.sensor.id=s.id and (x.recordAt>r.recordAt or (x.recordAt=r.recordAt and x.id>r.id)))")
    List<SensorReading> findLatestForZoneTypes(String zoneCode, List<SensorType> types);

    @Query("select r from SensorReading r join fetch r.sensor s where s.zone.code=:zoneCode and s.type in :types and r.recordAt between :from and :to order by r.recordAt, r.id")
    List<SensorReading> findHistoryForZoneTypes(String zoneCode, List<SensorType> types, Instant from, Instant to);

    boolean existsBySourceAndExternalId(String source, String externalId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"sensor", "sensor.zone"})
    Optional<SensorReading> findBySourceAndExternalId(String source, String externalId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"sensor", "sensor.zone"})
    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type and r.source='IOTLAB' and r.recordAt=:at order by r.id desc limit 1")
    Optional<SensorReading> findIoTCheckpointReading(String zoneCode, SensorType type, Instant at);

    @Query("select r from SensorReading r where r.sensor.id=:sensorId order by r.recordAt desc, r.id desc")
    List<SensorReading> findRecentForSensor(Long sensorId, org.springframework.data.domain.Pageable pageable);

    // Source is provenance; all zone readings participate in normal queries.
    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type order by r.recordAt asc")
    List<SensorReading> findBySensorZoneCodeAndSensorTypeOrderByRecordAtAsc(
            String zoneCode, SensorType type);

    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type and r.recordAt>=:from order by r.recordAt asc")
    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtGreaterThanEqualOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant from);

    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type and r.recordAt<=:to order by r.recordAt asc")
    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtLessThanEqualOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant to);

    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type and r.recordAt between :from and :to order by r.recordAt asc")
    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant from, Instant to);

    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type and r.recordAt between :from and :to order by r.recordAt asc")
    List<SensorReading> findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(
            String zoneCode, SensorType type, Instant from, Instant to, org.springframework.data.domain.Pageable pageable);

    @Query("select r from SensorReading r where r.sensor.zone.code=:zoneCode and r.sensor.type=:type order by r.recordAt desc, r.id desc limit 1")
    Optional<SensorReading> findFirstBySensorZoneCodeAndSensorTypeOrderByRecordAtDesc(
            String zoneCode, SensorType type);

    @Query("SELECT r FROM SensorReading r JOIN FETCH r.sensor s WHERE NOT EXISTS (SELECT 1 FROM SensorReading r2 WHERE r2.sensor.id=r.sensor.id AND (r2.recordAt>r.recordAt OR (r2.recordAt=r.recordAt AND r2.id>r.id)))")
    List<SensorReading> findLatestReadingsPerSensor();

    @Query("SELECT r FROM SensorReading r JOIN FETCH r.sensor s WHERE s.zone.farm.id = :farmId AND NOT EXISTS (SELECT 1 FROM SensorReading r2 WHERE r2.sensor.id=r.sensor.id AND (r2.recordAt>r.recordAt OR (r2.recordAt=r.recordAt AND r2.id>r.id)))")
    List<SensorReading> findLatestReadingsForFarm(@org.springframework.data.repository.query.Param("farmId") Long farmId);

    @Query(value = """
            SELECT s.zone_id AS zone_id, date_trunc('hour', r.record_at) AS t, AVG(r.value) AS v
            FROM {h-schema}sensor_reading r JOIN {h-schema}sensor s ON r.sensor_id = s.id JOIN {h-schema}zone z ON s.zone_id = z.id
            WHERE z.farm_id = :farmId AND s.type = 'SOIL_MOISTURE' AND r.record_at >= :since
            GROUP BY s.zone_id, date_trunc('hour', r.record_at) ORDER BY s.zone_id, t ASC
            """, nativeQuery = true)
    List<ZoneSoilMoistureTrendProjection> findSoilMoistureHourlyAveragesForFarm(
            @org.springframework.data.repository.query.Param("farmId") Long farmId,
            @org.springframework.data.repository.query.Param("since") Instant since);

    @Query(value = """
            SELECT s.zone_id AS zone_id,
                   date_trunc('hour', r.record_at) AS t,
                   AVG(r.value) AS v
            FROM {h-schema}sensor_reading r
            JOIN {h-schema}sensor s ON r.sensor_id = s.id
            WHERE s.type = 'SOIL_MOISTURE'
              AND r.record_at >= :since
            GROUP BY s.zone_id, date_trunc('hour', r.record_at)
            ORDER BY s.zone_id, t ASC
            """, nativeQuery = true)
    List<ZoneSoilMoistureTrendProjection> findSoilMoistureHourlyAveragesSince(@org.springframework.data.repository.query.Param("since") Instant since);
}
