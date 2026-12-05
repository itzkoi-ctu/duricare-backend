package ctu.project.duricare.telemetry.repository;

import java.time.Instant;

public interface ZoneSoilMoistureTrendProjection {
    Long getZoneId();

    Instant getT();

    Double getV();
}
