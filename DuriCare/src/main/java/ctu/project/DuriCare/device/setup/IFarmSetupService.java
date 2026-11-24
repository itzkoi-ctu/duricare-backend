package ctu.project.DuriCare.device.setup;

import ctu.project.DuriCare.device.dto.FarmRequest;
import ctu.project.DuriCare.owner.OwnerDtos;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public interface IFarmSetupService {
    record Receipt(String contractVersion, UUID operationId, String kind, String status, long resourceId,
                   long farmId, Instant appliedAt, JsonNode resource, String resourcePath) {}
    record Applied(Receipt receipt, boolean replayed) {}
    Applied createFarm(UUID operation, FarmRequest request);
    Applied createOwner(UUID operation, OwnerDtos.CreateRequest request);
    Receipt operation(UUID operation);
}
