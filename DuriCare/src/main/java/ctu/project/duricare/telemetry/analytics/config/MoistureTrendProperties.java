package ctu.project.duricare.telemetry.analytics.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@ConfigurationProperties("moisture-trend")
@Validated
@Getter
@Setter
public class MoistureTrendProperties {
    @Min(1)
    @Max(168)
    private int windowHours = 48;
    @DecimalMin("0.1")
    @DecimalMax("1440")
    private double expectedIntervalMinutes = 17.6;
    @Min(3)
    private int minPoints = 6;
    @DecimalMin("0.1")
    private double minSpanHours = 6;
    @DecimalMin("0.01")
    @DecimalMax("1")
    private double minR2 = .6;
    @Min(3)
    private int stuckConsecutive = 8;
    @DecimalMin("0.1")
    private double spikePoints = 20;
    @DecimalMin("0.1")
    private double eventRisePoints = 5;
    @DecimalMin("0.1")
    @DecimalMax("2")
    private double eventWindowHours = 2;
    @DecimalMin("0.01")
    @DecimalMax("1")
    private double minCoverage = .25;
    @DecimalMin("1")
    private double maxReadingAgeMinutes = 120;
    @DecimalMin("1")
    private double maxGapMinutes = 360;
}
