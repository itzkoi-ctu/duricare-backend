package ctu.project.duricare.telemetry.source.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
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
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SourceRegistryRoutingTest {
    SourceProviderRepository providers = mock(SourceProviderRepository.class);
    SourceNodeRepository nodes = mock(SourceNodeRepository.class);
    SourceStreamRepository streams = mock(SourceStreamRepository.class);
    SourceAssignmentRepository assignments = mock(SourceAssignmentRepository.class);
    CurrentUserContext users = mock(CurrentUserContext.class);
    SourceSchemaCheck schema = mock(SourceSchemaCheck.class);
    SensorRepository sensors = mock(SensorRepository.class);
    UserRepository accounts = mock(UserRepository.class);
    Clock clock = Clock.fixed(Instant.parse("2026-10-22T00:00:00Z"), ZoneOffset.UTC);
    SourceRegistryService registry;
    SourceRoutingService routing;
    final IotLabStreamMappingRepository mappings = mock(IotLabStreamMappingRepository.class);
    MqttRoutingValidator mqtt = new MqttRoutingValidator("durian/+/sensors");

    @BeforeEach
    void setup() {
        when(users.getCurrentUser())
                .thenReturn(new CurrentUserContext.Identity("test@example.invalid", Role.ADMIN, null, false));
        registry = new SourceRegistryService(providers, nodes, streams, users, schema,
                new SourceIdentityProperties(true, false), mqtt, clock);
        routing = new SourceRoutingService(streams, assignments, providers, nodes, sensors, users, accounts, schema,
                new SourceIdentityProperties(true, false), mappings, mqtt, clock);
        var p = new SourceProvider();
        p.setId(1L);
        p.setAdapterKind("MQTT");
        when(providers.findById(1L)).thenReturn(Optional.of(p));
        var s = new SourceStream();
        s.setId(10L);
        s.setProviderId(1L);
        s.setExternalNamespace("TOPIC:durian/TEST-A/sensors");
        s.setSensorType(SensorType.TEMPERATURE);
        when(streams.lock(10L)).thenReturn(Optional.of(s));
        var farm = new Farm();
        farm.setId(1L);
        var z = new Zone();
        z.setId(1L);
        z.setCode("TEST-A");
        z.setFarm(farm);
        var target = new Sensor();
        target.setId(20L);
        target.setZone(z);
        target.setType(SensorType.TEMPERATURE);
        target.setUnit("C");
        when(sensors.findById(20L)).thenReturn(Optional.of(target));
        var admin = new User();
        admin.setId(1L);
        when(accounts.findByEmail("test@example.invalid")).thenReturn(Optional.of(admin));
        when(assignments.saveAndFlush(any())).thenAnswer(i -> {
            SourceAssignment a = i.getArgument(0);
            if (a.getId() == null) {
                a.setId(30L);
            }
            return a;
        });
    }

    SourceDtos.AssignmentRequest request(long version, String topic) {
        return new SourceDtos.AssignmentRequest(20L, version, "C", null, topic, "TEST-route");
    }

    @Test
    void ownerAndExpertCannotCreateProviders() {
        for (var role : new Role[]{Role.OWNER, Role.EXPERT}) {
            when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("test@example.invalid", role,
                    role == Role.OWNER ? 1L : null, false));
            assertThatThrownBy(
                    () -> registry.createProvider(new SourceDtos.ProviderRequest("TEST", "MQTT", "TEST", null)))
                    .isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(providers);
    }

    @Test
    void disabledMetadataCannotMutateRegistry() {
        registry = new SourceRegistryService(providers, nodes, streams, users, schema,
                new SourceIdentityProperties(false, false), mqtt, clock);
        assertThatThrownBy(() -> registry.createProvider(new SourceDtos.ProviderRequest("TEST", "MQTT", "TEST", null)))
                .hasMessageContaining("SOURCE_METADATA_DISABLED");
        verifyNoInteractions(providers, schema);
    }

    @Test
    void nodeProviderMismatchRejected() {
        var node = new SourceNode();
        node.setId(2L);
        node.setProviderId(999L);
        when(nodes.findById(2L)).thenReturn(Optional.of(node));
        assertThatThrownBy(() -> registry
                .createStream(new SourceDtos.StreamRequest(1L, 2L, null, "temperature", SensorType.TEMPERATURE)))
                .hasMessageContaining("SOURCE_NODE_PROVIDER_MISMATCH");
        verify(streams, never()).saveAndFlush(any());
    }

    @Test
    void unsignedTopicChannelDoesNotInventPhysicalDevice() {
        when(streams.saveAndFlush(any())).thenAnswer(i -> {
            SourceStream s = i.getArgument(0);
            s.setId(10L);
            return s;
        });
        var result = registry.createStream(
                new SourceDtos.StreamRequest(1L, null, "durian/TEST-A/sensors", "TEMPERATURE", SensorType.TEMPERATURE));
        assertThat(result.nodeId()).isNull();
        assertThat(result.externalNamespace()).isEqualTo("TOPIC:durian/TEST-A/sensors");
    }

    @Test
    void assignmentPinsExactZoneFarmSensorAndVersion() {
        var result = routing.assign(10L, request(0, "durian/TEST-A/sensors"));
        assertThat(result.zoneId()).isEqualTo(1);
        assertThat(result.farmId()).isEqualTo(1);
        assertThat(result.sensorId()).isEqualTo(20);
        assertThat(result.version()).isOne();
        verify(users).assertZoneIdAccess(1L);
    }

    @Test
    void topicCannotOverrideTrustedZone() {
        assertThatThrownBy(() -> routing.assign(10L, request(0, "durian/TEST-B/sensors")))
                .hasMessageContaining("SOURCE_TOPIC_ZONE_MISMATCH");
        verify(assignments, never()).saveAndFlush(any());
    }

    @Test
    void versionConflictCannotClosePreviousAssignment() {
        var a = new SourceAssignment();
        a.setId(5L);
        a.setVersion(3L);
        when(assignments.findFirstBySourceStreamIdOrderByVersionDesc(10L)).thenReturn(Optional.of(a));
        assertThatThrownBy(() -> routing.assign(10L, request(2, "durian/TEST-A/sensors")))
                .hasMessageContaining("SOURCE_ASSIGNMENT_VERSION");
        assertThat(a.getEffectiveTo()).isNull();
        verify(assignments, never()).saveAndFlush(any());
    }

    @Test
    void controlCharactersAndAmbiguousTopicsRejected() {
        assertThatThrownBy(() -> SourceRegistryService.identifier("bad\nID", 64))
                .hasMessageContaining("SOURCE_IDENTIFIER_INVALID");
        assertThatThrownBy(() -> SourceRegistryService.topic(mqtt, "durian/+/sensors", "TEST-A"))
                .hasMessageContaining("SOURCE_TOPIC_INVALID");
        assertThatThrownBy(() -> SourceRegistryService.topic(mqtt, "other/TEST-A/sensors", "TEST-A"))
                .hasMessageContaining("SOURCE_TOPIC_INVALID");
        assertThatThrownBy(() -> SourceRegistryService.topic(mqtt, "durian//sensors", "TEST-A"))
                .hasMessageContaining("SOURCE_TOPIC_INVALID");
    }

    @Test
    void assignmentPreservesDisabledAndEnabledPollingUnlessExplicitlyReactivated() {
        providers.findById(1L).orElseThrow().setAdapterKind("IOTLAB_HTTP");
        var mapping = new IotLabStreamMapping();
        mapping.setEnabled(false);
        mapping.setPendingFrom(clock.instant().minusSeconds(10));
        mapping.setLastResultTime(clock.instant().minusSeconds(20));
        when(mappings.findBySourceStreamId(10L)).thenReturn(Optional.of(mapping));
        routing.assign(10L, request(0, null));
        assertThat(mapping.isEnabled()).isFalse();
        var explicitFalse = new SourceDtos.AssignmentRequest(20L, 0L, "C", null, null, "TEST-preserve", false);
        routing.assign(10L, explicitFalse);
        assertThat(mapping.isEnabled()).isFalse();
        mapping.setEnabled(true);
        routing.assign(10L, request(0, null));
        assertThat(mapping.isEnabled()).isTrue();
        mapping.setEnabled(false);
        routing.assign(10L,
                new SourceDtos.AssignmentRequest(20L, 0L, "C", null, null, "TEST-explicit-reactivation", true));
        assertThat(mapping.isEnabled()).isTrue();
        assertThat(mapping.getPendingFrom()).isEqualTo(clock.instant().minusSeconds(10));
        assertThat(mapping.getLastResultTime()).isEqualTo(clock.instant().minusSeconds(20));
    }

    @Test
    void registryAndRoutingUseConfiguredCustomTopicContract() {
        mqtt = new MqttRoutingValidator("orchard/+/telemetry");
        registry = new SourceRegistryService(providers, nodes, streams, users, schema,
                new SourceIdentityProperties(true, false), mqtt, clock);
        routing = new SourceRoutingService(streams, assignments, providers, nodes, sensors, users, accounts, schema,
                new SourceIdentityProperties(true, false), mappings, mqtt, clock);
        when(streams.saveAndFlush(any())).thenAnswer(i -> {
            SourceStream s = i.getArgument(0);
            s.setId(10L);
            return s;
        });
        var stream = streams.lock(10L).orElseThrow();
        stream.setExternalNamespace("TOPIC:orchard/TEST-A/telemetry");
        assertThat(registry.createStream(new SourceDtos.StreamRequest(1L, null, "orchard/TEST-A/telemetry",
                "TEMPERATURE", SensorType.TEMPERATURE)).nodeId()).isNull();
        assertThat(routing.assign(10L, request(0, "orchard/TEST-A/telemetry")).zoneId()).isEqualTo(1);
        assertThatThrownBy(() -> routing.assign(10L, request(0, "orchard/TEST-B/telemetry")))
                .hasMessageContaining("SOURCE_TOPIC_ZONE_MISMATCH");
        assertThatThrownBy(() -> registry.createStream(
                new SourceDtos.StreamRequest(1L, null, "durian/TEST-A/sensors", "TEMPERATURE", SensorType.TEMPERATURE)))
                .hasMessageContaining("SOURCE_TOPIC_INVALID");
    }

    @Test
    void exactZoneTopicFilterCannotRegisterAnotherZone() {
        var exact = new MqttRoutingValidator("orchard/TEST-A/telemetry");
        SourceRegistryService.topic(exact, "orchard/TEST-A/telemetry", "TEST-A");
        assertThatThrownBy(() -> SourceRegistryService.topic(exact, "orchard/TEST-B/telemetry", "TEST-B"))
                .hasMessageContaining("SOURCE_TOPIC_INVALID");
    }

    @Test
    void ambiguousIotLabRawStreamIsRejectedBeforeSave() {
        providers.findById(1L).orElseThrow().setAdapterKind("IOTLAB_HTTP");
        when(streams.existsByProviderIdAndExternalId(1L, "1001")).thenReturn(true);
        assertThatThrownBy(
                () -> registry.createStream(new SourceDtos.StreamRequest(1L, 2L, null, "1001", SensorType.TEMPERATURE)))
                .hasMessageContaining("SOURCE_IOTLAB_STREAM_ADDRESS_AMBIGUOUS");
        verify(streams, never()).saveAndFlush(any());
    }

    @Test
    void scopedModeRequiresMetadataGate() {
        assertThatThrownBy(() -> new SourceIdentityProperties(false, true))
                .hasMessageContaining("SOURCE_IDENTITY_METADATA_REQUIRED");
    }
}
