package ctu.project.duricare.weather.controller;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.farm.service.FarmExistenceLookup;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.dto.WeatherTypes;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.IWeatherHistoryService;
import ctu.project.duricare.weather.service.WeatherJson;

import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceReceipt;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceRequest;
import static ctu.project.duricare.weather.dto.WeatherTypes.Forecast;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Page;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Summary;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;

@RestController
@RequestMapping("/api")
public class WeatherController {
    private final WeatherSettings settings;
    private final CurrentUserContext users;
    private final FarmExistenceLookup farms;
    private final ObjectProvider<IWeatherHistoryService> services;
    public WeatherController(WeatherSettings settings, CurrentUserContext users, FarmExistenceLookup farms,
            ObjectProvider<IWeatherHistoryService> services) {
        this.settings = settings;
        this.users = users;
        this.farms = farms;
        this.services = services;
    }
    @GetMapping("/weather/capabilities")
    public Map<String, Object> capabilities() {
        users.requireOperationalUser();
        return Map.of("enabled", settings.history(), "collectorEnabled", settings.collector(), "backfillEnabled",
                settings.backfill(), "aiEvidenceEnabled", settings.aiEvidence(), "contractVersion", "WEATHER-001-v1");
    }
    private IWeatherHistoryService service(long farm) {
        users.requireOperationalUser();
        if (farm < 1) {
            throw WeatherFailure.invalid("invalid_location");
        }
        users.assertFarmAccess(farm);
        if (!farms.existsById(farm)) {
            throw new WeatherFailure(404, "farm_not_found");
        }
        settings.requireHistory();
        var s = services.getIfAvailable();
        if (s == null) {
            throw WeatherFailure.unavailable();
        }
        return s;
    }
    @GetMapping("/farms/{farmId}/weather/history")
    public Page<StoredValue> history(@PathVariable long farmId, @RequestParam Kind kind, @RequestParam Instant from,
            @RequestParam Instant to, @RequestParam(required = false) Long locationRevision,
            @RequestParam(required = false) Set<Variable> variable, @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Instant knownAt, @RequestParam(required = false) String cursor) {
        return service(farmId).history(farmId, kind, from, to, locationRevision, variable, limit, knownAt, cursor);
    }
    @GetMapping("/farms/{farmId}/weather/summary")
    public Summary summary(@PathVariable long farmId, @RequestParam String direction, @RequestParam int hours,
            @RequestParam(required = false) Kind kind, @RequestParam(required = false) Instant asOf,
            @RequestParam(required = false) Instant knownAt, @RequestParam(required = false) Long locationRevision) {
        return service(farmId).summary(farmId, direction, hours, kind, asOf, knownAt, locationRevision);
    }
    @GetMapping("/farms/{farmId}/weather/forecasts")
    public Page<WeatherTypes.Forecast> forecasts(@PathVariable long farmId, @RequestParam Instant targetFrom,
            @RequestParam Instant targetTo, @RequestParam(required = false) Instant capturedFrom,
            @RequestParam(required = false) Instant capturedTo, @RequestParam(required = false) Instant knownAt,
            @RequestParam(required = false) Long locationRevision, @RequestParam(required = false) Integer limit,
            @RequestParam(defaultValue = "false") boolean includeValues,
            @RequestParam(required = false) String cursor) {
        return service(farmId).forecasts(farmId, targetFrom, targetTo, capturedFrom, capturedTo, knownAt,
                locationRevision, limit, includeValues, cursor);
    }
    @PostMapping("/farms/{farmId}/weather/evidence")
    public ResponseEntity<EvidenceReceipt> evidence(@PathVariable long farmId,
            @RequestHeader("Idempotency-Key") UUID key, HttpServletRequest request) {
        var service = service(farmId);
        var result = service.writeEvidence(farmId, key, WeatherRequestBody.read(request, EvidenceRequest.class));
        return ResponseEntity.status(result.replayed() ? 200 : 201).body(result.receipt());
    }
    @GetMapping("/farms/{farmId}/weather/evidence/{receiptId}")
    public EvidenceReceipt receipt(@PathVariable long farmId, @PathVariable UUID receiptId) {
        return service(farmId).receipt(farmId, receiptId);
    }

}
