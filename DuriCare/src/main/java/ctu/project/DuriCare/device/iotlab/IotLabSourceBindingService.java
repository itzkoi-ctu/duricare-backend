package ctu.project.DuriCare.device.iotlab;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.source.*;
import ctu.project.DuriCare.device.repository.SensorRepository;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;

/**
 * ADMIN explicitly attests current configuration only. No reading or checkpoint backfill.
 */
@Service
public class IotLabSourceBindingService {
    private final SourceIdentityProperties properties;
    private final SourceSchemaCheck schema;
    private final CurrentUserContext users;
    private final SourceStreamRepository streams;
    private final SourceNodeRepository nodes;
    private final SourceProviderRepository providers;
    private final SourceAssignmentRepository assignments;
    private final SensorRepository sensors;
    private final IotLabStreamMappingRepository mappings;

    private final ZoneSourceRoutingCoordinator coordination;
    public IotLabSourceBindingService(SourceIdentityProperties properties, SourceSchemaCheck schema, CurrentUserContext users, SourceStreamRepository streams, SourceNodeRepository nodes, SourceProviderRepository providers, SourceAssignmentRepository assignments, SensorRepository sensors, IotLabStreamMappingRepository mappings) {this(properties, schema, users, streams, nodes, providers, assignments, sensors, mappings,null);}
    @org.springframework.beans.factory.annotation.Autowired
    public IotLabSourceBindingService(SourceIdentityProperties properties, SourceSchemaCheck schema, CurrentUserContext users, SourceStreamRepository streams, SourceNodeRepository nodes, SourceProviderRepository providers, SourceAssignmentRepository assignments, SensorRepository sensors, IotLabStreamMappingRepository mappings, ZoneSourceRoutingCoordinator coordination) {
        this.properties=properties;
        this.schema=schema;
        this.users=users;
        this.streams=streams;
        this.nodes=nodes;
        this.providers=providers;
        this.assignments=assignments;
        this.sensors=sensors;
        this.mappings=mappings;
        this.coordination=coordination;
    }

    @Transactional(timeout=10, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void bind(Long mappingId, Long streamId, long expectedMappingVersion) {
        bindInternal(mappingId,streamId,expectedMappingVersion,null);
    }

    /** Internal composition only: the source operation already holds the complete lock set. */
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY,
            isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED,timeout=10)
    public void bindPrepared(Long mappingId,Long streamId,long expectedMappingVersion,ZoneSourceRoutingCoordinator.Locked locked) {
        if(coordination==null||!coordination.enabled())throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE,"SOURCE_METADATA_DISABLED");
        coordination.requireBindingLocks(locked,streamId,mappingId);
        bindInternal(mappingId,streamId,expectedMappingVersion,locked);
    }

    private void bindInternal(Long mappingId,Long streamId,long expectedMappingVersion,ZoneSourceRoutingCoordinator.Locked locked) {
        if (users.getCurrentUser().role() != Role.ADMIN) throw new ForbiddenException();
        if (!properties.metadataEnabled())
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_METADATA_DISABLED");
        schema.requireExpanded();
        if (locked==null && coordination!=null && coordination.enabled()) coordination.lock(java.util.List.of(streamId),null,mappingId);
        var s = locked==null ? streams.lock(streamId).orElseThrow(() -> new ResourceNotFoundException("Source stream not found"))
                : coordination.refreshed(SourceStream.class,streamId);
        var m = locked==null ? mappings.lock(mappingId).orElseThrow(() -> new ResourceNotFoundException("Mapping not found"))
                : coordination.refreshed(IotLabStreamMapping.class,mappingId);
        if (locked==null && coordination!=null && coordination.enabled()) {coordination.refresh(s);coordination.refresh(m);}
        users.assertZoneIdAccess(m.getZone().getId());
        if (m.getVersion() != expectedMappingVersion || m.getSourceStreamId() != null)
            throw SourceIdentityException.conflict("SOURCE_MAPPING_VERSION_OR_BOUND");
        var p = providers.findById(s.getProviderId()).orElseThrow();
        var n = s.getNodeId() == null ? null : nodes.findById(s.getNodeId()).orElse(null);
        var a = assignments.findBySourceStreamIdAndEffectiveToIsNull(streamId).orElseThrow(() -> SourceIdentityException.conflict("SOURCE_ASSIGNMENT_REQUIRED"));
        if (coordination!=null && coordination.enabled()) {coordination.refresh(p);if(n!=null)coordination.refresh(n);coordination.refresh(a);}
        var target = sensors.findById(a.getSensorId()).orElseThrow();
        if (coordination!=null && coordination.enabled()) coordination.refresh(target);
        if (!"IOTLAB_HTTP".equals(p.getAdapterKind()) || !"legacy-iotlab".equals(p.getConfigRef()) || p.getRetiredAt() != null || s.getRetiredAt() != null
                || n == null || !"STATION".equals(n.getKind()) || n.getRetiredAt() != null
                || !n.getExternalId().equals(m.getStationId().toString()) || !s.getExternalId().equals(m.getStreamId().toString())
                || !target.getZone().getId().equals(m.getZone().getId()) || s.getSensorType() != m.getSensorType()
                || !IotLabSourceProjection.matches(a, m))
            throw SourceIdentityException.conflict("SOURCE_MAPPING_ATTESTATION_MISMATCH");
        m.setProviderId(s.getProviderId());
        m.setSourceStreamId(streamId);
        mappings.saveAndFlush(m);
    }
}
