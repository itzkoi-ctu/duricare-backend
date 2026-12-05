package ctu.project.duricare.telemetry.source.dto;

import java.time.Instant;
import java.util.List;

import ctu.project.duricare.telemetry.dto.SensorType;

public final class SourceDiscoveryDtos {
    private SourceDiscoveryDtos() {
    }
    public record Provider(long id, String code, String adapterKind, String displayName, Instant retiredAt,
            String adapterSupport) {
    }
    public record Node(long id, long providerId, String kind, String externalId, String displayName,
            Instant retiredAt) {
    }
    public record Stream(long id, long providerId, Long nodeId, String externalNamespace, String externalId,
            SensorType sensorType, Instant retiredAt, SourceDtos.ProviderResponse provider, Node node,
            long latestAssignmentVersion, SourceDtos.AssignmentResponse currentAssignment, String acquisitionSupport) {
    }
    public record Page(int limit, Long nextAfterId) {
    }
    public record Inventory<T>(List<T> items, Page page) {
    }
}
