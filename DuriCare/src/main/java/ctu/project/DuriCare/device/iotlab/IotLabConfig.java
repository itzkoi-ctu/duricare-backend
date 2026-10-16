package ctu.project.DuriCare.device.iotlab;

import java.net.http.HttpClient;
import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(IotLabProperties.class)
public class IotLabConfig {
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
