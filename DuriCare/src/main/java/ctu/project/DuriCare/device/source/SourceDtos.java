package ctu.project.DuriCare.device.source;

import java.time.Instant;

import ctu.project.DuriCare.device.enums.SensorType;
import jakarta.validation.constraints.*;

public final class SourceDtos {
    private SourceDtos() {
    }

    public record ProviderRequest(@NotBlank @Size(max = 64) String code, @NotBlank String adapterKind,
                                  @NotBlank @Size(max = 128) String configRef, @Size(max = 200) String displayName) {
    }

    public record ProviderResponse(Long id, String code, String adapterKind, String displayName, Instant retiredAt) {
    }

    public record NodeRequest(@NotNull @Positive Long providerId, @NotBlank String kind,
                              @NotBlank @Size(max = 255) String externalId, @Size(max = 200) String displayName) {
    }

    public record NodeResponse(Long id, Long providerId, String kind, String externalId, String displayName) {
    }

    public record StreamRequest(@NotNull @Positive Long providerId, Long nodeId,
                                @Size(max = 1024) String topic, @NotBlank @Size(max = 255) String externalId,
                                @NotNull SensorType sensorType) {
    }

    public record StreamResponse(Long id, Long providerId, Long nodeId, String externalNamespace, String externalId,
                                 SensorType sensorType) {
    }

    public record AssignmentRequest(@NotNull @Positive Long sensorId, @NotNull @PositiveOrZero Long expectedVersion,
                                    @Size(max = 64) String expectedUnit,
                                    @Size(max = 255) String expectedExternalSensorId,
                                    @Size(max = 1024) String mqttTopic, @NotBlank @Size(max = 1000) String reason,
                                    Boolean reactivatePolling) {
        public AssignmentRequest(Long sensorId, Long expectedVersion, String expectedUnit,
                                 String expectedExternalSensorId, String mqttTopic, String reason) {
            this(sensorId, expectedVersion, expectedUnit, expectedExternalSensorId, mqttTopic, reason, null);
        }
    }

    public record AssignmentResponse(Long id, Long streamId, long version, Long sensorId, Long zoneId, Long farmId,
                                     SensorType sensorType, Instant effectiveFrom, Instant effectiveTo,
                                     String expectedUnit, String mqttTopic) {
    }

    public static ProviderResponse dto(SourceProvider p) {
        return new ProviderResponse(p.getId(), p.getCode(), p.getAdapterKind(), p.getDisplayName(), p.getRetiredAt());
    }

    public static NodeResponse dto(SourceNode n) {
        return new NodeResponse(n.getId(), n.getProviderId(), n.getKind(), n.getExternalId(), n.getDisplayName());
    }

    public static StreamResponse dto(SourceStream s) {
        return new StreamResponse(s.getId(), s.getProviderId(), s.getNodeId(), s.getExternalNamespace(), s.getExternalId(), s.getSensorType());
    }

    public static AssignmentResponse dto(SourceAssignment a) {
        return new AssignmentResponse(a.getId(), a.getSourceStreamId(), a.getVersion(), a.getSensorId(), a.getZoneId(), a.getFarmId(), a.getSensorType(), a.getEffectiveFrom(), a.getEffectiveTo(), a.getExpectedUnit(), a.getMqttTopic());
    }
}
