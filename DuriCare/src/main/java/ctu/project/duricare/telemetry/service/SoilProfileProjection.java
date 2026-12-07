package ctu.project.duricare.telemetry.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.dto.SoilMetricResponse;
import ctu.project.duricare.telemetry.dto.SoilProfileResponse;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;
import ctu.project.duricare.telemetry.source.service.ReadingLineageService;

/** Pure read projection over already authorized batch data; performs no database or provider access. */
public final class SoilProfileProjection {
    private SoilProfileProjection() {
    }
    // Reuses overview's already farm-scoped batch data; no additional database query.
    public static SoilProfileResponse fromBatch(Map<SensorType, Sensor> sensors, Map<Long, SensorReading> latest,
            Instant now, long staleMinutes, ThresholdPolicy policy) {
        return fromBatch(sensors, latest, now, staleMinutes, policy, Map.of());
    }

    public static SoilProfileResponse fromBatch(Map<SensorType, Sensor> sensors, Map<Long, SensorReading> latest,
            Instant now, long staleMinutes, ThresholdPolicy policy, Map<Long, PublicReadingLineage> labels) {
        if (sensors.keySet().stream().noneMatch(SensorType::isSoilChemistry)) {
            return null;
        }
        return new SoilProfileResponse(
                metric(SensorType.SOIL_PH, null, sensors, latest, now, staleMinutes, policy, labels),
                metric(SensorType.SOIL_EC, "µS/cm", sensors, latest, now, staleMinutes, policy, labels),
                metric(SensorType.SOIL_N, "mg/kg", sensors, latest, now, staleMinutes, policy, labels),
                metric(SensorType.SOIL_P, "mg/kg", sensors, latest, now, staleMinutes, policy, labels),
                metric(SensorType.SOIL_K, "mg/kg", sensors, latest, now, staleMinutes, policy, labels));
    }

    private static SoilMetricResponse metric(SensorType type, String unit, Map<SensorType, Sensor> sensors,
            Map<Long, SensorReading> latest, Instant now, long staleMinutes, ThresholdPolicy policy,
            Map<Long, PublicReadingLineage> labels) {
        Sensor sensor = sensors.get(type);
        return metric(sensor, sensor == null ? null : latest.get(sensor.getId()), unit, now, staleMinutes, policy,
                labels);
    }

    public static SoilMetricResponse metric(Sensor sensor, SensorReading reading, String fallbackUnit, Instant now,
            long staleMinutes, ThresholdPolicy policy) {
        return metric(sensor, reading, fallbackUnit, now, staleMinutes, policy, Map.of());
    }

    public static SoilMetricResponse metric(Sensor sensor, SensorReading reading, String fallbackUnit, Instant now,
            long staleMinutes, ThresholdPolicy policy, Map<Long, PublicReadingLineage> labels) {
        String unit = sensor != null && sensor.getUnit() != null ? sensor.getUnit() : fallbackUnit;
        if ("NONE".equalsIgnoreCase(unit)) {
            unit = null;
        }
        Instant at = reading == null ? null : reading.getRecordAt();
        Double value = reading == null ? null : reading.getValue();
        MetricStatus status = at == null || at.isBefore(now.minus(Duration.ofMinutes(staleMinutes))) || at.isAfter(now)
                ? MetricStatus.NO_SIGNAL
                : sensor == null || !policy.isPlausible(sensor.getType(), value)
                        ? MetricStatus.SENSOR_ERROR
                        : MetricStatus.NO_TARGET;
        return new SoilMetricResponse(value, unit, at, status, reading == null ? null : reading.getSource(),
                reading == null ? "UNSPECIFIED" : reading.getDataBasis())
                .withLineage(reading == null ? null : reading.getSourceStreamId(),
                        reading == null ? null : reading.getSourceAssignmentId(),
                        reading == null ? null : reading.getTimeBasis(),
                        reading == null ? null : reading.getIdentityAssurance(),
                        ReadingLineageService.matching(reading, labels));
    }
}
