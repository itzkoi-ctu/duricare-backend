package ctu.project.duricare.farm.dto;

import java.time.LocalDate;

public record TreeRequest(Long zoneId, String variety, LocalDate plantingDate) {
}
