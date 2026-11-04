package ctu.project.DuriCare.device.iotlab;

import ctu.project.DuriCare.device.source.*;
import ctu.project.DuriCare.device.entity.Sensor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.UUID;

/**
 * Opt-in metadata for explicitly bound mappings; never infers identity from saved readings.
 */
@Service
@RequiredArgsConstructor
public class IotLabAcquisitionBridge {
    private final SourceIdentityProperties properties;
    private final SourceAssignmentRepository assignments;
    private final SourceStreamRepository streams;
    private final SourceNodeRepository nodes;
    private final SourceProviderRepository providers;
    private final IdempotentReadingWriter writer;
    @Qualifier("iotLabClock")
    private final Clock iotLabClock;

    public boolean active(IotLabStreamMapping m) {
        return properties.metadataEnabled() && m.getSourceStreamId() != null;
    }

    public IdempotentReadingWriter.Result write(IotLabStreamMapping m, Sensor sensor, String externalId, double value, Instant time, String unit) {
        var stream = streams.findById(m.getSourceStreamId()).orElseThrow(() -> SourceIdentityException.conflict("SOURCE_STREAM_MISSING"));
        var provider = providers.findById(stream.getProviderId()).orElseThrow();
        var node = stream.getNodeId() == null ? null : nodes.findById(stream.getNodeId()).orElse(null);
        if (!"IOTLAB_HTTP".equals(provider.getAdapterKind()) || !"legacy-iotlab".equals(provider.getConfigRef())
                || !stream.getProviderId().equals(m.getProviderId()) || !stream.getExternalId().equals(m.getStreamId().toString())
                || node == null || node.getRetiredAt() != null || provider.getRetiredAt() != null
                || !"STATION".equals(node.getKind()) || !node.getExternalId().equals(m.getStationId().toString()))
            throw SourceIdentityException.conflict("SOURCE_PROVIDER_OR_MAPPING_UNVERIFIED");
        var route = assignments.findBySourceStreamIdAndEffectiveToIsNull(stream.getId()).orElseThrow(() -> SourceIdentityException.conflict("SOURCE_ASSIGNMENT_DISABLED"));
        if (!route.getSensorId().equals(sensor.getId()) || !route.getZoneId().equals(m.getZone().getId()) || route.getSensorType() != m.getSensorType()
                || !IotLabSourceProjection.matches(route, m))
            throw SourceIdentityException.conflict("SOURCE_MAPPING_DESTINATION_MISMATCH");
        Instant now = iotLabClock.instant();
        return writer.write(new IdempotentReadingWriter.Acquisition(stream.getId(), route.getId(), sensor.getId(), "IOTLAB", externalId, value, time, now, now, UUID.randomUUID(), "PROVIDER_RESULT_TIME", "PROVIDER_AUTH", unit, m.getId(), m.getVersion()));
    }
}
