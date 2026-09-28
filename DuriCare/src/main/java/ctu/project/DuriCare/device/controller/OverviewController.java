package ctu.project.DuriCare.device.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.DuriCare.device.dto.OverviewResponse;
import ctu.project.DuriCare.device.service.OverviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@Tag(name = "Overview", description = "Aggregated overview endpoint for the farm dashboard")
public class OverviewController {
    private final OverviewService overviewService;

    @GetMapping("/api/overview")
    @Operation(summary = "Get aggregated farm overview for dashboard")
    public OverviewResponse getOverview(
            @Parameter(description = "Optional hours for soil moisture trend, e.g. 24")
            @RequestParam(required = false) Integer trendHours) {
        return overviewService.getOverview(trendHours);
    }
}
