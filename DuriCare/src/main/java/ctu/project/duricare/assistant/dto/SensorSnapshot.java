package ctu.project.duricare.assistant.dto;

import java.time.Instant;

import ctu.project.duricare.telemetry.source.dto.SourceReadingEvidence;

public record SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode, String error,
        Instant temperatureRecordedAt, Instant humidityRecordedAt, Instant soilMoistureRecordedAt,
        SourceReadingEvidence temperatureEvidence, SourceReadingEvidence humidityEvidence,
        SourceReadingEvidence soilMoistureEvidence) {
    public SensorSnapshot(Double t, Double h, Double s, String zone, String error, Instant ta, Instant ha, Instant sa) {
        this(t, h, s, zone, error, ta, ha, sa, null, null, null);
    }

    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode, String error) {
        this(temperature, humidity, soilMoisture, zoneCode, error, null, null, null);
    }

    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode) {
        this(temperature, humidity, soilMoisture, zoneCode, null);
    }
}
