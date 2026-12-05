package ctu.project.duricare.telemetry.iotlab.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;

public interface IotLabMappingProgressRepository extends JpaRepository<IotLabMappingProgress, Long> {
    interface ZoneCadence {
        Long getZoneId();

        Long getObservedCadenceMillis();
    }

    /**
     * Display metadata only; include disabled mappings too, without changing ingestion eligibility.
     */
    @Query("""
            select m.zone.id as zoneId, max(p.observedCadenceMillis) as observedCadenceMillis
            from IotLabStreamMapping m left join IotLabMappingProgress p on p.mappingId=m.id
            where m.zone.farm.id=:farmId group by m.zone.id
            """)
    List<ZoneCadence> findObservedCadencesForFarm(Long farmId);
}
