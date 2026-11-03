package ctu.project.DuriCare.device.source;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import ctu.project.DuriCare.device.enums.SensorType;

import java.time.Instant;
import java.util.List;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','OWNER')")
@RequestMapping("/api/v2/zones/{zoneCode}")
public class ZoneSourceController {
    private final SourceReadingQueryService service;

    @GetMapping("/sources")
    public List<SourceDtos.AssignmentResponse> sources(@PathVariable String zoneCode) {
        return service.assignments(zoneCode);
    }

    @GetMapping("/sensors/{type}/readings")
    public List<SourceReadingQueryService.Reading> history(@PathVariable String zoneCode, @PathVariable SensorType type,
                                                           @RequestParam(required = false) Long streamId, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
        return service.history(zoneCode, type, streamId, from, to);
    }

    @GetMapping("/sensors/{type}/latest")
    public SourceReadingQueryService.Reading latest(@PathVariable String zoneCode, @PathVariable SensorType type,
                                                    @RequestParam(required = false) Long streamId) {
        return service.latest(zoneCode, type, streamId);
    }
}
