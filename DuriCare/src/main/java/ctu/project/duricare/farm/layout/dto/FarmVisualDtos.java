package ctu.project.duricare.farm.layout.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ctu.project.duricare.farm.dto.ZoneResponse;
import ctu.project.duricare.farm.layout.service.FarmVisualLayoutRules;

public final class FarmVisualDtos {
    private FarmVisualDtos() {
    }
    public record Farm(long id, String name) {
    }
    public record Coordinates(String kind, int extent, double unitPercent) {
    }
    public record EditPolicy(String codeChange, String farmTransfer) {
    }
    public record Layout(String contractVersion, long layoutId, Farm farm, boolean exists, String version,
            Instant updatedAt, Long updatedBy, UUID lastOperationId, Coordinates coordinateSystem, String areaUnit,
            String zoneCatalogHash, List<ZoneResponse> zones, List<FarmVisualLayoutRules.Placement> items,
            List<Long> unplacedZoneIds, int omittedPlacementCount, EditPolicy editPolicy) {
    }
    public record Receipt(String contractVersion, long farmId, long layoutId, UUID operationId, String requestSha256,
            long actorId, String appliedVersion, Instant appliedAt, String view,
            List<FarmVisualLayoutRules.Placement> items) {
    }
}
