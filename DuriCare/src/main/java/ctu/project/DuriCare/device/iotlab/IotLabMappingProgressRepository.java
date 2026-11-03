package ctu.project.DuriCare.device.iotlab;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IotLabMappingProgressRepository extends JpaRepository<IotLabMappingProgress, Long> {
    interface ZoneCadence {
        Long getZoneId();

        Long getObservedCadenceMillis();
    }

    /**
     * Display metadata only; include disabled mappings too, without changing ingestion eligibility.
     */
    @org.springframework.data.jpa.repository.Query("""
            select m.zone.id as zoneId, max(p.observedCadenceMillis) as observedCadenceMillis
            from IotLabStreamMapping m left join IotLabMappingProgress p on p.mappingId=m.id
            where m.zone.farm.id=:farmId group by m.zone.id
            """)
    java.util.List<ZoneCadence> findObservedCadencesForFarm(Long farmId);
}
