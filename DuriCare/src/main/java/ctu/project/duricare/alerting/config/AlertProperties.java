package ctu.project.duricare.alerting.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@ConfigurationProperties("alert")
@Validated
@Getter
@Setter
public class AlertProperties {
    @Min(1)
    @Max(1000)
    private int minConsecutiveReadings = 1;
}
