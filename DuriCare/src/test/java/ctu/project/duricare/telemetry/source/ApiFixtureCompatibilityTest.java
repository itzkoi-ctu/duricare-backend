package ctu.project.duricare.telemetry.source;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.alerting.dto.AlertResponse;
import ctu.project.duricare.overview.dto.MetricResponse;
import ctu.project.duricare.telemetry.dto.SoilMetricResponse;

import static org.assertj.core.api.Assertions.assertThat;

class ApiFixtureCompatibilityTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    static Stream<JsonNode> fixtures() throws Exception {
        var root = JSON.readTree(Files.readString(Path.of("docs/mqtt-soil-lineage-dto-001/fixtures.json")));
        return root.path("cases").valueStream();
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void handoffFixturesRoundTripThroughActualDtoRecords(JsonNode example) {
        Class<?> type = switch (example.path("kind").asString()) {
            case "MetricResponse" -> MetricResponse.class;
            case "SoilMetricResponse" -> SoilMetricResponse.class;
            case "AlertResponse" -> AlertResponse.class;
            default -> throw new IllegalArgumentException("Unsupported fixture type");
        };
        var expected = example.path("body");
        var actual = JSON.readTree(JSON.writeValueAsString(JSON.treeToValue(expected, type)));
        assertThat(actual).as(example.path("id").asString()).isEqualTo(expected);
    }
}
