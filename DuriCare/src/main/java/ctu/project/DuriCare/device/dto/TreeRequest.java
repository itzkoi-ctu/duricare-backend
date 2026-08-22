package ctu.project.DuriCare.device.dto;

import java.time.LocalDate;

public record TreeRequest(Long zoneId, String variety, LocalDate plantingDate) {
}
