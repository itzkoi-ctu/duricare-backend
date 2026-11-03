package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.iotlab.*;
import ctu.project.DuriCare.device.repository.SensorRepository;
import org.junit.jupiter.api.*;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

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
        when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST@example.invalid", Role.ADMIN, null, false));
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
        service = new IotLabSourceBindingService(new SourceIdentityProperties(true, false), schema, users, streams, nodes, providers, assignments, sensors, mappings);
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
            when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST@example.invalid", role, role == Role.OWNER ? 1L : null, false));
            assertThatThrownBy(() -> service.bind(40L, 10L, 7)).isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(streams, mappings);
    }
}
