package ctu.project.duricare.telemetry.iotlab.config;

import java.net.URI;
import java.time.Duration;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;

import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;

@Getter
@Setter
@Slf4j
@ConfigurationProperties("iotlab")
public class IotLabProperties {
    private boolean enabled;
    private long pollIntervalMs = 300000;
    private int backfillDays = 3;
    private int overlapMinutes = 40;
    private int freshnessWarnMinutes = 120;
    private boolean healthNotify;
    private int pageSize = 90;
    private int maxPagesPerRun = 50;
    private boolean evaluateAlerts;
    private int alertMaxAgeMinutes = 60;
    private String authUrl = "";
    private String apiUrl = "";
    private String username = "";
    private String password = "";
    private String clientId = "iotlab";
    private Duration connectTimeout = Duration.ofSeconds(10);
    private Duration requestTimeout = Duration.ofSeconds(30);

    public void startup() {
        for (String endpoint : new String[]{authUrl, apiUrl}) {
            if (endpoint != null && !endpoint.isBlank() && !endpoint.startsWith("https://")) {
                log.warn("A configured IoT Lab endpoint does not use HTTPS; credentials/data may travel in plaintext");
            }
        }
        if (enabled) {
            validateForUse();
        }
    }

    public void validateForUse() {
        if (blank(username) || blank(password) || blank(clientId)) {
            throw new IotLabException("CONFIG_CREDENTIAL_MISSING");
        }
        endpoint(authUrl);
        endpoint(apiUrl);
        if (pollIntervalMs < 1000 || backfillDays < 1 || backfillDays > 30 || overlapMinutes < 0
                || overlapMinutes > 1440 || freshnessWarnMinutes < 1 || alertMaxAgeMinutes < 1
                || alertMaxAgeMinutes > 1440 || pageSize < 1 || pageSize > 90 || maxPagesPerRun < 1
                || maxPagesPerRun > 1000 || connectTimeout == null || requestTimeout == null
                || connectTimeout.isNegative() || connectTimeout.isZero() || requestTimeout.isNegative()
                || requestTimeout.isZero() || connectTimeout.compareTo(Duration.ofMinutes(2)) > 0
                || requestTimeout.compareTo(Duration.ofMinutes(2)) > 0) {
            throw new IotLabException("CONFIG_LIMIT_INVALID");
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static void endpoint(String value) {
        try {
            URI uri = URI.create(value);
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException invalid) {
            throw new IotLabException("CONFIG_ENDPOINT_INVALID");
        }
    }
}
