package ctu.project.duricare.telemetry.source;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.SourceDiscoveryService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@IsolatedDatabaseTest
class SourceDiscoveryIntegrationTest extends SourceDatabaseFixture {
    SourceDiscoveryService discovery;
    @BeforeEach
    void registryFixture() throws Exception {
        expand();
        registry();
        sql("UPDATE source_provider SET config_ref='legacy-iotlab' WHERE id=1");
        var ds = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        var users = AuthTestSupport.adminContext();
        var ready = mock(SourceSchemaCheck.class);
        when(ready.schema()).thenReturn(schema);
        discovery = new SourceDiscoveryService(new SourceDiscoveryRepository(new JdbcTemplate(ds)), users,
                new FarmVisualSettings(true), new SourceIdentityProperties(true, false), ready,
                new MqttRoutingValidator("orchard/+/metrics"));
    }
    static Map<String, String[]> q(String... args) {
        var m = new HashMap<String, String[]>();
        for (int i = 0; i < args.length; i += 2) {
            m.put(args[i], new String[]{args[i + 1]});
        }
        return m;
    }
    @Test
    void boundedProviderPagesHaveNoConfigRef() {
        var first = discovery.providers(q("limit", "1"));
        assertThat(first.items()).hasSize(1);
        assertThat(first.page().nextAfterId()).isEqualTo(1L);
        assertThat(first.items().get(0).adapterSupport()).isEqualTo("LEGACY_CONFIGURED");
        var next = discovery.providers(q("limit", "1", "afterId", "1"));
        assertThat(next.items()).hasSize(1);
        assertThat(next.page().nextAfterId()).isNull();
        assertThat(JsonMapper.builder().build().writeValueAsString(first)).doesNotContain("configRef", "legacy-iotlab");
    }
    @Test
    void independentProvidersCanReuseRawIds() {
        var page = discovery.streams(Map.of());
        assertThat(page.items()).hasSize(2);
        assertThat(page.items()).extracting(SourceDiscoveryDtos.Stream::externalId).containsExactly("1001", "1001");
    }
    @Test
    void closedVersionRemainsDiscoverable() throws Exception {
        sql("UPDATE source_assignment SET effective_to='2026-01-04Z' WHERE id=1");
        var stream = discovery.detail("1", Map.of());
        assertThat(stream.latestAssignmentVersion()).isEqualTo(1);
        assertThat(stream.currentAssignment()).isNull();
    }
    @Test
    void activeAssignmentDtoMatchesHistory() {
        var stream = discovery.detail("1", Map.of());
        assertThat(stream.currentAssignment().sensorId()).isEqualTo(1);
        assertThat(stream.latestAssignmentVersion()).isEqualTo(1);
    }
    @Test
    void retiredParentsExcludedTransitively() throws Exception {
        sql("UPDATE source_node SET retired_at='2026-01-04Z' WHERE id=1");
        assertThat(discovery.streams(Map.of()).items()).extracting(SourceDiscoveryDtos.Stream::id).containsExactly(2L);
        assertThat(discovery.detail("1", Map.of()).node().retiredAt()).isNotNull();
        assertThat(discovery.detail("1", Map.of()).acquisitionSupport()).isEqualTo("REGISTRY_ONLY");
    }
    @Test
    void filtersAndSentinel() {
        assertThat(discovery.streams(q("providerId", "1", "sensorType", "TEMPERATURE")).items()).hasSize(1);
        assertThat(discovery.streams(q("limit", "1")).page().nextAfterId()).isEqualTo(1);
    }
    @Test
    void unknownOrMalformedQueryRejected() {
        for (var query : List.of(q("limit", "101"), q("afterId", "-1"), q("extra", "1"), q("includeRetired", "yes"),
                q("sensorType", "wrong"))) {
            assertThatThrownBy(() -> discovery.streams(query)).isInstanceOf(SourceIdentityException.class);
        }
    }
    @Test
    void duplicateQueryRejected() {
        assertThatThrownBy(() -> discovery.providers(Map.of("limit", new String[]{"1", "2"})))
                .isInstanceOf(SourceIdentityException.class);
    }
    @Test
    void actualConfiguredTopicContract() {
        var c = discovery.contract(Map.of());
        assertThat(c.get("namespace")).isEqualTo("orchard");
        assertThat(c.get("messageKind")).isEqualTo("metrics");
        assertThat(c.get("publisherAuthentication")).isEqualTo("NOT_ESTABLISHED_BY_TOPIC_VALIDATION");
    }
}
