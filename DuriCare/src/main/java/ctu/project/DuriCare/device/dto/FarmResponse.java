package ctu.project.DuriCare.device.dto;

import java.util.List;

public record FarmResponse(Long id, String name, String location, Double area, List<Long> zoneIds, Double latitude,
                           Double longitude) {
}
