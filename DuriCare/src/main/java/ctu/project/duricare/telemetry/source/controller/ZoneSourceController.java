package ctu.project.duricare.telemetry.source.controller;

import java.time.Instant;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.service.SourceReadingQueryService;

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
            @RequestParam(required = false) Long streamId, @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        return service.history(zoneCode, type, streamId, from, to);
    }

    @GetMapping("/sensors/{type}/latest")
    public SourceReadingQueryService.Reading latest(@PathVariable String zoneCode, @PathVariable SensorType type,
            @RequestParam(required = false) Long streamId) {
        return service.latest(zoneCode, type, streamId);
    }
}
