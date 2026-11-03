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
@RequiredArgsConstructor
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

    @Transactional
    public void bind(Long mappingId, Long streamId, long expectedMappingVersion) {
        if (users.getCurrentUser().role() != Role.ADMIN) throw new ForbiddenException();
        if (!properties.metadataEnabled())
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_METADATA_DISABLED");
        schema.requireExpanded();
        var s = streams.lock(streamId).orElseThrow(() -> new ResourceNotFoundException("Source stream not found"));
        var m = mappings.lock(mappingId).orElseThrow(() -> new ResourceNotFoundException("Mapping not found"));
        users.assertZoneIdAccess(m.getZone().getId());
        if (m.getVersion() != expectedMappingVersion || m.getSourceStreamId() != null)
            throw SourceIdentityException.conflict("SOURCE_MAPPING_VERSION_OR_BOUND");
        var p = providers.findById(s.getProviderId()).orElseThrow();
        var n = s.getNodeId() == null ? null : nodes.findById(s.getNodeId()).orElse(null);
        var a = assignments.findBySourceStreamIdAndEffectiveToIsNull(streamId).orElseThrow(() -> SourceIdentityException.conflict("SOURCE_ASSIGNMENT_REQUIRED"));
        var target = sensors.findById(a.getSensorId()).orElseThrow();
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
