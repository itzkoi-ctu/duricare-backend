package ctu.project.duricare.telemetry.analytics.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MoistureAnalyticsConfig {
    @Bean("moistureAnalyticsClock")
    public Clock moistureAnalyticsClock() {
        return Clock.systemUTC();
    }
}
