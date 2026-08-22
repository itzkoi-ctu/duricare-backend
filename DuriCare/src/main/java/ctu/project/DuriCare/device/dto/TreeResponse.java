package ctu.project.DuriCare.device.dto;

import java.time.LocalDate;

import ctu.project.DuriCare.device.enums.GrowthStage;

public record TreeResponse(
        Long id,
        Long zoneId,
        String zoneCode,
        String variety,
        LocalDate plantingDate,
        GrowthStage growthStage) {
}
