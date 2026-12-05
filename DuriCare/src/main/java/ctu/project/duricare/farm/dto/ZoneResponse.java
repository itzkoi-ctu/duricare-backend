package ctu.project.duricare.farm.dto;

import ctu.project.duricare.farm.enums.GrowthStage;

public record ZoneResponse(Long id, Long farmId, String farmName, String code, String name, Double area,
        String soilType, Long representativeTreeId, GrowthStage growthStage) {
}
