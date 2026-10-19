package ctu.project.DuriCare.device.controller;

import java.time.Instant;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.DuriCare.device.dto.SensorReadingResponse;
import ctu.project.DuriCare.device.dto.SensorResponse;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.service.SensorReadingQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequestMapping("/api/zones/{zoneCode}/sensors")
@RequiredArgsConstructor
@Tag(name = "Sensor readings", description = "Read-only sensor metadata and historical readings")
public class SensorReadingController {
    private final SensorReadingQueryService sensorReadingQueryService;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;

    @GetMapping
    @Operation(summary = "List sensors for a zone")
    public List<SensorResponse> getSensors(@PathVariable String zoneCode) {
        currentUser.assertZoneAccess(zoneCode);
        return sensorReadingQueryService.getSensors(zoneCode);
    }

    @GetMapping("/{type}/readings")
    @Operation(summary = "List sensor readings for a zone and sensor type")
    public List<SensorReadingResponse> getReadings(
            @PathVariable String zoneCode,
            @PathVariable SensorType type,
            @Parameter(description = "Inclusive ISO-8601 start timestamp")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Inclusive ISO-8601 end timestamp")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        currentUser.assertZoneAccess(zoneCode);
        return sensorReadingQueryService.getReadings(zoneCode, type, from, to);
    }

    @GetMapping("/{type}/latest")
    @Operation(summary = "Get the most recent sensor reading")
    public SensorReadingResponse getLatest(
            @PathVariable String zoneCode,
            @PathVariable SensorType type) {
        currentUser.assertZoneAccess(zoneCode);
        return sensorReadingQueryService.getLatest(zoneCode, type);
    }
}
