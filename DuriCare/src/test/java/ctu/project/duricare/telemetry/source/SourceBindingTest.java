package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IotLabSourceBindingService;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.entity.SourceAssignment;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SourceBindingTest {
    final SourceSchemaCheck schema = mock(SourceSchemaCheck.class);
    final CurrentUserContext users = mock(CurrentUserContext.class);
    final SourceStreamRepository streams = mock(SourceStreamRepository.class);
    final SourceNodeRepository nodes = mock(SourceNodeRepository.class);
    final SourceProviderRepository providers = mock(SourceProviderRepository.class);
    final SourceAssignmentRepository assignments = mock(SourceAssignmentRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final IotLabStreamMappingRepository mappings = mock(IotLabStreamMappingRepository.class);
    final IotLabStreamMapping mapping = new IotLabStreamMapping();
    final SourceAssignment route = new SourceAssignment();
    final SourceProvider provider = new SourceProvider();
    IotLabSourceBindingService service;
    final Instant checkpoint = Instant.parse("2026-10-21T00:00:00Z");

    @BeforeEach
    void fixture() {
        when(users.getCurrentUser())
                .thenReturn(new CurrentUserContext.Identity("TEST@example.invalid", Role.ADMIN, null, false));
        var zone = new Zone();
        zone.setId(1L);
        var sensor = new Sensor();
        sensor.setId(20L);
        sensor.setZone(zone);
        var stream = new SourceStream();
        stream.setId(10L);
        stream.setProviderId(1L);
        stream.setNodeId(2L);
        stream.setExternalId("1001");
        stream.setSensorType(SensorType.TEMPERATURE);
        var node = new SourceNode();
        node.setId(2L);
        node.setKind("STATION");
        node.setExternalId("101");
        provider.setId(1L);
        provider.setAdapterKind("IOTLAB_HTTP");
        provider.setConfigRef("legacy-iotlab");
        mapping.setId(40L);
        mapping.setStreamId(1001L);
        mapping.setStationId(101L);
        mapping.setZone(zone);
        mapping.setVersion(7L);
        mapping.setExpectedSensorId(100L);
        mapping.setSensorType(SensorType.TEMPERATURE);
        mapping.setExpectedUnit("C");
        mapping.setLastResultTime(checkpoint);
        mapping.setPendingFrom(checkpoint);
        mapping.setPendingTo(checkpoint.plusSeconds(60));
        mapping.setLastError("TEST-BLOCKED");
        route.setSensorId(20L);
        route.setExpectedUnit("C");
        route.setExpectedExternalSensorId("100");
        when(streams.lock(10L)).thenReturn(Optional.of(stream));
        when(mappings.lock(40L)).thenReturn(Optional.of(mapping));
        when(providers.findById(1L)).thenReturn(Optional.of(provider));
        when(nodes.findById(2L)).thenReturn(Optional.of(node));
        when(assignments.findBySourceStreamIdAndEffectiveToIsNull(10L)).thenReturn(Optional.of(route));
        when(sensors.findById(20L)).thenReturn(Optional.of(sensor));
        service = new IotLabSourceBindingService(new SourceIdentityProperties(true, false), schema, users, streams,
                nodes, providers, assignments, sensors, mappings);
    }

    @Test
    void bindingPreservesCheckpointPendingRecoveryAndHistory() {
        service.bind(40L, 10L, 7);
        assertThat(mapping.getSourceStreamId()).isEqualTo(10);
        assertThat(mapping.getProviderId()).isEqualTo(1);
        assertThat(mapping.getLastResultTime()).isEqualTo(checkpoint);
        assertThat(mapping.getPendingFrom()).isEqualTo(checkpoint);
        assertThat(mapping.getPendingTo()).isEqualTo(checkpoint.plusSeconds(60));
        assertThat(mapping.getLastError()).isEqualTo("TEST-BLOCKED");
        verify(mappings).saveAndFlush(mapping);
    }

    @Test
    void staleVersionOrExistingBindingCannotRebind() {
        assertThatThrownBy(() -> service.bind(40L, 10L, 6)).hasMessageContaining("SOURCE_MAPPING_VERSION_OR_BOUND");
        mapping.setSourceStreamId(10L);
        assertThatThrownBy(() -> service.bind(40L, 10L, 7)).hasMessageContaining("SOURCE_MAPPING_VERSION_OR_BOUND");
        verify(mappings, never()).saveAndFlush(any());
    }

    @Test
    void missingExpectedSensorRejectsAttestationWithoutNullFailure() {
        mapping.setExpectedSensorId(null);
        route.setExpectedExternalSensorId("100");
        assertThatThrownBy(() -> service.bind(40L, 10L, 7)).hasMessageContaining("SOURCE_MAPPING_ATTESTATION_MISMATCH");
        verify(mappings, never()).saveAndFlush(any());
    }

    @Test
    void absentAssignmentExpectationCannotAttestStaleLegacyValue() {
        route.setExpectedExternalSensorId(null);
        assertThatThrownBy(() -> service.bind(40L, 10L, 7)).hasMessageContaining("SOURCE_MAPPING_ATTESTATION_MISMATCH");
        verify(mappings, never()).saveAndFlush(any());
        mapping.setExpectedSensorId(null);
        service.bind(40L, 10L, 7);
        verify(mappings).saveAndFlush(mapping);
    }

    @Test
    void unverifiedProviderCannotBindOriginalClient() {
        provider.setConfigRef("TEST-other-provider");
        assertThatThrownBy(() -> service.bind(40L, 10L, 7)).hasMessageContaining("SOURCE_MAPPING_ATTESTATION_MISMATCH");
        verify(mappings, never()).saveAndFlush(any());
    }

    @Test
    void ownerAndExpertCannotBind() {
        for (var role : new Role[]{Role.OWNER, Role.EXPERT}) {
            when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST@example.invalid", role,
                    role == Role.OWNER ? 1L : null, false));
            assertThatThrownBy(() -> service.bind(40L, 10L, 7)).isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(streams, mappings);
    }
}
