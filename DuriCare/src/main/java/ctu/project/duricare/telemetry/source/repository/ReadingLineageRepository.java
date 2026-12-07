package ctu.project.duricare.telemetry.source.repository;

import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;
import ctu.project.duricare.telemetry.source.entity.SourceAssignment;

/** Lookup is limited to readings already selected by an authorized query. No current-assignment inference. */
public interface ReadingLineageRepository extends Repository<SourceAssignment, Long> {
    @Query("""
            select new ctu.project.duricare.telemetry.source.dto.PublicReadingLineage(
                r.id, a.sourceStreamId, a.id, coalesce(p.displayName,p.code),
                concat(cast(s.sensorType as string), ' #', cast(s.id as string)))
            from SensorReading r join r.sensor sensor join sensor.zone z,
                 SourceAssignment a, SourceStream s, SourceProvider p
            where r.id in :readingIds and r.sourceAssignmentId=a.id and r.sourceStreamId=a.sourceStreamId
              and s.id=a.sourceStreamId and p.id=s.providerId
              and a.sensorId=sensor.id and a.zoneId=z.id and a.farmId=z.farm.id
              and a.sensorType=sensor.type and s.sensorType=sensor.type
            """)
    List<PublicReadingLineage> findPublicLabels(@Param("readingIds") List<Long> readingIds);
}
