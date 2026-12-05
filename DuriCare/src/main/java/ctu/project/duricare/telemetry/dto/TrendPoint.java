package ctu.project.duricare.telemetry.dto;

import java.time.Instant;

public record TrendPoint(Instant t, Double v) {
}
