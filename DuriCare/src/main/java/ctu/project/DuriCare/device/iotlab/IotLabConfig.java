package ctu.project.DuriCare.device.iotlab;

import java.net.http.HttpClient;
import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(IotLabProperties.class)
public class IotLabConfig {
    @Bean(name = "iotLabHealthScheduler", defaultCandidate = false)
    org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler iotLabHealthScheduler() {
        var scheduler = new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler();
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
