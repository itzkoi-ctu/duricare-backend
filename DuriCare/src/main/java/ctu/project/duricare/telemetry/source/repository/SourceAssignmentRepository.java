package ctu.project.duricare.telemetry.source.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import ctu.project.duricare.telemetry.source.entity.SourceAssignment;

public interface SourceAssignmentRepository extends JpaRepository<SourceAssignment, Long> {
    Optional<SourceAssignment> findFirstBySourceStreamIdOrderByVersionDesc(Long sourceStreamId);

    Optional<SourceAssignment> findBySourceStreamIdAndEffectiveToIsNull(Long sourceStreamId);

    @Query("select a from SourceAssignment a, SourceStream s, SourceProvider p where a.sourceStreamId=s.id and s.providerId=p.id and p.adapterKind='MQTT' and p.configRef='legacy-mqtt' and p.retiredAt is null and s.nodeId is null and s.retiredAt is null and a.effectiveTo is null and a.mqttTopic=:topic and a.sensorId=:sensorId")
    List<SourceAssignment> findLegacyMqttRoute(String topic, Long sensorId);

    @Query("select a from SourceAssignment a where a.zoneId=:zoneId order by a.sourceStreamId,a.version")
    List<SourceAssignment> findForZone(Long zoneId, Pageable page);
}
