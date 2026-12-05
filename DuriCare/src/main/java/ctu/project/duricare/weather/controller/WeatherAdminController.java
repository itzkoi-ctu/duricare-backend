package ctu.project.duricare.weather.controller;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.farm.service.FarmExistenceLookup;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

import static ctu.project.duricare.weather.dto.WeatherRequests.BackfillRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.CancelRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EnrollmentRequest;

@RestController
@RequestMapping("/api/admin/weather")
public class WeatherAdminController {
    private final WeatherSettings settings;
    private final CurrentUserContext users;
    private final FarmExistenceLookup farms;
    private final ObjectProvider<IWeatherHistoryService> services;
    public WeatherAdminController(WeatherSettings settings, CurrentUserContext users, FarmExistenceLookup farms,
            ObjectProvider<IWeatherHistoryService> services) {
        this.settings = settings;
        this.users = users;
        this.farms = farms;
        this.services = services;
    }
    private IWeatherHistoryService service(Long farm) {
        if (users.requireOperationalUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        if (farm != null && (farm < 1 || !farms.existsById(farm))) {
            throw new WeatherFailure(404, "farm_not_found");
        }
        settings.requireHistory();
        var s = services.getIfAvailable();
        if (s == null) {
            throw WeatherFailure.unavailable();
        }
        return s;
    }
    @PutMapping("/farms/{farmId}/enrollment")
    public Object enroll(@PathVariable long farmId, HttpServletRequest request) {
        var s = service(farmId);
        return s.enroll(farmId, WeatherRequestBody.read(request, EnrollmentRequest.class));
    }
    @PostMapping("/farms/{farmId}/backfills")
    public ResponseEntity<Map<String, Object>> backfill(@PathVariable long farmId,
            @RequestHeader("Idempotency-Key") UUID key, HttpServletRequest request) {
        var s = service(farmId);
        var result = s.backfill(farmId, key, WeatherRequestBody.read(request, BackfillRequest.class));
        return ResponseEntity.status(result.replayed() ? 200 : 202).body(result.job());
    }
    @GetMapping("/jobs")
    public Map<String, Object> jobs(@RequestParam(required = false) Long farmId,
            @RequestParam(required = false) String status, @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to, @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor) {
        return service(null).jobs(farmId, status, from, to, limit, cursor);
    }
    @GetMapping("/jobs/{jobId}")
    public Map<String, Object> job(@PathVariable UUID jobId) {
        return service(null).job(jobId);
    }
    @PostMapping("/jobs/{jobId}/cancel")
    public Map<String, Object> cancel(@PathVariable UUID jobId, HttpServletRequest request) {
        var s = service(null);
        return s.cancel(jobId, WeatherRequestBody.read(request, CancelRequest.class));
    }
}
