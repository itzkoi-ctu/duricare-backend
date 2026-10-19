package ctu.project.DuriCare.device.analytics;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class MoistureAnalyticsController {
    private final IMoistureTrendService trends;

    @GetMapping("/api/zones/{zoneCode}/analytics/moisture-trend")
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public MoistureTrendResult trend(@PathVariable String zoneCode, @RequestParam(required = false) Integer windowHours) {
        return trends.analyze(zoneCode, windowHours);
    }

    @PostMapping("/api/admin/analytics/backtest")
    @PreAuthorize("hasRole('ADMIN')")
    public MoistureBacktest.Result backtest(@Valid @RequestBody MoistureBacktest.Request request) {
        return trends.backtest(request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
    public java.util.Map<String, String> invalid(IllegalArgumentException exception) {
        return java.util.Map.of("error", exception.getMessage());
    }
}
