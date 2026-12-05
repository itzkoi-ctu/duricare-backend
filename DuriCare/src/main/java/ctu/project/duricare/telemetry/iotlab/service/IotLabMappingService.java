package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;
import ctu.project.duricare.telemetry.repository.SensorRepository;

@Service
@Slf4j
public class IotLabMappingService implements IIotLabMappingService {
    private final IotLabStreamMappingRepository mappings;
    private final ZoneRepository zones;
    private final SensorRepository sensors;
    private final CurrentUserContext users;
    private final IotLabClient client;
    private final IotLabExecutionGate gate;
    private final PlatformTransactionManager transactions;
    private final IotLabMappingProgressRepository progress;
    private final IotLabProperties properties;
    private final Clock iotLabClock;
    private final UserRepository userRepository;
    private final IIotLabRunLogService runLog;
    private final MqttSoilRepository soil;

    public IotLabMappingService(IotLabStreamMappingRepository mappings, ZoneRepository zones, SensorRepository sensors,
            CurrentUserContext users, IotLabClient client, IotLabExecutionGate gate,
            PlatformTransactionManager transactions, IotLabMappingProgressRepository progress,
            IotLabProperties properties, Clock iotLabClock, UserRepository userRepository, IIotLabRunLogService runLog) {
        this(mappings, zones, sensors, users, client, gate, transactions, progress, properties, iotLabClock,
                userRepository, runLog, null);
    }

    @Autowired
    public IotLabMappingService(IotLabStreamMappingRepository mappings, ZoneRepository zones, SensorRepository sensors,
            CurrentUserContext users, IotLabClient client, IotLabExecutionGate gate,
            PlatformTransactionManager transactions, IotLabMappingProgressRepository progress,
            IotLabProperties properties, Clock iotLabClock, UserRepository userRepository, IIotLabRunLogService runLog,
            MqttSoilRepository soil) {
        this.mappings = mappings;
        this.zones = zones;
        this.sensors = sensors;
        this.users = users;
        this.client = client;
        this.gate = gate;
        this.transactions = transactions;
        this.progress = progress;
        this.properties = properties;
        this.iotLabClock = iotLabClock;
        this.userRepository = userRepository;
        this.runLog = runLog;
        this.soil = soil;
    }


    public record ResetProgressRequest(Instant from) {
    }

    public record MappingRequest(@Positive Long id, @NotNull @Positive Long streamId, @NotNull @Positive Long stationId,
            @NotNull @Positive Long zoneId, @NotNull SensorType sensorType, @NotNull @Positive Long expectedSensorId,
            @Size(max = 64) String expectedUnit, boolean enabled) {
    }

    public record MappingResponse(Long id, Long streamId, Long stationId, Long zoneId, SensorType sensorType,
            Long expectedSensorId, String expectedUnit, String lastObservedUnit, boolean enabled,
            Instant lastResultTime, Instant lastSuccessAt, String lastError, Instant pendingFrom, Instant pendingTo,
            Instant pendingEnd, IotLabMappingProgress.ErrorDetail lastErrorDetail, int consecutiveFailures,
            long emptyRuns, boolean stale, String state, Instant blockedSince, Instant restartFrom,
            Long observedCadenceMillis, Long version, Long providerId, Long sourceStreamId) {
    }

    public record Validation(Long streamId, Long stationId, String outcome, Long expectedSensorId,
            Long actualSensorId) {
    }

    private void admin() {
        if (users.getCurrentUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
    }

    @Override
    public List<MappingResponse> list() {
        admin();
        users.assertFarmAccess(null); // ADMIN global scope, without per-row zone lookups.
        var configured = mappings.findAllByOrderByStreamIdAsc();
        Map<Long, IotLabMappingProgress> states = new HashMap<>();
        progress.findAllById(configured.stream().map(IotLabStreamMapping::getId).toList())
                .forEach(s -> states.put(s.getMappingId(), s));
        return configured.stream()
                .map(m -> dto(m, states.getOrDefault(m.getId(), IotLabMappingProgress.fresh(m.getId())))).toList();
    }

    @Override
    public MappingResponse put(MappingRequest request) {
        admin();
        users.assertZoneIdAccess(request.zoneId());
        if (request.expectedUnit() != null && request.expectedUnit().isBlank()) {
            throw bad("expectedUnit must be null or nonblank");
        }
        if (request.sensorType().isMappingCreated() && request.expectedUnit() == null) {
            throw bad("New sensor types require expectedUnit; use NONE for a unitless reading");
        }
        if (!gate.enter()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "IoT Lab synchronization is running");
        }
        try {
            return new TransactionTemplate(transactions).execute(status -> {
                MqttSoilRepository.LogicalSensor prepared = null;
                if (soil != null) {
                    soil.limits();
                    prepared = soil.ensure(request.zoneId(), request.sensorType(), request.expectedUnit(),
                            request.sensorType().isMappingCreated());
                    soil.lockSensorForMapping(prepared.id());
                    soil.mappingUnit(prepared.id(), request.expectedUnit());
                }
                var mapping = request.id() == null
                        ? new IotLabStreamMapping()
                        : mappings.findById(request.id())
                                .orElseThrow(() -> new ResourceNotFoundException("Mapping not found"));
                if (mapping.getZone() != null) {
                    users.assertZoneIdAccess(mapping.getZone().getId());
                }
                if (mapping.getSourceStreamId() != null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "SOURCE_USE_VERSIONED_ASSIGNMENT_API");
                }
                if (mappings.existsByStreamIdAndIdNot(request.streamId(), request.id() == null ? -1L : request.id())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate stream ID");
                }
                var zone = zones.findById(request.zoneId())
                        .orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
                boolean createdSensor = prepared != null && prepared.created();
                if (prepared == null && sensors.findByZoneCodeAndType(zone.getCode(), request.sensorType()).isEmpty()) {
                    if (!request.sensorType().isMappingCreated()) {
                        throw bad("Zone sensor does not exist");
                    }
                    var sensor = new Sensor();
                    sensor.setZone(zone);
                    sensor.setType(request.sensorType());
                    sensor.setUnit(request.expectedUnit());
                    sensors.saveAndFlush(sensor);
                    createdSensor = true;
                }
                boolean changed = !Objects.equals(mapping.getStreamId(), request.streamId())
                        || !Objects.equals(mapping.getStationId(), request.stationId()) || mapping.getZone() == null
                        || !Objects.equals(mapping.getZone().getId(), request.zoneId())
                        || mapping.getSensorType() != request.sensorType()
                        || !Objects.equals(mapping.getExpectedUnit(), request.expectedUnit())
                        || !Objects.equals(mapping.getExpectedSensorId(), request.expectedSensorId());
                if (mapping.getId() != null && changed) {
                    // Revisit the backfill after a routing/unit change. Previously saved readings remain immutable.
                    mapping.setLastResultTime(null);
                    mapping.setLastSuccessAt(null);
                    mapping.setLastError(null);
                    mapping.setPendingFrom(null);
                    mapping.setPendingTo(null);
                    mapping.setPendingEnd(null);
                    mapping.setLastObservedUnit(null);
                    progress.deleteById(mapping.getId());
                }
                mapping.setStreamId(request.streamId());
                mapping.setStationId(request.stationId());
                mapping.setZone(zone);
                mapping.setSensorType(request.sensorType());
                mapping.setExpectedSensorId(request.expectedSensorId());
                mapping.setExpectedUnit(request.expectedUnit());
                mapping.setEnabled(request.enabled());
                var saved = mappings.saveAndFlush(mapping);
                if (createdSensor) {
                    Long adminId = userRepository.findByEmail(users.getCurrentUser().email()).map(User::getId)
                            .orElseThrow(() -> new IllegalStateException("ADMIN_ACCOUNT_MISSING"));
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            log.info("IoT Lab sensor-created adminId={} mappingId={} zoneId={} sensorType={}", adminId,
                                    saved.getId(), zone.getId(), request.sensorType());
                        }
                    });
                }
                return dto(saved,
                        progress.findById(saved.getId()).orElseGet(() -> IotLabMappingProgress.fresh(saved.getId())));
            });
        } catch (MqttSoilFailure failure) {
            throw new ResponseStatusException(HttpStatus.valueOf(failure.status()), failure.getMessage());
        } catch (DataIntegrityViolationException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mapping constraint conflict");
        } finally {
            gate.leave();
        }
    }

    @Override
    public void delete(Long id) {
        admin();
        if (!gate.enter()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "IoT Lab synchronization is running");
        }
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                var mapping = mappings.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Mapping not found"));
                users.assertZoneIdAccess(mapping.getZone().getId());
                if (mapping.getSourceStreamId() != null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "SOURCE_USE_VERSIONED_ASSIGNMENT_API");
                }
                progress.deleteById(id);
                mappings.delete(mapping);
                mappings.flush();
            });
        } finally {
            gate.leave();
        }
    }

    @Override
    public MappingResponse resetProgress(Long id, ResetProgressRequest request) {
        admin();
        if (id == null || id <= 0) {
            throw bad("Mapping ID must be positive");
        }
        Instant now = iotLabClock.instant();
        Instant from = request == null || request.from() == null
                ? now.minus(Duration.ofDays(properties.getBackfillDays()))
                : request.from();
        if (from.isAfter(now) || from.isBefore(now.minus(Duration.ofDays(30)))) {
            throw bad("from must be within the last 30 days and not in the future");
        }
        if (!gate.enter()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "IoT Lab synchronization is running");
        }
        try {
            Long adminId = userRepository.findByEmail(users.getCurrentUser().email())
                    .filter(u -> u.getRole() == Role.ADMIN && u.isEnabled()).map(User::getId)
                    .orElseThrow(ForbiddenException::new);
            var result = new TransactionTemplate(transactions).execute(status -> {
                var mapping = mappings.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Mapping not found"));
                users.assertZoneIdAccess(mapping.getZone().getId());
                var state = progress.findById(id).orElseGet(() -> IotLabMappingProgress.fresh(id));
                state.clearFailure();
                state.setEmptyRuns(0);
                state.setRestartFrom(IotLabTimeWindow.floor(from));
                mapping.setPendingFrom(null);
                mapping.setPendingTo(null);
                mapping.setPendingEnd(null);
                mapping.setLastError(null);
                mappings.saveAndFlush(mapping);
                var response = dto(mapping, progress.saveAndFlush(state));
                runLog.recordReset(now, iotLabClock.instant(), mapping.getStreamId());
                return response;
            });
            log.info("IoT Lab reset-progress adminId={} mappingId={} from={}", adminId, id,
                    IotLabTimeWindow.format(IotLabTimeWindow.floor(from)));
            return result;
        } finally {
            gate.leave();
        }
    }

    @Override
    public List<Validation> validate() {
        admin();
        var configured = list();
        Map<Long, List<IotLabClient.StationStream>> stations = new HashMap<>();
        Map<Long, String> errors = new HashMap<>();
        List<Validation> results = new ArrayList<>();
        for (var mapping : configured) {
            long station = mapping.stationId();
            if (!stations.containsKey(station) && !errors.containsKey(station)) {
                try {
                    stations.put(station, client.fetchStation(station));
                } catch (RuntimeException failure) {
                    errors.put(station, IotLabException.safeError(failure));
                }
            }
            Long actual = stations.getOrDefault(station, List.of()).stream()
                    .filter(s -> s.streamId() == mapping.streamId()).map(IotLabClient.StationStream::sensorId)
                    .findFirst().orElse(null);
            String outcome = errors.get(station);
            if (outcome == null) {
                outcome = actual == null
                        ? "STREAM_NOT_FOUND"
                        : mapping.expectedSensorId() == null
                                ? "EXPECTED_SENSOR_UNSPECIFIED"
                                : actual.equals(mapping.expectedSensorId()) ? "MATCH" : "SENSOR_MISMATCH";
            }
            results.add(new Validation(mapping.streamId(), station, outcome, mapping.expectedSensorId(), actual));
        }
        return List.copyOf(results);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private MappingResponse dto(IotLabStreamMapping m, IotLabMappingProgress s) {
        boolean stale = m.isEnabled() && (m.getLastResultTime() == null || m.getLastResultTime()
                .isBefore(iotLabClock.instant().minus(Duration.ofMinutes(properties.getFreshnessWarnMinutes()))));
        return new MappingResponse(m.getId(), m.getStreamId(), m.getStationId(), m.getZone().getId(), m.getSensorType(),
                m.getExpectedSensorId(), m.getExpectedUnit(), m.getLastObservedUnit(), m.isEnabled(),
                m.getLastResultTime(), m.getLastSuccessAt(), m.getLastError(), m.getPendingFrom(), m.getPendingTo(),
                m.getPendingEnd(), s.detail(), s.getConsecutiveFailures(), s.getEmptyRuns(), stale,
                s.getBlockedSince() != null ? "BLOCKED" : m.isEnabled() ? "READY" : "DISABLED", s.getBlockedSince(),
                s.getRestartFrom(), s.getObservedCadenceMillis(), m.getVersion(), m.getProviderId(),
                m.getSourceStreamId());
    }
}
