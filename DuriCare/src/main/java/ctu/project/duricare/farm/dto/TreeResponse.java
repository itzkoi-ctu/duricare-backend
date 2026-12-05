package ctu.project.duricare.farm.dto;

import java.time.LocalDate;

import ctu.project.duricare.farm.enums.GrowthStage;

public record TreeResponse(Long id, Long zoneId, String zoneCode, String variety, LocalDate plantingDate,
        GrowthStage growthStage) {
}
