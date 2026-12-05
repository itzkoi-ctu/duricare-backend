package ctu.project.duricare.farm.setup.service;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.identity.owner.dto.OwnerDtos;

public interface IFarmSetupService {
    record Receipt(String contractVersion, UUID operationId, String kind, String status, long resourceId, long farmId,
            Instant appliedAt, JsonNode resource, String resourcePath) {
    }
    record Applied(Receipt receipt, boolean replayed) {
    }
    Applied createFarm(UUID operation, FarmRequest request);
    Applied createOwner(UUID operation, OwnerDtos.CreateRequest request);
    Receipt operation(UUID operation);
}
