package ctu.project.duricare.telemetry.iotlab;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@EnabledIfEnvironmentVariable(named = "IOTLAB_LIVE_TEST", matches = "true")
class IotLabLiveTest {
    @Test
    void authenticatesAndFetchesOneReadOnlySmallPage() {
        for (String key : List.of("IOTLAB_AUTH_URL", "IOTLAB_API_URL", "IOTLAB_USERNAME", "IOTLAB_PASSWORD")) {
            assumeTrue(System.getenv(key) != null && !System.getenv(key).isBlank(),
                    "Required IoT Lab environment configuration absent");
        }
        // No invented/seeded stream IDs: operator supplies verified stream IDs explicitly.
        assumeTrue(System.getenv("IOTLAB_LIVE_STREAM_IDS") != null, "IOTLAB_LIVE_STREAM_IDS is required");
        var streams = Arrays.stream(System.getenv("IOTLAB_LIVE_STREAM_IDS").split(",")).map(String::strip)
                .map(Long::valueOf).toList();
        var p = new IotLabProperties();
        p.setAuthUrl(System.getenv("IOTLAB_AUTH_URL"));
        p.setApiUrl(System.getenv("IOTLAB_API_URL"));
        p.setUsername(System.getenv("IOTLAB_USERNAME"));
        p.setPassword(System.getenv("IOTLAB_PASSWORD"));
        p.setClientId(System.getenv().getOrDefault("IOTLAB_CLIENT_ID", "iotlab"));
        p.validateForUse();
        var client = IotLabTestSupport.client(p, Clock.systemUTC());
        Instant to = Instant.now();
        var page = client.fetchObservations(streams, to.minus(Duration.ofDays(3)), to, 3, 0);
        assertThat(page.request().httpStatus()).isEqualTo(200);
        assertThat(page.count()).isNotNegative();
        assertThat(page.rows()).allSatisfy(r -> {
            assertThat(r.id()).isNotBlank();
            assertThat(r.dataStreamId()).isNotBlank();
            assertThat(r.result()).isNotNull();
            assertThat(ObservationResultParser.timestamp(r.resultTime())).isNotNull();
        });
        System.out.println("IOTLAB LIVE: HTTP 200; count=" + page.count() + "; pageRows=" + page.rows().size()
                + "; no remote writes");
    }
}
