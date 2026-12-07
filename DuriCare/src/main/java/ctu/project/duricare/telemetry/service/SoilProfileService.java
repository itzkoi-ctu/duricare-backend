package ctu.project.duricare.telemetry.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.dto.SoilMetricResponse;
import ctu.project.duricare.telemetry.dto.SoilProfileResponse;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;
import ctu.project.duricare.telemetry.source.service.ReadingLineageService;

@Service
public class SoilProfileService implements ISoilProfileService {
    public static final List<SensorType> TYPES = List.of(SensorType.SOIL_PH, SensorType.SOIL_EC, SensorType.SOIL_N,
            SensorType.SOIL_P, SensorType.SOIL_K);
    private final CurrentUserContext users;
    private final SensorReadingRepository readings;
    private final ThresholdPolicy policy;
    private final Clock iotLabClock;
    private final MqttSoilRepository soil;
    private final ReadingLineageService lineage;

    public SoilProfileService(CurrentUserContext users, SensorReadingRepository readings, ThresholdPolicy policy,
            Clock iotLabClock) {
        this(users, readings, policy, iotLabClock, null);
    }

    public SoilProfileService(CurrentUserContext users, SensorReadingRepository readings, ThresholdPolicy policy,
            @org.springframework.beans.factory.annotation.Qualifier("iotLabClock") Clock iotLabClock,
            MqttSoilRepository soil) {
        this(users, readings, policy, iotLabClock, soil, null);
    }

    @Autowired
    public SoilProfileService(CurrentUserContext users, SensorReadingRepository readings, ThresholdPolicy policy,
            @org.springframework.beans.factory.annotation.Qualifier("iotLabClock") Clock iotLabClock,
            MqttSoilRepository soil, ReadingLineageService lineage) {
        this.users = users;
        this.readings = readings;
        this.policy = policy;
        this.iotLabClock = iotLabClock;
        this.soil = soil;
        this.lineage = lineage;
    }

    @Value("${overview.stale-after-minutes:60}")
    private long staleMinutes = 60;

    public record Statistics(long points, Double min, Double max, Double mean, List<String> dataBases,
            boolean containsSynthetic, String unitAssurance) {
        public Statistics(long points, Double min, Double max, Double mean) {
            this(points, min, max, mean, List.of(), false, "UNVERIFIED");
        }
    }

    public record SoilData(SoilMetricResponse latest, Statistics sevenDays) {
    }

    public record Profile(String zoneCode, Instant from, Instant to, SoilData ph, SoilData ec, SoilData n, SoilData p,
            SoilData k) {
    }

    @Override
    @Transactional(readOnly = true)
    public Profile getSoilProfile(String zoneCode) {
        users.assertZoneAccess(zoneCode);
        Instant now = iotLabClock.instant(), from = now.minus(Duration.ofDays(7));
        Map<SensorType, SensorReading> latest = new EnumMap<>(SensorType.class);
        var latestRows = readings.findLatestForZoneTypes(zoneCode, TYPES);
        if (soil != null) {
            soil.annotate(latestRows);
        }
        Map<Long, PublicReadingLineage> labels = lineage == null ? Map.of() : lineage.labels(latestRows);
        latestRows.forEach(r -> latest.put(r.getSensor().getType(), r));
        Map<SensorType, List<Double>> values = new EnumMap<>(SensorType.class);
        var historyRows = readings.findHistoryForZoneTypes(zoneCode, TYPES, from, now);
        if (soil != null) {
            soil.annotate(historyRows);
        }
        Map<SensorType, List<SensorReading>> histories = new EnumMap<>(SensorType.class);
        for (var r : historyRows) {
            if (r.getValue() != null && Double.isFinite(r.getValue())) {
                values.computeIfAbsent(r.getSensor().getType(), ignored -> new ArrayList<>()).add(r.getValue());
                histories.computeIfAbsent(r.getSensor().getType(), ignored -> new ArrayList<>()).add(r);
            }
        }
        return new Profile(zoneCode, from, now, data(SensorType.SOIL_PH, null, latest, values, histories, now, labels),
                data(SensorType.SOIL_EC, "µS/cm", latest, values, histories, now, labels),
                data(SensorType.SOIL_N, "mg/kg", latest, values, histories, now, labels),
                data(SensorType.SOIL_P, "mg/kg", latest, values, histories, now, labels),
                data(SensorType.SOIL_K, "mg/kg", latest, values, histories, now, labels));
    }

    private SoilData data(SensorType type, String unit, Map<SensorType, SensorReading> latest,
            Map<SensorType, List<Double>> values, Map<SensorType, List<SensorReading>> histories, Instant now,
            Map<Long, PublicReadingLineage> labels) {
        SensorReading row = latest.get(type);
        List<Double> history = values.getOrDefault(type, List.of());
        // Divide before summing to avoid overflowing the sum for finite large raw measurements.
        Statistics stats = history.isEmpty()
                ? new Statistics(0, null, null, null)
                : new Statistics(history.size(), Collections.min(history), Collections.max(history),
                        history.stream().mapToDouble(v -> v / history.size()).sum());
        var counted = histories.getOrDefault(type, List.of());
        var bases = counted.stream().map(SensorReading::getDataBasis).distinct().sorted().toList();
        // C0 D06: this label asserts stored unit agreement only, not canonical conversion or accuracy.
        boolean uniform = !counted.isEmpty() && counted.stream().allMatch(r -> r.getIdentityVersion() == 1
                && r.getObservedUnit() != null && r.getObservedUnit().equals(r.getSensor().getUnit()));
        stats = new Statistics(stats.points(), stats.min(), stats.max(), stats.mean(), bases,
                bases.contains("SYNTHETIC_TEST"), uniform ? "VERIFIED_UNIFORM" : "UNVERIFIED");
        return new SoilData(SoilProfileProjection.metric(row == null ? null : row.getSensor(), row, unit, now,
                staleMinutes, policy, labels), stats);
    }

}
