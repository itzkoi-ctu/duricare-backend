package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.auth.AuthTestSupport;
import ctu.project.DuriCare.device.farmvisual.FarmVisualSettings;
import ctu.project.DuriCare.device.mqtt.MqttRoutingValidator;
import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import jakarta.persistence.EntityManagerFactory;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real PG guard/discovery rehearsal; no HTTP/provider/ingestion invocation. */
@IsolatedDatabaseTest
class SourceClosureFixtureIntegrationTest extends SourceDatabaseFixture {
    @Test void syntheticMqttRegistryAssignClosePreservesLegacyState() throws Exception {
        expand();
        String readingsBefore=originals();
        String mappingBefore=text("SELECT to_jsonb(m)::text FROM iotlab_stream_mapping m WHERE id=1");
        String progressBefore=text("SELECT to_jsonb(p)::text FROM iotlab_mapping_progress p WHERE mapping_id=1");
        var factory=mock(EntityManagerFactory.class);
        when(factory.getProperties()).thenReturn(Map.of("hibernate.default_schema",schema));
        var ds=new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),System.getenv("IOTLAB_TEST_DB_USERNAME"),System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        var jdbc=new JdbcTemplate(ds);var check=new SourceSchemaCheck(jdbc,factory);
        check.requireExpanded();
        var discovery=new SourceDiscoveryService(new SourceDiscoveryRepository(jdbc),AuthTestSupport.adminContext(),
                new FarmVisualSettings(true),new SourceIdentityProperties(true,false),check,new MqttRoutingValidator("orchard/+/metrics"));
        sql("INSERT INTO source_provider(id,code,adapter_kind,config_ref,created_at) VALUES(90,'TEST-FVC','MQTT','test-fvc-only','2026-01-03Z')");
        sql("INSERT INTO source_stream(id,provider_id,external_namespace,external_id,sensor_type,created_at) VALUES(91,90,'TOPIC:orchard/TEST-A/metrics','TEMPERATURE','TEMPERATURE','2026-01-03Z')");
        assertThat(discovery.detail("91",Map.of()).acquisitionSupport()).isEqualTo("REGISTRY_ONLY");
        sql("INSERT INTO source_assignment(id,source_stream_id,version,sensor_id,zone_id,farm_id,sensor_type,effective_from,created_by,reason,expected_unit,mqtt_topic) VALUES(92,91,1,1,1,1,'TEMPERATURE','2026-01-03Z',1,'TEST metadata only','C','orchard/TEST-A/metrics')");
        assertThat(discovery.detail("91",Map.of()).currentAssignment().sensorId()).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM source_assignment a JOIN source_stream s ON s.id=a.source_stream_id JOIN source_provider p ON p.id=s.provider_id WHERE p.adapter_kind='MQTT' AND p.config_ref='legacy-mqtt' AND a.effective_to IS NULL")).isZero();
        sql("UPDATE source_assignment SET effective_to='2026-01-04Z' WHERE id=92");
        assertThat(discovery.detail("91",Map.of()).currentAssignment()).isNull();
        assertThat(discovery.detail("91",Map.of()).latestAssignmentVersion()).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM source_assignment WHERE id=92 AND effective_to IS NOT NULL")).isEqualTo(1);
        assertThat(originals()).isEqualTo(readingsBefore);
        assertThat(text("SELECT to_jsonb(m)::text FROM iotlab_stream_mapping m WHERE id=1")).isEqualTo(mappingBefore);
        assertThat(text("SELECT to_jsonb(p)::text FROM iotlab_mapping_progress p WHERE mapping_id=1")).isEqualTo(progressBefore);
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }
}
