package ctu.project.DuriCare.device.repository;

import java.time.Instant;

public interface ZoneSoilMoistureTrendProjection {
    Long getZoneId();

    Instant getT();

    Double getV();
}
