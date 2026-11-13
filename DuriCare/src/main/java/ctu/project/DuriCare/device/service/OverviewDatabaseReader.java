package ctu.project.DuriCare.device.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.dto.LatestInsightResponse;
import ctu.project.DuriCare.device.dto.MetricResponse;
import ctu.project.DuriCare.device.dto.OverviewResponse;
import ctu.project.DuriCare.device.dto.TrendPoint;
import ctu.project.DuriCare.device.dto.ZoneAlertCountsResponse;
import ctu.project.DuriCare.device.dto.ZoneMetricsResponse;
import ctu.project.DuriCare.device.dto.ZoneOverviewResponse;
import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.entity.Farm;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.enums.MetricStatus;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.FarmRepository;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;
import ctu.project.DuriCare.device.repository.SensorRepository;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import ctu.project.DuriCare.device.repository.ZoneSoilMoistureTrendProjection;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OverviewDatabaseReader {
    private final ZoneRepository zoneRepository;
    private final FarmRepository farmRepository;
    private final TreeRepository treeRepository;
    private final SensorRepository sensorRepository;
    private final SensorReadingRepository sensorReadingRepository;
    private final AlertRepository alertRepository;
    private final ThresholdPolicy thresholdPolicy;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;
    private final ctu.project.DuriCare.device.iotlab.IotLabMappingProgressRepository mappingProgress;

    @Value("${overview.stale-after-minutes:60}")
    private long staleAfterMinutes = 60;

    @Value("${agentic-alert.max-age-hours:12}")
    private long insightMaxAgeHours = 12;

    @Transactional(readOnly = true)
    public Snapshot read(Long farmId, Integer trendHours) {
        currentUser.assertFarmAccess(farmId);
        Instant now = Instant.now();

        // 1. Fetch all zones
        List<Zone> zones = zoneRepository.findByFarm_IdOrderByCodeAsc(farmId);
        Farm farm = farmRepository.findById(farmId)
                .orElseThrow(() -> new ctu.project.DuriCare.device.exception.ResourceNotFoundException("Farm not found"));
        String farmName = farm != null ? farm.getName() : null;

        // Copy only scalar location values. No entity crosses the transaction boundary.
        var location = new WeatherService.Location(farm.getId(), farm.getLatitude(), farm.getLongitude());

        // 2. Fetch all trees ordered by ID, grouped by zone ID
        List<Tree> allTrees = treeRepository.findByZone_Farm_IdOrderByIdAsc(farmId);
        Map<Long, List<Tree>> treesByZoneId = allTrees.stream()
                .filter(t -> t.getZone() != null && t.getZone().getId() != null)
                .collect(Collectors.groupingBy(t -> t.getZone().getId()));

        // 3. Fetch all sensors, grouped by zone ID and sensor type
        List<Sensor> allSensors = sensorRepository.findByZone_Farm_Id(farmId);
        Map<Long, Map<SensorType, Sensor>> sensorsByZoneIdAndType = allSensors.stream()
                .filter(s -> s.getZone() != null && s.getZone().getId() != null && s.getType() != null)
                .collect(Collectors.groupingBy(
                        s -> s.getZone().getId(),
                        Collectors.toMap(Sensor::getType, s -> s, (s1, s2) -> s1)));

        // 4. Fetch latest readings for all sensors
        List<SensorReading> latestReadings = sensorReadingRepository.findLatestReadingsForFarm(farmId);
        Map<Long, SensorReading> latestReadingBySensorId = latestReadings.stream()
                .filter(r -> r.getSensor() != null && r.getSensor().getId() != null)
                .collect(Collectors.toMap(r -> r.getSensor().getId(), r -> r, (r1, r2) -> r1));

        // 5. Fetch all unresolved alerts
        List<Alert> unresolvedAlerts = alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(farmId);
        int totalUnresolvedAlerts = unresolvedAlerts.size();

        Map<Long, List<Alert>> unresolvedAlertsByZoneId = unresolvedAlerts.stream()
                .filter(a -> a.getZone() != null && a.getZone().getId() != null)
                .collect(Collectors.groupingBy(a -> a.getZone().getId()));

        // 6. Never present an expired assessment as current, even after cleanup resolves it.
        LatestInsightResponse latestInsight = alertRepository
                .findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(farmId, AlertSource.AGENTIC)
                .filter(a -> a.getCreatedAt() != null
                        && !a.getCreatedAt().isBefore(now.minus(Duration.ofHours(insightMaxAgeHours))))
                .map(a -> new LatestInsightResponse(
                        a.getZone() != null ? a.getZone().getCode() : null,
                        a.getMessage(),
                        a.getCreatedAt()))
                .orElse(null);

        // 7. Optional soil moisture hourly trend for all zones (grouped native query, no per-zone loops)
        Map<Long, List<TrendPoint>> trendsByZoneId = null;
        if (trendHours != null && trendHours > 0) {
            Instant since = now.minus(Duration.ofHours(trendHours));
            List<ZoneSoilMoistureTrendProjection> trendProjections =
                    sensorReadingRepository.findSoilMoistureHourlyAveragesForFarm(farmId, since);

            trendsByZoneId = trendProjections.stream()
                    .collect(Collectors.groupingBy(
                            ZoneSoilMoistureTrendProjection::getZoneId,
                            Collectors.mapping(
                                    p -> new TrendPoint(
                                            p.getT(),
                                            p.getV() != null ? Math.round(p.getV() * 10.0) / 10.0 : null),
                                    Collectors.toList())));
        }

        // Display-only mapping metadata, batched and farm-scoped. Slowest known stream cadence per zone.
        Map<Long, Double> cadenceByZone = mappingProgress.findObservedCadencesForFarm(farmId).stream()
                .filter(c -> c.getObservedCadenceMillis() != null)
                .collect(Collectors.toMap(c -> c.getZoneId(), c -> c.getObservedCadenceMillis() / 1000.0));

        // 8. Assemble ZoneOverviewResponses
        List<ZoneOverviewResponse> zoneResponses = new ArrayList<>();
        for (Zone zone : zones) {
            Long zoneId = zone.getId();
            List<Tree> zoneTrees = treesByZoneId.getOrDefault(zoneId, List.of());
            Tree repTree = zoneTrees.isEmpty() ? null : zoneTrees.get(0);

            GrowthStage growthStage = repTree != null ? repTree.getGrowthStage() : null;
            String variety = repTree != null ? repTree.getVariety() : null;
            LocalDate plantingDate = repTree != null ? repTree.getPlantingDate() : null;

            Map<SensorType, Sensor> zoneSensors = sensorsByZoneIdAndType.getOrDefault(zoneId, Map.of());

            MetricResponse tempMetric = buildMetric(
                    zoneSensors.get(SensorType.TEMPERATURE),
                    latestReadingBySensorId,
                    now,
                    "C",
                    thresholdPolicy.getTemperatureRange());

            MetricResponse humMetric = buildMetric(
                    zoneSensors.get(SensorType.HUMIDITY),
                    latestReadingBySensorId,
                    now,
                    "%",
                    thresholdPolicy.getAirHumidityRange());

            MetricResponse soilMetric = buildMetric(
                    zoneSensors.get(SensorType.SOIL_MOISTURE),
                    latestReadingBySensorId,
                    now,
                    "%",
                    thresholdPolicy.getSoilMoistureRange(growthStage));

            ZoneMetricsResponse metrics = new ZoneMetricsResponse(tempMetric, humMetric, soilMetric);

            List<Alert> zoneAlerts = unresolvedAlertsByZoneId.getOrDefault(zoneId, List.of());
            int hardCount = (int) zoneAlerts.stream().filter(a -> a.getSource() == AlertSource.HARD).count();
            int agenticCount = (int) zoneAlerts.stream().filter(a -> a.getSource() == AlertSource.AGENTIC).count();
            ZoneAlertCountsResponse alertCounts = new ZoneAlertCountsResponse(hardCount, agenticCount);

            List<TrendPoint> soilMoistureTrend = (trendsByZoneId != null)
                    ? trendsByZoneId.getOrDefault(zoneId, List.of())
                    : null;

            zoneResponses.add(new ZoneOverviewResponse(
                    zone.getCode(),
                    zone.getName(),
                    growthStage,
                    variety,
                    plantingDate,
                    metrics,
                    alertCounts,
                    soilMoistureTrend,
                    cadenceByZone.get(zoneId),
                    SoilProfileService.profileForOverview(zoneSensors, latestReadingBySensorId,
                            now, staleAfterMinutes, thresholdPolicy)));
        }

        return new Snapshot(new OverviewResponse(farmName, now, totalUnresolvedAlerts, null,
                List.copyOf(zoneResponses), latestInsight), location);
    }

    public record Snapshot(OverviewResponse overview, WeatherService.Location location) { }

    private MetricResponse buildMetric(
            Sensor sensor,
            Map<Long, SensorReading> latestReadingBySensorId,
            Instant now,
            String defaultUnit,
            ThresholdPolicy.ThresholdRange targetRange) {

        String unit = (sensor != null && sensor.getUnit() != null) ? sensor.getUnit() : defaultUnit;
        Double targetMin = targetRange != null ? targetRange.min() : null;
        Double targetMax = targetRange != null ? targetRange.max() : null;

        SensorReading reading = (sensor != null) ? latestReadingBySensorId.get(sensor.getId()) : null;
        if (reading == null || reading.getRecordAt() == null) {
            return new MetricResponse(null, unit, null, MetricStatus.NO_SIGNAL, targetMin, targetMax, reading == null ? null : reading.getSource());
        }

        Instant recordedAt = reading.getRecordAt();
        Double value = reading.getValue();

        if (recordedAt.isBefore(now.minus(Duration.ofMinutes(staleAfterMinutes)))) {
            return new MetricResponse(value, unit, recordedAt, MetricStatus.NO_SIGNAL, targetMin, targetMax, reading.getSource());
        }

        if (sensor == null || sensor.getType() == null || !thresholdPolicy.isPlausible(sensor.getType(), value)) {
            return new MetricResponse(value, unit, recordedAt, MetricStatus.SENSOR_ERROR, targetMin, targetMax, reading.getSource());
        }

        MetricStatus status = thresholdPolicy.evaluateStatus(value, targetRange);
        return new MetricResponse(value, unit, recordedAt, status, targetMin, targetMax, reading.getSource());
    }

    public void setStaleAfterMinutes(long staleAfterMinutes) {
        this.staleAfterMinutes = staleAfterMinutes;
    }
}
