package ctu.project.duricare.telemetry.source;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.service.IotLabAcquisitionBridge;
import ctu.project.duricare.telemetry.mqtt.service.MqttIdentityAdapter;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.entity.SourceAssignment;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Transport adapters only; no HTTP client, broker, credentials or external service.
 */
class AcquisitionAdapterTest {
    final SourceAssignmentRepository assignments = mock(SourceAssignmentRepository.class);
    final SourceStreamRepository streams = mock(SourceStreamRepository.class);
    final SourceNodeRepository nodes = mock(SourceNodeRepository.class);
    final SourceProviderRepository providers = mock(SourceProviderRepository.class);
    final IdempotentReadingWriter writer = mock(IdempotentReadingWriter.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final Instant now = Instant.parse("2026-10-22T00:00:00Z");
    final Instant observed = now.minusSeconds(120);
    final Sensor sensor = new Sensor();
    final SourceAssignment route = new SourceAssignment();
    final SourceStream stream = new SourceStream();
    final SourceNode node = new SourceNode();
    final SourceProvider provider = new SourceProvider();
    final IotLabStreamMapping mapping = new IotLabStreamMapping();
    IotLabAcquisitionBridge bridge;
    MqttIdentityAdapter mqtt;

    @BeforeEach
    void fixture() {
        var zone = new Zone();
        zone.setId(1L);
        zone.setCode("TEST-A");
        sensor.setId(20L);
        sensor.setZone(zone);
        sensor.setType(SensorType.TEMPERATURE);
        sensor.setUnit("C");
        route.setId(30L);
        route.setSourceStreamId(10L);
        route.setSensorId(20L);
        route.setZoneId(1L);
        route.setSensorType(SensorType.TEMPERATURE);
        stream.setId(10L);
        stream.setProviderId(1L);
        stream.setNodeId(2L);
        stream.setExternalId("1001");
        node.setId(2L);
        node.setProviderId(1L);
        node.setKind("STATION");
        node.setExternalId("101");
        provider.setId(1L);
        provider.setAdapterKind("IOTLAB_HTTP");
        provider.setConfigRef("legacy-iotlab");
        mapping.setId(40L);
        mapping.setProviderId(1L);
        mapping.setSourceStreamId(10L);
        mapping.setStreamId(1001L);
        mapping.setStationId(101L);
        mapping.setVersion(7L);
        mapping.setZone(zone);
        mapping.setSensorType(SensorType.TEMPERATURE);
        when(streams.findById(10L)).thenReturn(Optional.of(stream));
        when(nodes.findById(2L)).thenReturn(Optional.of(node));
        when(providers.findById(1L)).thenReturn(Optional.of(provider));
        when(assignments.findBySourceStreamIdAndEffectiveToIsNull(10L)).thenReturn(Optional.of(route));
        when(writer.write(any())).thenReturn(new IdempotentReadingWriter.Result(50L, true));
        var saved = new SensorReading();
        saved.setId(50L);
        when(readings.findById(50L)).thenReturn(Optional.of(saved));
        mqtt = new MqttIdentityAdapter(new SourceIdentityProperties(true, false), assignments, writer, readings);
        bridge = new IotLabAcquisitionBridge(new SourceIdentityProperties(true, false), assignments, streams, nodes,
                providers, writer, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void disabledOrUnboundIotLabKeepsLegacyPath() {
        assertThat(bridge.active(mapping)).isTrue();
        mapping.setSourceStreamId(null);
        assertThat(bridge.active(mapping)).isFalse();
        var disabled = new IotLabAcquisitionBridge(new SourceIdentityProperties(false, false), assignments, streams,
                nodes, providers, writer, Clock.fixed(now, ZoneOffset.UTC));
        assertThat(disabled.active(mapping)).isFalse();
        verifyNoInteractions(writer);
    }

    @Test
    void iotLabPreservesObservationTimeAndPinsMappingVersion() {
        bridge.write(mapping, sensor, "TEST-observation", 25, observed, "C");
        var a = ArgumentCaptor.forClass(IdempotentReadingWriter.Acquisition.class);
        verify(writer).write(a.capture());
        assertThat(a.getValue().recordAt()).isEqualTo(observed);
        assertThat(a.getValue().receivedAt()).isEqualTo(now);
        assertThat(a.getValue().mappingId()).isEqualTo(40);
        assertThat(a.getValue().mappingVersion()).isEqualTo(7);
        assertThat(a.getValue().source()).isEqualTo("IOTLAB");
        assertThat(a.getValue().assurance()).isEqualTo("PROVIDER_AUTH");
        assertThat(a.getValue().streamId()).isEqualTo(10);
        assertThat(a.getValue().assignmentId()).isEqualTo(30);
    }

    @Test
    void anotherProviderCannotReuseOriginalAuthenticatedClient() {
        provider.setConfigRef("TEST-independent-client");
        assertThatThrownBy(() -> bridge.write(mapping, sensor, "TEST-id", 25, observed, "C"))
                .hasMessageContaining("SOURCE_PROVIDER_OR_MAPPING_UNVERIFIED");
        verifyNoInteractions(writer);
    }

    @Test
    void unverifiedStationCannotWrite() {
        mapping.setStationId(102L);
        assertThatThrownBy(() -> bridge.write(mapping, sensor, "TEST-id", 25, observed, "C"))
                .hasMessageContaining("SOURCE_PROVIDER_OR_MAPPING_UNVERIFIED");
        verifyNoInteractions(writer);
    }

    @Test
    void staleRouteCannotWriteIntoPreviousZone() {
        route.setSensorId(999L);
        assertThatThrownBy(() -> bridge.write(mapping, sensor, "TEST-id", 25, observed, "C"))
                .hasMessageContaining("SOURCE_MAPPING_DESTINATION_MISMATCH");
        verifyNoInteractions(writer);
    }

    @Test
    void staleExpectedSensorOrUnitProjectionCannotWrite() {
        mapping.setExpectedSensorId(100L);
        assertThatThrownBy(() -> bridge.write(mapping, sensor, "TEST-id", 25, observed, "C"))
                .hasMessageContaining("SOURCE_MAPPING_DESTINATION_MISMATCH");
        mapping.setExpectedSensorId(null);
        mapping.setExpectedUnit("TEST-wrong-unit");
        assertThatThrownBy(() -> bridge.write(mapping, sensor, "TEST-id", 25, observed, "C"))
                .hasMessageContaining("SOURCE_MAPPING_DESTINATION_MISMATCH");
        verifyNoInteractions(writer);
    }

    @Test
    void retiredStationCannotWrite() {
        node.setRetiredAt(now);
        assertThatThrownBy(() -> bridge.write(mapping, sensor, "TEST-id", 25, observed, "C"))
                .hasMessageContaining("SOURCE_PROVIDER_OR_MAPPING_UNVERIFIED");
        verifyNoInteractions(writer);
    }

    @Test
    void unsignedMqttUsesReceiptAndServerTimeWithoutPhysicalIdentity() {
        when(assignments.findLegacyMqttRoute("durian/TEST-A/sensors", 20L)).thenReturn(List.of(route));
        assertThat(mqtt.ingest("durian/TEST-A/sensors", sensor, 25, now)).isPresent();
        var a = ArgumentCaptor.forClass(IdempotentReadingWriter.Acquisition.class);
        verify(writer).write(a.capture());
        var acquisition = a.getValue();
        assertThat(acquisition.externalId()).isNull();
        assertThat(acquisition.source()).isNull();
        assertThat(acquisition.recordAt()).isEqualTo(now);
        assertThat(acquisition.receiptId()).isNotNull();
        assertThat(acquisition.assurance()).isEqualTo("ROUTING_ONLY");
        assertThat(acquisition.timeBasis()).isEqualTo("SERVER_RECEIVED_TIME");
    }

    @Test
    void mqttWithoutExplicitBindingKeepsLegacyPath() {
        assertThat(mqtt.ingest(null, sensor, 25, now)).isEmpty();
        assertThat(mqtt.ingest("durian/TEST-A/sensors", sensor, 25, now)).isEmpty();
        verifyNoInteractions(writer, readings);
    }

    @Test
    void mqttDuplicateChannelConfigurationFailsWithoutGuessing() {
        when(assignments.findLegacyMqttRoute("durian/TEST-A/sensors", 20L)).thenReturn(List.of(route, route));
        assertThatThrownBy(() -> mqtt.ingest("durian/TEST-A/sensors", sensor, 25, now))
                .hasMessageContaining("SOURCE_MQTT_CHANNEL_AMBIGUOUS");
        verifyNoInteractions(writer);
    }

    @Test
    void mqttDisabledDoesNotQueryRegistry() {
        var disabled = new MqttIdentityAdapter(new SourceIdentityProperties(false, false), assignments, writer,
                readings);
        assertThat(disabled.ingest("durian/TEST-A/sensors", sensor, 25, now)).isEmpty();
        verifyNoInteractions(assignments, writer, readings);
    }
}
