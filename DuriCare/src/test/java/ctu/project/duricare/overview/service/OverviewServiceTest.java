package ctu.project.duricare.overview.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.overview.dto.OverviewResponse;
import ctu.project.duricare.overview.dto.ZoneOverviewResponse;
import ctu.project.duricare.overview.repository.OverviewDatabaseReader;
import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.repository.ZoneSoilMoistureTrendProjection;
import ctu.project.duricare.weather.dto.WeatherResponse;
import ctu.project.duricare.weather.service.WeatherService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OverviewServiceTest {
    @Test
    void overviewSoilProfileIsOptionalAndHasRawValuesWithNoTargetErrorAndNoSignal() {
        var zone = Zone.builder().id(10L).code("TEST-SOIL").build();
        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone));
        assertNull(overviewService.getOverview(1L, null).zones().get(0).soilProfile());
        var ph = new Sensor();
        ph.setId(97L);
        ph.setZone(zone);
        ph.setType(SensorType.SOIL_PH);
        ph.setUnit("NONE");
        var n = new Sensor();
        n.setId(99L);
        n.setZone(zone);
        n.setType(SensorType.SOIL_N);
        n.setUnit("mg/kg");
        var ec = new Sensor();
        ec.setId(96L);
        ec.setZone(zone);
        ec.setType(SensorType.SOIL_EC);
        ec.setUnit("µS/cm");
        var phRow = new SensorReading();
        phRow.setSensor(ph);
        phRow.setValue(9.0);
        phRow.setSource("IOTLAB");
        phRow.setRecordAt(Instant.now().minusSeconds(30));
        var nRow = new SensorReading();
        nRow.setSensor(n);
        nRow.setValue(-1.0);
        nRow.setRecordAt(phRow.getRecordAt());
        var ecRow = new SensorReading();
        ecRow.setSensor(ec);
        ecRow.setValue(122.5);
        ecRow.setRecordAt(Instant.now().minusSeconds(7200));
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of(ph, n, ec));
        when(sensorReadingRepository.findLatestReadingsForFarm(1L)).thenReturn(List.of(phRow, nRow, ecRow));
        var result = overviewService.getOverview(1L, null).zones().get(0);
        assertEquals(MetricStatus.NO_TARGET, result.soilProfile().ph().status());
        assertEquals(9.0, result.soilProfile().ph().value());
        assertNull(result.soilProfile().ph().unit());
        assertEquals("IOTLAB", result.soilProfile().ph().source());
        assertEquals(MetricStatus.SENSOR_ERROR, result.soilProfile().n().status());
        assertEquals(MetricStatus.NO_SIGNAL, result.soilProfile().ec().status());
        assertEquals(MetricStatus.NO_SIGNAL, result.soilProfile().p().status());
        assertEquals(MetricStatus.NO_SIGNAL, result.metrics().temperature().status());
        var json = new ObjectMapper().valueToTree(result);
        assertEquals(5, json.path("soilProfile").size());
        assertEquals(12, json.path("soilProfile").path("ph").size());
        assertTrue(json.path("soilProfile").path("ph").path("sourceStreamId").isNull());
        assertTrue(json.path("soilProfile").path("ph").path("publicProviderLabel").isNull());
        assertEquals("UNSPECIFIED", json.path("soilProfile").path("ph").path("dataBasis").asString());
    }

    private final ZoneRepository zoneRepository = mock(ZoneRepository.class);
    private final FarmRepository farmRepository = mock(FarmRepository.class);
    private final TreeRepository treeRepository = mock(TreeRepository.class);
    private final SensorRepository sensorRepository = mock(SensorRepository.class);
    private final SensorReadingRepository sensorReadingRepository = mock(SensorReadingRepository.class);
    private final AlertRepository alertRepository = mock(AlertRepository.class);
    private final ThresholdPolicy thresholdPolicy = new ThresholdPolicy();
    private final WeatherService weatherService = mock(WeatherService.class);

    private final IotLabMappingProgressRepository mappingProgress = mock(IotLabMappingProgressRepository.class);
    private OverviewService overviewService;

    @BeforeEach
    void setUp() {
        overviewService = new OverviewService(new OverviewDatabaseReader(zoneRepository, farmRepository, treeRepository,
                sensorRepository, sensorReadingRepository, alertRepository, thresholdPolicy,
                AuthTestSupport.adminContext(), mappingProgress), weatherService, mock(EntityManagerFactory.class));
        when(farmRepository.findById(1L)).thenReturn(Optional.of(Farm.builder().id(1L).build()));
    }

    @Test
    void expiredInsightIsNotPresentedAsCurrentEvenIfResolved() {
        Alert stale = new Alert();
        stale.setCreatedAt(Instant.now().minus(21, ChronoUnit.DAYS));
        stale.setSource(AlertSource.AGENTIC);
        stale.setResolved(true);
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.of(stale));
        assertNull(overviewService.getOverview(1L, null).latestInsight());
    }

    @Test
    void getOverview_aggregatesDataCorrectly() {
        Farm farm = Farm.builder().id(1L).name("Vuon Sau Rieng Cai Mon").latitude(10.2).longitude(105.7).build();
        Zone zone1 = Zone.builder().id(10L).code("ZONE-01").name("Khu A").farm(farm).build();

        Tree tree1 = new Tree();
        tree1.setId(100L);
        tree1.setZone(zone1);
        tree1.setVariety("Ri6");
        tree1.setPlantingDate(LocalDate.of(2022, 3, 15));
        tree1.setGrowthStage(GrowthStage.RA_HOA); // 70..80

        Tree tree2 = new Tree();
        tree2.setId(101L);
        tree2.setZone(zone1);
        tree2.setVariety("Monthong");
        tree2.setGrowthStage(GrowthStage.DAU_TRAI);

        Sensor tempSensor = new Sensor();
        tempSensor.setId(1L);
        tempSensor.setZone(zone1);
        tempSensor.setType(SensorType.TEMPERATURE);
        tempSensor.setUnit("C");

        Sensor humSensor = new Sensor();
        humSensor.setId(2L);
        humSensor.setZone(zone1);
        humSensor.setType(SensorType.HUMIDITY);
        humSensor.setUnit("%");

        Sensor soilSensor = new Sensor();
        soilSensor.setId(3L);
        soilSensor.setZone(zone1);
        soilSensor.setType(SensorType.SOIL_MOISTURE);
        soilSensor.setUnit("%");

        Instant now = Instant.now();

        SensorReading tempReading = new SensorReading();
        tempReading.setId(10L);
        tempReading.setSensor(tempSensor);
        tempReading.setValue(28.0); // within [24..30] -> NORMAL
        tempReading.setRecordAt(now.minus(5, ChronoUnit.MINUTES));

        SensorReading humReading = new SensorReading();
        humReading.setId(11L);
        humReading.setSensor(humSensor);
        humReading.setValue(70.0); // below [75..85] -> LOW
        humReading.setRecordAt(now.minus(10, ChronoUnit.MINUTES));

        SensorReading soilReading = new SensorReading();
        soilReading.setId(12L);
        soilReading.setSensor(soilSensor);
        soilReading.setValue(85.0); // above [70..80] -> HIGH
        soilReading.setRecordAt(now.minus(2, ChronoUnit.MINUTES));

        Alert hardAlert = new Alert(50L, zone1, "TEMPERATURE", "INFO", AlertSource.HARD, "Hot",
                now.minus(1, ChronoUnit.HOURS), false);
        Alert agenticAlert = new Alert(51L, zone1, "AGENTIC_ASSESSMENT", "WARNING", AlertSource.AGENTIC,
                "Need fertilizer", now.minus(30, ChronoUnit.MINUTES), false);

        WeatherResponse mockWeather = new WeatherResponse(29.5, 78.0, 1, 40, 12.0, now, "Open-Meteo");

        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone1));
        when(treeRepository.findByZone_Farm_IdOrderByIdAsc(1L)).thenReturn(List.of(tree1, tree2));
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of(tempSensor, humSensor, soilSensor));
        when(sensorReadingRepository.findLatestReadingsForFarm(1L))
                .thenReturn(List.of(tempReading, humReading, soilReading));
        when(alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(agenticAlert, hardAlert));
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.of(agenticAlert));
        when(weatherService
                .getForLocation(new WeatherService.Location(farm.getId(), farm.getLatitude(), farm.getLongitude())))
                .thenReturn(mockWeather);
        when(farmRepository.findById(1L)).thenReturn(Optional.of(farm));

        OverviewResponse response = overviewService.getOverview(1L, null);

        assertEquals("Vuon Sau Rieng Cai Mon", response.farmName());
        assertEquals(2, response.totalUnresolvedAlerts());
        assertNotNull(response.generatedAt());

        // Weather
        assertNotNull(response.weather());
        assertEquals(29.5, response.weather().temperature());
        assertEquals(78.0, response.weather().humidity());
        assertEquals("Open-Meteo", response.weather().source());

        // Latest insight
        assertNotNull(response.latestInsight());
        assertEquals("ZONE-01", response.latestInsight().zoneCode());
        assertEquals("Need fertilizer", response.latestInsight().message());

        // Zones
        assertEquals(1, response.zones().size());
        ZoneOverviewResponse z = response.zones().get(0);
        assertEquals("ZONE-01", z.code());
        assertEquals("Khu A", z.name());
        assertEquals("Ri6", z.variety()); // from tree1
        assertEquals(LocalDate.of(2022, 3, 15), z.plantingDate());
        assertEquals(GrowthStage.RA_HOA, z.growthStage());
        assertNull(z.soilMoistureTrend()); // omitted when trendHours is absent

        // Alerts per zone
        assertEquals(1, z.alerts().hard());
        assertEquals(1, z.alerts().agentic());

        // Metrics: Temperature (NORMAL)
        assertEquals(28.0, z.metrics().temperature().value());
        assertEquals("C", z.metrics().temperature().unit());
        assertEquals(MetricStatus.NORMAL, z.metrics().temperature().status());
        assertEquals(24.0, z.metrics().temperature().targetMin());
        assertEquals(30.0, z.metrics().temperature().targetMax());

        // Metrics: Humidity (LOW: 70 < 75)
        assertEquals(70.0, z.metrics().humidity().value());
        assertEquals("%", z.metrics().humidity().unit());
        assertEquals(MetricStatus.LOW, z.metrics().humidity().status());
        assertEquals(75.0, z.metrics().humidity().targetMin());
        assertEquals(85.0, z.metrics().humidity().targetMax());

        // Metrics: Soil Moisture (HIGH: 85 > 80)
        assertEquals(85.0, z.metrics().soilMoisture().value());
        assertEquals("%", z.metrics().soilMoisture().unit());
        assertEquals(MetricStatus.HIGH, z.metrics().soilMoisture().status());
        assertEquals(70.0, z.metrics().soilMoisture().targetMin());
        assertEquals(80.0, z.metrics().soilMoisture().targetMax());
    }

    @Test
    void getOverview_withTrendHours_returnsGroupedSoilMoistureTrend() {
        Farm farm = Farm.builder().id(1L).name("Farm Cai Mon").build();
        Zone zone1 = Zone.builder().id(10L).code("ZONE-01").farm(farm).build();
        Zone zone2 = Zone.builder().id(20L).code("ZONE-02").farm(farm).build();

        Instant t1 = Instant.parse("2026-09-28T10:00:00Z");
        Instant t2 = Instant.parse("2026-09-28T11:00:00Z");

        ZoneSoilMoistureTrendProjection p1 = mock(ZoneSoilMoistureTrendProjection.class);
        when(p1.getZoneId()).thenReturn(10L);
        when(p1.getT()).thenReturn(t1);
        when(p1.getV()).thenReturn(65.34);

        ZoneSoilMoistureTrendProjection p2 = mock(ZoneSoilMoistureTrendProjection.class);
        when(p2.getZoneId()).thenReturn(10L);
        when(p2.getT()).thenReturn(t2);
        when(p2.getV()).thenReturn(64.81);

        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone1, zone2));
        when(treeRepository.findByZone_Farm_IdOrderByIdAsc(1L)).thenReturn(List.of());
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of());
        when(sensorReadingRepository.findLatestReadingsForFarm(1L)).thenReturn(List.of());
        when(alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.empty());
        when(sensorReadingRepository.findSoilMoistureHourlyAveragesForFarm(eq(1L), any())).thenReturn(List.of(p1, p2));

        OverviewResponse response = overviewService.getOverview(1L, 24);

        verify(sensorReadingRepository, times(1)).findSoilMoistureHourlyAveragesForFarm(eq(1L), any());

        assertEquals(2, response.zones().size());

        // zone 1 has 2 points rounded to 1 decimal
        var z1 = response.zones().get(0);
        assertNotNull(z1.soilMoistureTrend());
        assertEquals(2, z1.soilMoistureTrend().size());
        assertEquals(t1, z1.soilMoistureTrend().get(0).t());
        assertEquals(65.3, z1.soilMoistureTrend().get(0).v());
        assertEquals(t2, z1.soilMoistureTrend().get(1).t());
        assertEquals(64.8, z1.soilMoistureTrend().get(1).v());

        // zone 2 has empty list
        var z2 = response.zones().get(1);
        assertNotNull(z2.soilMoistureTrend());
        assertTrue(z2.soilMoistureTrend().isEmpty());
    }

    @Test
    void metricStatus_staleReading_returnsNoSignal() {
        Zone zone = Zone.builder().id(1L).code("Z1").build();
        Sensor sensor = new Sensor();
        sensor.setId(1L);
        sensor.setZone(zone);
        sensor.setType(SensorType.TEMPERATURE);
        sensor.setUnit("C");

        Instant staleTime = Instant.now().minus(70, ChronoUnit.MINUTES);
        SensorReading staleReading = new SensorReading();
        staleReading.setId(10L);
        staleReading.setSensor(sensor);
        staleReading.setValue(26.0);
        staleReading.setRecordAt(staleTime);

        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone));
        when(treeRepository.findByZone_Farm_IdOrderByIdAsc(1L)).thenReturn(List.of());
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of(sensor));
        when(sensorReadingRepository.findLatestReadingsForFarm(1L)).thenReturn(List.of(staleReading));
        when(alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.empty());

        OverviewResponse response = overviewService.getOverview(1L, null);
        var tempMetric = response.zones().get(0).metrics().temperature();

        assertEquals(MetricStatus.NO_SIGNAL, tempMetric.status());
        assertEquals(26.0, tempMetric.value());
        assertEquals(staleTime, tempMetric.recordedAt());
    }

    @Test
    void metricStatus_outsidePlausibleRange_returnsSensorError() {
        Zone zone = Zone.builder().id(1L).code("Z1").build();
        Sensor sensor = new Sensor();
        sensor.setId(1L);
        sensor.setZone(zone);
        sensor.setType(SensorType.TEMPERATURE);
        sensor.setUnit("C");

        SensorReading errorReading = new SensorReading();
        errorReading.setId(10L);
        errorReading.setSensor(sensor);
        errorReading.setValue(75.0); // plausible is [5..50]
        errorReading.setRecordAt(Instant.now().minus(5, ChronoUnit.MINUTES));

        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone));
        when(treeRepository.findByZone_Farm_IdOrderByIdAsc(1L)).thenReturn(List.of());
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of(sensor));
        when(sensorReadingRepository.findLatestReadingsForFarm(1L)).thenReturn(List.of(errorReading));
        when(alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.empty());

        OverviewResponse response = overviewService.getOverview(1L, null);
        var tempMetric = response.zones().get(0).metrics().temperature();

        assertEquals(MetricStatus.SENSOR_ERROR, tempMetric.status());
        assertEquals(75.0, tempMetric.value());
    }

    @Test
    void metricStatus_missingReading_returnsNoSignalWithNullValue() {
        Zone zone = Zone.builder().id(1L).code("Z1").build();
        Sensor sensor = new Sensor();
        sensor.setId(1L);
        sensor.setZone(zone);
        sensor.setType(SensorType.TEMPERATURE);
        sensor.setUnit("C");

        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of(zone));
        when(treeRepository.findByZone_Farm_IdOrderByIdAsc(1L)).thenReturn(List.of());
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of(sensor));
        when(sensorReadingRepository.findLatestReadingsForFarm(1L)).thenReturn(List.of());
        when(alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.empty());

        OverviewResponse response = overviewService.getOverview(1L, null);
        var tempMetric = response.zones().get(0).metrics().temperature();

        assertEquals(MetricStatus.NO_SIGNAL, tempMetric.status());
        assertNull(tempMetric.value());
        assertNull(tempMetric.recordedAt());
        assertEquals(24.0, tempMetric.targetMin());
        assertEquals(30.0, tempMetric.targetMax());
    }

    @Test
    void emptyDatabase_returnsEmptyOverview() {
        when(zoneRepository.findByFarm_IdOrderByCodeAsc(1L)).thenReturn(List.of());
        when(farmRepository.findAll()).thenReturn(List.of());
        when(treeRepository.findByZone_Farm_IdOrderByIdAsc(1L)).thenReturn(List.of());
        when(sensorRepository.findByZone_Farm_Id(1L)).thenReturn(List.of());
        when(sensorReadingRepository.findLatestReadingsForFarm(1L)).thenReturn(List.of());
        when(alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(alertRepository.findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC))
                .thenReturn(Optional.empty());

        OverviewResponse response = overviewService.getOverview(1L, null);

        assertNull(response.farmName());
        assertNull(response.weather());
        assertEquals(0, response.totalUnresolvedAlerts());
        assertTrue(response.zones().isEmpty());
        assertNull(response.latestInsight());
    }
}
