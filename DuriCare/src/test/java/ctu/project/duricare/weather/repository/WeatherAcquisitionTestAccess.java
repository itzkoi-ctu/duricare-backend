package ctu.project.duricare.weather.repository;

import java.util.List;
import java.util.UUID;

import ctu.project.duricare.weather.dto.WeatherTypes;

/** Test fixture access without exporting the internal write primitive. */
public final class WeatherAcquisitionTestAccess {
    private WeatherAcquisitionTestAccess() {
    }
    public static void insert(WeatherAcquisitionRepository repository, UUID job, int chunk, UUID attempt,
            WeatherTypes.Location location, List<WeatherTypes.Batch> batches) {
        repository.insert(job, chunk, attempt, location, batches);
    }
}
