package ctu.project.duricare.telemetry.mqtt;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.config.MqttSoilSettings;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilCatalog;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilPolicy;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MqttSoilPolicyTest {
    @Test
    void offStartupDoesNotQuerySchemaAndNeverSupportsChemistry() {
        var catalog = mock(MqttSoilCatalog.class);
        var repository = mock(MqttSoilRepository.class);
        var policy = new MqttSoilPolicy(new MqttSoilSettings(false), new SourceIdentityProperties(false, false),
                new ZoneSourceSettings(false), new FarmVisualSettings(false), catalog, repository,
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase.class),
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog.class));
        policy.afterPropertiesSet();
        assertThat(policy.supports(SensorType.SOIL_PH)).isFalse();
        assertThat(policy.supports(SensorType.TEMPERATURE)).isTrue();
        verifyNoInteractions(catalog, repository,
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase.class),
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog.class));
    }

    @Test
    void onRejectsMissingSourcePrerequisitesBeforeSchemaAccess() {
        var catalog = mock(MqttSoilCatalog.class);
        var repository = mock(MqttSoilRepository.class);
        var policy = new MqttSoilPolicy(new MqttSoilSettings(true), new SourceIdentityProperties(false, false),
                new ZoneSourceSettings(true), new FarmVisualSettings(true), catalog, repository,
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase.class),
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog.class));
        assertThatThrownBy(policy::afterPropertiesSet).hasMessage("MS_SOURCE_CONFIG_DISABLED");
        verifyNoInteractions(catalog, repository,
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase.class),
                mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog.class));
    }

    @Test
    void startupVerifiesCatalogsOnceWhileFiveMetricDeliveriesKeepAdmissionLive() {
        var catalog = mock(MqttSoilCatalog.class);
        var repository = mock(MqttSoilRepository.class);
        var database = mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase.class);
        var zsCatalog = mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog.class);
        org.mockito.Mockito.doAnswer(call -> {
            ((java.util.function.Supplier<?>) call.getArgument(1)).get();
            return null;
        }).when(database).transaction(org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.any());
        var policy = new MqttSoilPolicy(new MqttSoilSettings(true), new SourceIdentityProperties(true, false),
                new ZoneSourceSettings(true), new FarmVisualSettings(true), catalog, repository, database, zsCatalog);
        assertThat(policy.ready()).isFalse();
        assertThatThrownBy(policy::requireReady).hasMessage("MS_SCHEMA_NOT_READY");
        verifyNoInteractions(catalog, repository, database, zsCatalog);
        policy.afterPropertiesSet();
        for (int message = 0; message < 20; message++) {
            for (int metric = 0; metric < 5; metric++) {
                policy.requireReady();
                assertThat(policy.ready()).isTrue();
                policy.admission(1L, 2L, "durian/TEST-ms/sensors");
            }
        }
        org.mockito.Mockito.verify(catalog, org.mockito.Mockito.times(1)).requireReady();
        org.mockito.Mockito.verify(zsCatalog, org.mockito.Mockito.times(1)).requireReady();
        org.mockito.Mockito.verify(database, org.mockito.Mockito.times(1))
                .transaction(org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.times(100))
                .admission(1L, 2L, "durian/TEST-ms/sensors");
        org.mockito.Mockito.verifyNoMoreInteractions(catalog, database, zsCatalog, repository);
    }

    @Test
    void failedStartupNeverOpensReadinessOrAdmission() {
        var catalog = mock(MqttSoilCatalog.class);
        var repository = mock(MqttSoilRepository.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("TEST catalog drift")).when(catalog).requireReady();
        var database = mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase.class);
        var zsCatalog = mock(ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog.class);
        var policy = new MqttSoilPolicy(new MqttSoilSettings(true), new SourceIdentityProperties(true, false),
                new ZoneSourceSettings(true), new FarmVisualSettings(true), catalog, repository, database, zsCatalog);
        assertThatThrownBy(policy::afterPropertiesSet).hasMessage("TEST catalog drift");
        assertThat(policy.ready()).isFalse();
        assertThatThrownBy(() -> policy.admission(1, 2, "durian/TEST-ms/sensors"))
                .hasMessage("MS_SCHEMA_NOT_READY");
        verifyNoInteractions(repository, database, zsCatalog);
    }

    @Test
    void catalogBindsThreeExactResourceFunctionBodies() {
        var source = mock(SourceSchemaCheck.class);
        when(source.legacyUniquePresent()).thenReturn(true);
        var repository = mock(MqttSoilRepository.class);
        when(repository.guardsMatch(anyMap())).thenAnswer(call -> {
            java.util.Map<String, String> hashes = call.getArgument(0);
            assertThat(hashes.keySet()).containsExactlyInAnyOrder("ms_stream_basis_guard", "ms_reading_basis_guard",
                    "ms_sensor_unit_guard");
            assertThat(hashes.values()).allMatch(s -> s.matches("[a-f0-9]{32}"));
            return true;
        });
        new MqttSoilCatalog(repository, source).requireReady();
    }
}
