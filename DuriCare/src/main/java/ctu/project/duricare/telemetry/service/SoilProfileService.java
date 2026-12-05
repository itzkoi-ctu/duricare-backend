package ctu.project.duricare.telemetry.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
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
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

@Service
@RequiredArgsConstructor
public class SoilProfileService implements ISoilProfileService {
    public static final List<SensorType> TYPES = List.of(SensorType.SOIL_PH, SensorType.SOIL_EC, SensorType.SOIL_N,
            SensorType.SOIL_P, SensorType.SOIL_K);
    private final CurrentUserContext users;
    private final SensorReadingRepository readings;
    private final ThresholdPolicy policy;
    private final Clock iotLabClock;
    @Value("${overview.stale-after-minutes:60}")
    private long staleMinutes = 60;

    public record Statistics(long points, Double min, Double max, Double mean) {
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
        readings.findLatestForZoneTypes(zoneCode, TYPES).forEach(r -> latest.put(r.getSensor().getType(), r));
        Map<SensorType, List<Double>> values = new EnumMap<>(SensorType.class);
        for (var r : readings.findHistoryForZoneTypes(zoneCode, TYPES, from, now)) {
            if (r.getValue() != null && Double.isFinite(r.getValue())) {
                values.computeIfAbsent(r.getSensor().getType(), ignored -> new ArrayList<>()).add(r.getValue());
            }
        }
        return new Profile(zoneCode, from, now, data(SensorType.SOIL_PH, null, latest, values, now),
                data(SensorType.SOIL_EC, "µS/cm", latest, values, now),
                data(SensorType.SOIL_N, "mg/kg", latest, values, now),
                data(SensorType.SOIL_P, "mg/kg", latest, values, now),
                data(SensorType.SOIL_K, "mg/kg", latest, values, now));
    }

    private SoilData data(SensorType type, String unit, Map<SensorType, SensorReading> latest,
            Map<SensorType, List<Double>> values, Instant now) {
        SensorReading row = latest.get(type);
        List<Double> history = values.getOrDefault(type, List.of());
        // Divide before summing to avoid overflowing the sum for finite large raw measurements.
        Statistics stats = history.isEmpty()
                ? new Statistics(0, null, null, null)
                : new Statistics(history.size(), Collections.min(history), Collections.max(history),
                        history.stream().mapToDouble(v -> v / history.size()).sum());
        return new SoilData(SoilProfileProjection.metric(row == null ? null : row.getSensor(), row, unit, now,
                staleMinutes, policy), stats);
    }

}
