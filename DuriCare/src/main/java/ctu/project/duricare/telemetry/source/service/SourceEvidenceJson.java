package ctu.project.duricare.telemetry.source.service;

import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.source.dto.SourceReadingEvidence;

public final class SourceEvidenceJson {
    private static final ObjectMapper JSON = new ObjectMapper();

    private SourceEvidenceJson() {
    }

    public record Trigger(int schemaVersion, String selectionSemantics, String evidenceScope,
            SourceReadingEvidence trigger) {
    }

    public static String reading(SensorReading r) {
        return JSON.writeValueAsString(new Trigger(1, "SHARED_V1", "TRIGGER_ONLY", SourceReadingEvidence.of(r)));
    }

    public static String reading(SensorReading r, Sensor sensor) {
        return JSON
                .writeValueAsString(new Trigger(1, "SHARED_V1", "TRIGGER_ONLY", SourceReadingEvidence.of(r, sensor)));
    }

    public record Snapshot(int schemaVersion, String selectionSemantics, Object sensors) {
    }

    public static String snapshot(Object sensors) {
        return JSON.writeValueAsString(new Snapshot(1, "SHARED_V1", sensors));
    }
}
