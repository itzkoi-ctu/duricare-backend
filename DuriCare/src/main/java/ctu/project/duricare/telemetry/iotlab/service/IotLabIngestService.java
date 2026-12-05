package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabStats;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;

@Service
@Slf4j
public class IotLabIngestService implements IIotLabIngestService {
    private final SensorReadingRepository readings;
    private final SensorRepository sensors;
    private final IotLabReadingWriter writer;
    private final IotLabAcquisitionBridge acquisition;

    public IotLabIngestService(SensorReadingRepository readings, SensorRepository sensors, IotLabReadingWriter writer) {
        this(readings, sensors, writer, null);
    }

    @Autowired
    public IotLabIngestService(SensorReadingRepository readings, SensorRepository sensors, IotLabReadingWriter writer,
            IotLabAcquisitionBridge acquisition) {
        this.readings = readings;
        this.sensors = sensors;
        this.writer = writer;
        this.acquisition = acquisition;
    }

    private final Set<Long> warnedUnits = ConcurrentHashMap.newKeySet();

    public record Result(IotLabStats stats, Instant maxResultTime, String newestSavedExternalId) {
        public Result(IotLabStats stats, Instant maxResultTime) {
            this(stats, maxResultTime, null);
        }
    }

    private record Candidate(IotLabClient.Observation row, double value, Instant time) {
    }

    @Override
    public Result ingest(IotLabStreamMapping mapping, List<IotLabClient.Observation> rows) {
        IotLabStats stats = new IotLabStats();
        Instant latest = null;
        String newestSavedExternalId = null;
        if (mapping.getExpectedUnit() == null && warnedUnits.add(mapping.getStreamId())) {
            log.warn("IoT Lab stream={} has an unverified unit", mapping.getStreamId());
        }
        Sensor sensor = sensors.findByZoneCodeAndType(mapping.getZone().getCode(), mapping.getSensorType())
                .orElseThrow(() -> new IotLabException("MAPPING_SENSOR_MISSING"));
        List<Candidate> accepted = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (var row : rows) {
            if (row == null || !mapping.getStreamId().toString().equals(row.dataStreamId())) {
                stats.incrementSkippedUnmapped();
                continue;
            }
            if (row.id() == null || row.id().isBlank() || row.id().length() > 255
                    || row.id().chars().anyMatch(Character::isISOControl)) {
                stats.incrementSkippedMalformed();
                continue;
            }
            var parsed = ObservationResultParser.parse(row.result());
            if (parsed.classification() == ObservationResultParser.Classification.NON_NUMERIC) {
                stats.incrementSkippedNonNumeric();
                continue;
            }
            if (parsed.classification() == ObservationResultParser.Classification.MALFORMED) {
                stats.incrementSkippedMalformed();
                continue;
            }
            mapping.setLastObservedUnit(parsed.unit().substring(0, Math.min(64, parsed.unit().length())));
            if ((mapping.getExpectedUnit() != null || parsed.unit().isBlank())
                    && !ObservationResultParser.matchesUnit(parsed.unit(), mapping.getExpectedUnit())) {
                stats.incrementSkippedUnit();
                continue;
            }
            Instant time;
            try {
                time = ObservationResultParser.timestamp(row.resultTime());
            } catch (IotLabException invalid) {
                stats.incrementSkippedMalformed();
                continue;
            }
            if (!seen.add(row.id())) {
                stats.incrementDuplicates();
                continue;
            }
            accepted.add(new Candidate(row, parsed.value(), time));
        }
        accepted.sort(Comparator.comparing(Candidate::time).thenComparing(c -> c.row().id()));
        for (var candidate : accepted) {
            try {
                if (acquisition != null && acquisition.active(mapping)) {
                    var saved = acquisition.write(mapping, sensor, candidate.row().id(), candidate.value(),
                            candidate.time(), ObservationResultParser.parse(candidate.row().result()).unit());
                    if (saved.inserted()) {
                        stats.incrementInserted();
                    } else {
                        stats.incrementDuplicates();
                    }
                } else if (exists(candidate.row().id(), stats)) {
                    stats.incrementDuplicates();
                } else {
                    try {
                        long insertStarted = System.nanoTime();
                        try {
                            writer.insert(sensor, candidate.row().id(), candidate.value(), candidate.time());
                        } finally {
                            stats.addDbInsertNanos(System.nanoTime() - insertStarted);
                        }
                        stats.incrementInserted();
                    } catch (DataIntegrityViolationException race) {
                        // Recheck in a fresh transaction; only an actual existing ID is an expected duplicate.
                        if (exists(candidate.row().id(), stats)) {
                            stats.incrementDuplicates();
                        } else {
                            stats.incrementErrors();
                            continue;
                        }
                    }
                }
                if (latest == null || !candidate.time().isBefore(latest)) {
                    latest = candidate.time();
                    newestSavedExternalId = candidate.row().id();
                }
            } catch (RuntimeException failure) {
                stats.incrementErrors();
            }
        }
        return new Result(stats, latest, newestSavedExternalId);
    }

    private boolean exists(String externalId, IotLabStats stats) {
        long started = System.nanoTime();
        try {
            return readings.existsBySourceAndExternalId("IOTLAB", externalId);
        } finally {
            stats.addDbCheckNanos(System.nanoTime() - started);
        }
    }
}
