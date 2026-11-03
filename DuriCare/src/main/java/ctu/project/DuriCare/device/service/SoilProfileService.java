package ctu.project.DuriCare.device.service;

import java.time.*;
import java.util.*;

import ctu.project.DuriCare.auth.CurrentUserContext;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.dto.SoilMetricResponse;
import ctu.project.DuriCare.device.dto.SoilProfileResponse;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.enums.MetricStatus;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SoilProfileService implements ISoilProfileService {
    public static final List<SensorType> TYPES = List.of(SensorType.SOIL_PH, SensorType.SOIL_EC,
            SensorType.SOIL_N, SensorType.SOIL_P, SensorType.SOIL_K);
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

    public record Profile(String zoneCode, Instant from, Instant to, SoilData ph, SoilData ec,
                          SoilData n, SoilData p, SoilData k) {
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
            if (r.getValue() != null && Double.isFinite(r.getValue()))
                values.computeIfAbsent(r.getSensor().getType(), ignored -> new ArrayList<>()).add(r.getValue());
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
        Statistics stats = history.isEmpty() ? new Statistics(0, null, null, null)
                : new Statistics(history.size(), Collections.min(history), Collections.max(history),
                history.stream().mapToDouble(v -> v / history.size()).sum());
        return new SoilData(metric(row == null ? null : row.getSensor(), row, unit,
                now, staleMinutes, policy), stats);
    }

    // Reuses overview's already farm-scoped batch data; no additional database query.
    static SoilProfileResponse profileForOverview(Map<SensorType, Sensor> sensors, Map<Long, SensorReading> latest,
                                                  Instant now, long staleMinutes, ThresholdPolicy policy) {
        if (sensors.keySet().stream().noneMatch(SensorType::isSoilChemistry)) return null;
        return new SoilProfileResponse(metric(SensorType.SOIL_PH, null, sensors, latest, now, staleMinutes, policy),
                metric(SensorType.SOIL_EC, "µS/cm", sensors, latest, now, staleMinutes, policy),
                metric(SensorType.SOIL_N, "mg/kg", sensors, latest, now, staleMinutes, policy),
                metric(SensorType.SOIL_P, "mg/kg", sensors, latest, now, staleMinutes, policy),
                metric(SensorType.SOIL_K, "mg/kg", sensors, latest, now, staleMinutes, policy));
    }

    private static SoilMetricResponse metric(SensorType type, String unit, Map<SensorType, Sensor> sensors,
                                             Map<Long, SensorReading> latest, Instant now, long staleMinutes, ThresholdPolicy policy) {
        Sensor sensor = sensors.get(type);
        return metric(sensor, sensor == null ? null : latest.get(sensor.getId()), unit, now, staleMinutes, policy);
    }

    private static SoilMetricResponse metric(Sensor sensor, SensorReading reading, String fallbackUnit,
                                             Instant now, long staleMinutes, ThresholdPolicy policy) {
        String unit = sensor != null && sensor.getUnit() != null ? sensor.getUnit() : fallbackUnit;
        if ("NONE".equalsIgnoreCase(unit)) unit = null;
        Instant at = reading == null ? null : reading.getRecordAt();
        Double value = reading == null ? null : reading.getValue();
        MetricStatus status = at == null || at.isBefore(now.minus(Duration.ofMinutes(staleMinutes))) || at.isAfter(now)
                ? MetricStatus.NO_SIGNAL
                : sensor == null || !policy.isPlausible(sensor.getType(), value)
                ? MetricStatus.SENSOR_ERROR : MetricStatus.NO_TARGET;
        return new SoilMetricResponse(value, unit, at, status, reading == null ? null : reading.getSource());
    }
}
