package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.repository.SensorRepository;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;

import java.time.Clock;

@Service
@Transactional(timeout=10, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
public class SourceRoutingService implements ISourceRoutingService {
    private final SourceStreamRepository streams;
    private final SourceAssignmentRepository assignments;
    private final SourceProviderRepository providers;
    private final SourceNodeRepository nodes;
    private final SensorRepository sensors;
    private final CurrentUserContext users;
    private final UserRepository accounts;
    private final SourceSchemaCheck schema;
    private final SourceIdentityProperties properties;
    private final ctu.project.DuriCare.device.iotlab.IotLabStreamMappingRepository mappings;
    private final ctu.project.DuriCare.device.mqtt.MqttRoutingValidator mqttTopics;
    @Qualifier("iotLabClock")
    private final Clock iotLabClock;

    private final ZoneSourceRoutingCoordinator coordination;
    public SourceRoutingService(SourceStreamRepository streams, SourceAssignmentRepository assignments, SourceProviderRepository providers, SourceNodeRepository nodes, SensorRepository sensors, CurrentUserContext users, UserRepository accounts, SourceSchemaCheck schema, SourceIdentityProperties properties, ctu.project.DuriCare.device.iotlab.IotLabStreamMappingRepository mappings, ctu.project.DuriCare.device.mqtt.MqttRoutingValidator mqttTopics, Clock iotLabClock) {
        this(streams, assignments, providers, nodes, sensors, users, accounts, schema, properties, mappings, mqttTopics, iotLabClock,null);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public SourceRoutingService(SourceStreamRepository streams, SourceAssignmentRepository assignments, SourceProviderRepository providers, SourceNodeRepository nodes, SensorRepository sensors, CurrentUserContext users, UserRepository accounts, SourceSchemaCheck schema, SourceIdentityProperties properties, ctu.project.DuriCare.device.iotlab.IotLabStreamMappingRepository mappings, ctu.project.DuriCare.device.mqtt.MqttRoutingValidator mqttTopics, @Qualifier("iotLabClock") Clock iotLabClock, ZoneSourceRoutingCoordinator coordination) {
        this.streams=streams;
        this.assignments=assignments;
        this.providers=providers;
        this.nodes=nodes;
        this.sensors=sensors;
        this.users=users;
        this.accounts=accounts;
        this.schema=schema;
        this.properties=properties;
        this.mappings=mappings;
        this.mqttTopics=mqttTopics;
        this.iotLabClock=iotLabClock;
        this.coordination=coordination;
    }

    private SourceStream lock(Long id, ZoneSourceRoutingCoordinator.Locked locked) {
        if (users.getCurrentUser().role() != Role.ADMIN) throw new ForbiddenException();
        if (!properties.metadataEnabled())
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_METADATA_DISABLED");
        schema.requireExpanded();
        if(locked!=null&&!locked.streams().contains(id))throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
        var s = locked==null ? streams.lock(id).orElseThrow(() -> new ResourceNotFoundException("Source stream not found"))
                : coordination.refreshed(SourceStream.class,id);
        if (s.getRetiredAt() != null) throw SourceIdentityException.conflict("SOURCE_STREAM_RETIRED");
        return s;
    }

    public SourceDtos.AssignmentResponse assign(Long id, SourceDtos.AssignmentRequest r) {
        if (coordination!=null && coordination.enabled()) {
            var locked=coordination.lock(java.util.List.of(id),r.sensorId(),null);
            return assignPrepared(id,r,locked,null);
        }
        return assignInternal(id,r,null,null);
    }

    SourceDtos.AssignmentResponse assignPrepared(Long id, SourceDtos.AssignmentRequest r, ZoneSourceRoutingCoordinator.Locked locked, java.time.Instant switchAt) {
        locked.covers(id,r.sensorId());
        return assignInternal(id,r,locked,switchAt);
    }

    private SourceDtos.AssignmentResponse assignInternal(Long id, SourceDtos.AssignmentRequest r, ZoneSourceRoutingCoordinator.Locked locked, java.time.Instant switchAt) {
        var s = lock(id,locked);
        if (s.getNodeId()!=null) {
            var node=locked==null ? nodes.lockForAssignment(s.getNodeId()).orElseThrow(() -> SourceIdentityException.conflict("SOURCE_NODE_RETIRED"))
                    : coordination.refreshed(SourceNode.class,s.getNodeId());
            if (node.getRetiredAt()!=null || !java.util.Objects.equals(node.getProviderId(),s.getProviderId()))
                throw SourceIdentityException.conflict("SOURCE_NODE_RETIRED");
        }
        SourceRegistryService.identifier(r.reason(), 1000);
        var sensor = locked==null ? sensors.findById(r.sensorId()).orElseThrow(() -> new ResourceNotFoundException("Sensor not found"))
                : coordination.refreshed(ctu.project.DuriCare.device.entity.Sensor.class,r.sensorId());
        if (sensor.getZone() == null || sensor.getZone().getFarm() == null || sensor.getType() != s.getSensorType())
            throw SourceIdentityException.conflict("SOURCE_TARGET_MISMATCH");
        users.assertZoneIdAccess(sensor.getZone().getId());
        var previous = assignments.findFirstBySourceStreamIdOrderByVersionDesc(id).orElse(null);
        if (locked!=null && previous!=null) coordination.refresh(previous);
        long version = previous == null ? 0 : previous.getVersion();
        if (r.expectedVersion() == null || r.expectedVersion() != version)
            throw SourceIdentityException.conflict("SOURCE_ASSIGNMENT_VERSION");
        var provider = locked==null ? providers.findById(s.getProviderId()).orElseThrow()
                : coordination.refreshed(SourceProvider.class,s.getProviderId());
        if (provider.getRetiredAt() != null) throw SourceIdentityException.conflict("SOURCE_PROVIDER_RETIRED");
        boolean iotlab = provider.getAdapterKind().equals("IOTLAB_HTTP");
        if (iotlab)
            ctu.project.DuriCare.device.iotlab.IotLabSourceProjection.expectedSensorId(r.expectedExternalSensorId());
        if (provider.getAdapterKind().equals("MQTT")) {
            if (Boolean.TRUE.equals(r.reactivatePolling()))
                throw SourceIdentityException.conflict("SOURCE_REACTIVATION_TRANSPORT_INVALID");
            SourceRegistryService.topic(mqttTopics, r.mqttTopic(), sensor.getZone().getCode());
            if (s.getNodeId() == null && !s.getExternalNamespace().equals("TOPIC:" + r.mqttTopic()))
                throw SourceIdentityException.conflict("SOURCE_TOPIC_STREAM_MISMATCH");
        } else if (r.mqttTopic() != null) throw SourceIdentityException.conflict("SOURCE_TRANSPORT_MISMATCH");
        if (sensor.getUnit() != null && r.expectedUnit() != null && !sensor.getUnit().equals(r.expectedUnit()))
            throw SourceIdentityException.conflict("SOURCE_UNIT_MISMATCH");
        if (locked!=null) coordination.mqttAdmission(s,sensor.getId(),r.mqttTopic());
        if (previous != null) users.assertZoneIdAccess(previous.getZoneId());
        if (previous != null && previous.getEffectiveTo() == null
                && previous.getSensorId().equals(sensor.getId())
                && java.util.Objects.equals(previous.getExpectedUnit(), r.expectedUnit())
                && java.util.Objects.equals(previous.getExpectedExternalSensorId(), r.expectedExternalSensorId())
                && java.util.Objects.equals(previous.getMqttTopic(), r.mqttTopic())) {
            project(id, previous, sensor, Boolean.TRUE.equals(r.reactivatePolling()));
            return SourceDtos.dto(previous);
        }
        if (version==Long.MAX_VALUE) throw SourceIdentityException.conflict("SOURCE_ASSIGNMENT_VERSION_EXHAUSTED");
        var now = switchAt!=null ? switchAt : locked!=null ? coordination.now() : iotLabClock.instant();
        if (previous != null) {
            if (!now.isAfter(previous.getEffectiveFrom()))
                throw SourceIdentityException.conflict("SOURCE_ASSIGNMENT_TIME");
            if (previous.getEffectiveTo() == null) {
                previous.setEffectiveTo(now);
                assignments.saveAndFlush(previous);
            }
        }
        var a = new SourceAssignment();
        a.setSourceStreamId(id);
        a.setVersion(version + 1);
        a.setSensorId(sensor.getId());
        a.setZoneId(sensor.getZone().getId());
        a.setFarmId(sensor.getZone().getFarm().getId());
        a.setSensorType(sensor.getType());
        a.setEffectiveFrom(now);
        a.setExpectedUnit(r.expectedUnit());
        a.setExpectedExternalSensorId(r.expectedExternalSensorId());
        a.setMqttTopic(r.mqttTopic());
        a.setReason(r.reason());
        a.setSupersedesId(previous == null ? null : previous.getId());
        a.setCreatedBy(accounts.findByEmail(users.getCurrentUser().email()).map(User::getId).orElseThrow(ForbiddenException::new));
        var saved = assignments.saveAndFlush(a);
        project(id, a, sensor, Boolean.TRUE.equals(r.reactivatePolling()));
        return SourceDtos.dto(saved);
    }

    private void project(Long id, SourceAssignment a, ctu.project.DuriCare.device.entity.Sensor sensor, boolean reactivate) {
        mappings.findBySourceStreamId(id).ifPresent(m -> {
            if (coordination!=null && coordination.enabled()) coordination.refresh(m);
            m.setZone(sensor.getZone());
            m.setSensorType(sensor.getType());
            m.setExpectedUnit(a.getExpectedUnit());
            // A full assignment replacement treats omitted/null expectation as explicitly absent.
            m.setExpectedSensorId(ctu.project.DuriCare.device.iotlab.IotLabSourceProjection.expectedSensorId(a.getExpectedExternalSensorId()));
            if (reactivate) m.setEnabled(true);
            mappings.saveAndFlush(m);
        });
    }

    public void disable(Long id, long expectedVersion) {
        if (coordination!=null && coordination.enabled()) {
            var locked=coordination.lock(java.util.List.of(id),null,null);
            disablePrepared(id,expectedVersion,locked,null);
            return;
        }
        disableInternal(id,expectedVersion,null,null);
    }

    void disablePrepared(Long id,long expectedVersion,ZoneSourceRoutingCoordinator.Locked locked,java.time.Instant switchAt) {
        if (!locked.streams().contains(id)) throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
        disableInternal(id,expectedVersion,locked,switchAt);
    }

    private void disableInternal(Long id,long expectedVersion,ZoneSourceRoutingCoordinator.Locked locked,java.time.Instant switchAt) {
        if (locked==null) lock(id,null);
        else {
            if (users.getCurrentUser().role()!=Role.ADMIN) throw new ForbiddenException();
            if (!properties.metadataEnabled()) throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE,"SOURCE_METADATA_DISABLED");
            schema.requireExpanded();
        }
        var a = assignments.findBySourceStreamIdAndEffectiveToIsNull(id).orElseThrow(() -> SourceIdentityException.conflict("SOURCE_ASSIGNMENT_DISABLED"));
        if (locked!=null) {coordination.refresh(a);locked.covers(id,a.getSensorId());}
        var now=switchAt!=null ? switchAt : locked!=null ? coordination.now() : iotLabClock.instant();
        users.assertZoneIdAccess(a.getZoneId());
        if (a.getVersion() != expectedVersion || !now.isAfter(a.getEffectiveFrom()))
            throw SourceIdentityException.conflict("SOURCE_ASSIGNMENT_VERSION");
        a.setEffectiveTo(now);
        assignments.saveAndFlush(a);
        mappings.findBySourceStreamId(id).ifPresent(m -> {
            if (locked!=null) coordination.refresh(m);
            m.setEnabled(false);
            mappings.saveAndFlush(m);
        });
    }
}
