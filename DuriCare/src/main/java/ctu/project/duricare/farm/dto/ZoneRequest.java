package ctu.project.duricare.farm.dto;

import java.time.LocalDate;

public record ZoneRequest(Long farmId, String code, String name, Double area, String soilType, String variety,
        LocalDate plantingDate) {
}
