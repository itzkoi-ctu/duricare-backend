package ctu.project.duricare.telemetry.iotlab.config;

import java.net.http.HttpClient;
import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableConfigurationProperties(IotLabProperties.class)
public class IotLabConfig {
    @Bean(name = "iotLabHealthScheduler", defaultCandidate = false)
    ThreadPoolTaskScheduler iotLabHealthScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("iotlab-health-");
        return scheduler;
    }

    @Bean("iotLabClock")
    Clock iotLabClock() {
        return Clock.systemUTC();
    }

    @Bean("iotLabHttpClient")
    HttpClient iotLabHttpClient(IotLabProperties properties) {
        properties.startup();
        return HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }
}
