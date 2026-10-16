package ctu.project.DuriCare.device.analytics;

import java.time.Clock;

import org.springframework.context.annotation.*;

@Configuration
public class MoistureAnalyticsConfig {
    @Bean("moistureAnalyticsClock")
    public Clock moistureAnalyticsClock() {
        return Clock.systemUTC();
    }
}
