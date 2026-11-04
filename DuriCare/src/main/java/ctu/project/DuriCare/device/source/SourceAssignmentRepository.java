package ctu.project.DuriCare.device.source;

import org.springframework.data.jpa.repository.*;

import java.util.Optional;
import java.util.List;

public interface SourceAssignmentRepository extends JpaRepository<SourceAssignment, Long> {
    Optional<SourceAssignment> findFirstBySourceStreamIdOrderByVersionDesc(Long sourceStreamId);

    Optional<SourceAssignment> findBySourceStreamIdAndEffectiveToIsNull(Long sourceStreamId);

    @Query("select a from SourceAssignment a, SourceStream s, SourceProvider p where a.sourceStreamId=s.id and s.providerId=p.id and p.adapterKind='MQTT' and p.configRef='legacy-mqtt' and p.retiredAt is null and s.nodeId is null and s.retiredAt is null and a.effectiveTo is null and a.mqttTopic=:topic and a.sensorId=:sensorId")
    List<SourceAssignment> findLegacyMqttRoute(String topic, Long sensorId);

    @Query("select a from SourceAssignment a where a.zoneId=:zoneId order by a.sourceStreamId,a.version")
    List<SourceAssignment> findForZone(Long zoneId, org.springframework.data.domain.Pageable page);
}
