package ctu.project.duricare.telemetry.analytics.controller;

import java.util.Map;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult;
import ctu.project.duricare.telemetry.analytics.service.IMoistureTrendService;
import ctu.project.duricare.telemetry.analytics.service.MoistureBacktest;

@RestController
@RequiredArgsConstructor
public class MoistureAnalyticsController {
    private final IMoistureTrendService trends;

    @GetMapping("/api/zones/{zoneCode}/analytics/moisture-trend")
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public MoistureTrendResult trend(@PathVariable String zoneCode,
            @RequestParam(required = false) Integer windowHours) {
        return trends.analyze(zoneCode, windowHours);
    }

    @PostMapping("/api/admin/analytics/backtest")
    @PreAuthorize("hasRole('ADMIN')")
    public MoistureBacktest.Result backtest(@Valid @RequestBody MoistureBacktest.Request request) {
        return trends.backtest(request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(IllegalArgumentException exception) {
        return Map.of("error", exception.getMessage());
    }
}
