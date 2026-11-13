package ctu.project.DuriCare.device.service;

import java.time.Instant;
import java.util.*;

import ctu.project.DuriCare.auth.AuthTestSupport;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.*;
import ctu.project.DuriCare.device.iotlab.IotLabMappingProgressRepository;
import ctu.project.DuriCare.device.repository.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class ReadingDisplayMetadataTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final FarmRepository farms = mock(FarmRepository.class);
    final TreeRepository trees = mock(TreeRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final AlertRepository alerts = mock(AlertRepository.class);
    final WeatherService weather = mock(WeatherService.class);
    final IotLabMappingProgressRepository progress = mock(IotLabMappingProgressRepository.class);
    final OverviewService overview = new OverviewService(new OverviewDatabaseReader(zones, farms, trees, sensors, readings, alerts,
            new ThresholdPolicy(), AuthTestSupport.adminContext(), progress), weather, mock(jakarta.persistence.EntityManagerFactory.class));
    final Zone zone = Zone.builder().id(10L).code("TEST-DISPLAY").build();
    final JsonMapper json = JsonMapper.builder().build();

    ReadingDisplayMetadataTest() {
        when(zones.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone));
        when(zones.findByCode(zone.getCode())).thenReturn(Optional.of(zone));
        when(farms.findById(1L)).thenReturn(Optional.of(Farm.builder().id(1L).build()));
    }

    SensorReading row(String source) {
        var sensor = new Sensor();
        sensor.setId(1L);
        sensor.setZone(zone);
        sensor.setType(SensorType.TEMPERATURE);
        var row = new SensorReading();
        row.setId(1L);
        row.setSensor(sensor);
        row.setValue(27.0);
        row.setRecordAt(Instant.now());
        row.setSource(source);
        when(sensors.findByZone_Farm_Id(1L)).thenReturn(List.of(sensor));
        when(readings.findLatestReadingsForFarm(1L)).thenReturn(List.of(row));
        return row;
    }

    @Test
    void overviewIncludesRawSourceForIotLabMqttAndNullWithoutChangingStatus() {
        for (String source : new String[]{"IOTLAB", "MQTT", null}) {
            var row = row(source);
            var metric = overview.getOverview(1L, null).zones().get(0).metrics().temperature();
            assertThat(metric.source()).isEqualTo(source);
            assertThat(metric.value()).isEqualTo(row.getValue());
            assertThat(metric.recordedAt()).isEqualTo(row.getRecordAt());
            assertThat(metric.status()).isEqualTo(MetricStatus.NORMAL);
            var body = json.readTree(json.writeValueAsString(metric));
            assertThat(body.has("source")).isTrue();
            if (source == null) assertThat(body.get("source").isNull()).isTrue();
            else assertThat(body.get("source").asText()).isEqualTo(source);
        }
    }

    @Test
    void historyPointsAndLatestPreserveRawIotLabMqttAndNullSource() {
        var service = new SensorReadingQueryService(sensors, readings, zones,
                new ctu.project.DuriCare.config.ApiHistoryLimits(30, 20000, 100, 500));
        for (String source : new String[]{"IOTLAB", "MQTT", null}) {
            var row = row(source);
            when(readings.findApiHistory(eq(zone.getCode()), eq(SensorType.TEMPERATURE), any())).thenReturn(List.of(row));
            when(readings.findFirstBySensorZoneCodeAndSensorTypeOrderByRecordAtDesc(zone.getCode(), SensorType.TEMPERATURE)).thenReturn(Optional.of(row));
            assertThat(service.getReadings(zone.getCode(), SensorType.TEMPERATURE, null, null).get(0).source()).isEqualTo(source);
            assertThat(service.getLatest(zone.getCode(), SensorType.TEMPERATURE).source()).isEqualTo(source);
        }
    }

    @Test
    void cadenceIsConvertedFromStoredMillisecondsAndAbsentWithoutMapping() {
        row("MQTT");
        var noMapping = json.readTree(json.writeValueAsString(overview.getOverview(1L, null)));
        assertThat(noMapping.get("zones").get(0).has("observedCadenceSeconds")).isFalse();
        var cadence = mock(IotLabMappingProgressRepository.ZoneCadence.class);
        when(cadence.getZoneId()).thenReturn(10L);
        when(cadence.getObservedCadenceMillis()).thenReturn(1056462L);
        when(progress.findObservedCadencesForFarm(1L)).thenReturn(List.of(cadence));
        var mapped = overview.getOverview(1L, null).zones().get(0);
        assertThat(mapped.observedCadenceSeconds()).isEqualTo(1056.462);
        assertThat(json.readTree(json.writeValueAsString(mapped)).get("observedCadenceSeconds").asDouble()).isEqualTo(1056.462);
        when(cadence.getObservedCadenceMillis()).thenReturn(null);
        assertThat(overview.getOverview(1L, null).zones().get(0).observedCadenceSeconds()).isNull();
    }

    @Test
    void staleAndInvalidReadingsStillExposeTheirRawSource() {
        var row = row("IOTLAB");
        row.setRecordAt(Instant.now().minusSeconds(7200));
        var metric = overview.getOverview(1L, null).zones().get(0).metrics().temperature();
        assertThat(metric.source()).isEqualTo("IOTLAB");
        assertThat(metric.status()).isEqualTo(MetricStatus.NO_SIGNAL);
        row.setRecordAt(Instant.now());
        row.setValue(99.0);
        metric = overview.getOverview(1L, null).zones().get(0).metrics().temperature();
        assertThat(metric.source()).isEqualTo("IOTLAB");
        assertThat(metric.status()).isEqualTo(MetricStatus.SENSOR_ERROR);
    }
}
