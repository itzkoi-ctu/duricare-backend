package ctu.project.duricare.overview.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.overview.dto.OverviewResponse;
import ctu.project.duricare.overview.service.OverviewService;

@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequiredArgsConstructor
@Tag(name = "Overview", description = "Aggregated overview endpoint for the farm dashboard")
public class OverviewController {
    private final OverviewService overviewService;
    private final CurrentUserContext currentUser;

    @GetMapping("/api/overview")
    @Operation(summary = "Get aggregated farm overview for dashboard")
    public OverviewResponse getOverview(@RequestParam(required = false) Long farmId,
            @Parameter(description = "Optional hours for soil moisture trend, e.g. 24") @RequestParam(required = false) Integer trendHours) {
        return overviewService.getOverview(currentUser.overviewFarmId(farmId), trendHours);
    }
}
