package ctu.project.DuriCare.device.dto;

import ctu.project.DuriCare.device.enums.GrowthStage;

public record ZoneResponse(
        Long id,
        Long farmId,
        String farmName,
        String code,
        String name,
        Double area,
        String soilType,
        Long representativeTreeId,
        GrowthStage growthStage) {
}
