package ctu.project.duricare.telemetry.source;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;
import ctu.project.duricare.overview.repository.OverviewDatabaseReader;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.service.SoilProfileService;
import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;
import ctu.project.duricare.telemetry.source.service.ReadingLineageService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MetricLineageWiringTest {
    private final ZoneScopeLookup scope = mock(ZoneScopeLookup.class);
    private final CurrentUserContext users = new CurrentUserContext(scope);
    private final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    private final ReadingLineageService lineage = mock(ReadingLineageService.class);
    private final ZoneRepository zones = mock(ZoneRepository.class);
    private final FarmRepository farms = mock(FarmRepository.class);
    private final TreeRepository trees = mock(TreeRepository.class);
    private final SensorRepository sensors = mock(SensorRepository.class);
    private final AlertRepository alerts = mock(AlertRepository.class);
    private final IotLabMappingProgressRepository progress = mock(IotLabMappingProgressRepository.class);
    private final Farm farm = Farm.builder().id(1L).name("TEST-FARM").build();
    private final Zone zone = Zone.builder().id(2L).code("TEST-LINEAGE").farm(farm).build();

    private OverviewDatabaseReader overview() {
        return new OverviewDatabaseReader(zones, farms, trees, sensors, readings, alerts, new ThresholdPolicy(), users,
                progress, null, lineage);
    }

    @Test
    void authorizedOverviewBindsBothMetricKindsToExactSelectedRows() {
        var moisture = row(10L, SensorType.SOIL_MOISTURE, 49.94);
        var ph = row(11L, SensorType.SOIL_PH, 6.2);
        var rows = List.of(moisture, ph);
        when(zones.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone));
        when(farms.findById(1L)).thenReturn(Optional.of(farm));
        when(sensors.findByZone_Farm_Id(1L)).thenReturn(List.of(moisture.getSensor(), ph.getSensor()));
        when(readings.findLatestReadingsForFarm(1L)).thenReturn(rows);
        when(lineage.labels(rows)).thenReturn(Map.of(10L, labels(moisture), 11L, labels(ph)));
        try (var ignored = identity(Role.OWNER, 1L)) {
            var result = overview().read(1L, null).overview().zones().get(0);
            assertThat(result.metrics().soilMoisture().value()).isEqualTo(49.94);
            assertThat(result.metrics().soilMoisture().sourceStreamId()).isEqualTo(110L);
            assertThat(result.metrics().soilMoisture().publicStreamLabel()).isEqualTo("SOIL_MOISTURE #110");
            assertThat(result.soilProfile().ph().sourceAssignmentId()).isEqualTo(211L);
            assertThat(result.soilProfile().ph().dataBasis()).isEqualTo("SYNTHETIC_TEST");
            assertThat(result.metrics().temperature().sourceStreamId()).isNull();
        }
        verify(lineage).labels(rows);
    }

    @Test
    void deniedOverviewNeverReadsOrEnrichesOtherFarm() {
        try (var ignored = identity(Role.OWNER, 99L)) {
            assertThatThrownBy(() -> overview().read(1L, null)).isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(readings, lineage, farms, zones, sensors, progress, trees, alerts);
    }

    @Test
    void soilProfileBindsSelectedRowAndPreservesSevenDayStatistics() {
        var ph = row(11L, SensorType.SOIL_PH, 6.2);
        when(scope.findFarmIdByCode(zone.getCode())).thenReturn(Optional.of(1L));
        when(readings.findLatestForZoneTypes(zone.getCode(), SoilProfileService.TYPES)).thenReturn(List.of(ph));
        var clock = Clock.fixed(ph.getRecordAt(), ZoneOffset.UTC);
        when(readings.findHistoryForZoneTypes(zone.getCode(), SoilProfileService.TYPES,
                clock.instant().minusSeconds(604800), clock.instant())).thenReturn(List.of(ph));
        when(lineage.labels(List.of(ph))).thenReturn(Map.of(11L, labels(ph)));
        var service = new SoilProfileService(users, readings, new ThresholdPolicy(), clock, null, lineage);
        try (var ignored = identity(Role.OWNER, 1L)) {
            var result = service.getSoilProfile(zone.getCode());
            assertThat(result.ph().latest().publicProviderLabel()).isEqualTo("TEST public provider");
            assertThat(result.ph().latest().sourceStreamId()).isEqualTo(111L);
            assertThat(result.ph().sevenDays().mean()).isEqualTo(6.2);
            assertThat(result.ph().sevenDays().points()).isOne();
            assertThat(result.ph().sevenDays().containsSynthetic()).isTrue();
            assertThat(result.k().latest().value()).isNull();
        }
        verify(lineage).labels(List.of(ph));
    }

    @Test
    void crossFarmExpertAndAnonymousSoilAccessNeverReachEnrichment() {
        when(scope.findFarmIdByCode(zone.getCode())).thenReturn(Optional.of(1L));
        var service = new SoilProfileService(users, readings, new ThresholdPolicy(), Clock.systemUTC(), null, lineage);
        try (var ignored = identity(Role.OWNER, 99L)) {
            assertThatThrownBy(() -> service.getSoilProfile(zone.getCode())).isInstanceOf(ForbiddenException.class);
        }
        try (var ignored = identity(Role.EXPERT, null)) {
            assertThatThrownBy(() -> service.getSoilProfile(zone.getCode())).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> overview().read(1L, null)).isInstanceOf(ForbiddenException.class);
        }
        assertThatThrownBy(() -> service.getSoilProfile(zone.getCode()))
                .isInstanceOf(org.springframework.security.core.AuthenticationException.class);
        verifyNoInteractions(readings, lineage);
    }

    private CurrentUserContext.Scope identity(Role role, Long farmId) {
        return users.withIdentity(new CurrentUserContext.Identity("test@invalid", role, farmId, false));
    }

    private SensorReading row(long id, SensorType type, double value) {
        var sensor = new Sensor();
        sensor.setId(id);
        sensor.setZone(zone);
        sensor.setType(type);
        sensor.setUnit(type == SensorType.SOIL_PH ? "NONE" : "%");
        var reading = new SensorReading();
        reading.setId(id);
        reading.setSensor(sensor);
        reading.setValue(value);
        reading.setRecordAt(Instant.now().minusSeconds(30));
        reading.setSourceStreamId(id + 100);
        reading.setSourceAssignmentId(id + 200);
        reading.setDataBasis("SYNTHETIC_TEST");
        reading.setTimeBasis("SERVER_RECEIVED_TIME");
        reading.setIdentityAssurance("ROUTING_ONLY");
        return reading;
    }

    private PublicReadingLineage labels(SensorReading reading) {
        return new PublicReadingLineage(reading.getId(), reading.getSourceStreamId(), reading.getSourceAssignmentId(),
                "TEST public provider", reading.getSensor().getType() + " #" + reading.getSourceStreamId());
    }
}
