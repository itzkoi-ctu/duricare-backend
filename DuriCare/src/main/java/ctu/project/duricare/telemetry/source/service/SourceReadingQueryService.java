package ctu.project.duricare.telemetry.source.service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.dto.SourceReadingEvidence;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SourceReadingQueryService {
    private final SensorReadingRepository readings;
    private final SourceStreamRepository streams;
    private final SourceAssignmentRepository assignments;
    private final ZoneRepository zones;
    private final CurrentUserContext users;
    private final ApiHistoryLimits limits;

    public record Provenance(Long streamId, Long providerId, Long nodeId, String externalStreamId, Long assignmentId,
            Instant receivedAt, Instant acceptedAt, String timeBasis, String identityAssurance, String observedUnit) {
    }

    public record Reading(Long id, Long sensorId, Double value, Instant recordAt, String source, Provenance provenance,
            String selectionSemantics) {
    }

    public List<Reading> history(String zone, SensorType type, Long stream, Instant from, Instant to) {
        users.assertZoneAccess(zone);
        validStream(stream);
        if (from != null && to != null && (from.isAfter(to)
                || Duration.between(from, to).compareTo(Duration.ofDays(limits.getSensorMaxDays())) > 0)) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_HISTORY_RANGE_INVALID");
        }
        var rows = readings.findSourceHistory(zone, type, stream, from, to,
                PageRequest.of(0, limits.getSensorMaxRecords() + 1));
        if (rows.size() > limits.getSensorMaxRecords()) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_HISTORY_OVERFLOW");
        }
        return dto(rows, stream == null ? "SHARED_V1" : "SOURCE_DIAGNOSTIC_V1");
    }

    public Reading latest(String zone, SensorType type, Long stream) {
        users.assertZoneAccess(zone);
        validStream(stream);
        var rows = readings.findSourceLatest(zone, type, stream, PageRequest.of(0, 1));
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("No reading found");
        }
        return dto(rows, stream == null ? "SHARED_V1" : "SOURCE_DIAGNOSTIC_V1").get(0);
    }

    public List<SourceDtos.AssignmentResponse> assignments(String zone) {
        users.assertZoneAccess(zone);
        var z = zones.findByCode(zone).orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
        var rows = assignments.findForZone(z.getId(), PageRequest.of(0, 201));
        if (rows.size() > 200) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_ASSIGNMENT_HISTORY_OVERFLOW");
        }
        return rows.stream().map(SourceDtos::dto).toList();
    }

    public SourceReadingEvidence evidence(String zone, Long id) {
        users.assertZoneAccess(zone);
        return readings.findEvidenceReading(id, zone).map(SourceReadingEvidence::of)
                .orElseThrow(() -> new ResourceNotFoundException("Reading not found"));
    }

    private void validStream(Long id) {
        if (id != null && id <= 0) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_STREAM_ID_INVALID");
        }
    }

    private List<Reading> dto(List<SensorReading> rows, String selection) {
        var byId = new HashMap<Long, SourceStream>();
        var ids = rows.stream().map(SensorReading::getSourceStreamId).filter(Objects::nonNull).distinct().toList();
        if (!ids.isEmpty()) {
            streams.findAllById(ids).forEach(s -> byId.put(s.getId(), s));
        }
        return rows.stream().map(r -> {
            var s = byId.get(r.getSourceStreamId());
            var p = new Provenance(r.getSourceStreamId(), s == null ? null : s.getProviderId(),
                    s == null ? null : s.getNodeId(), s == null ? null : s.getExternalId(), r.getSourceAssignmentId(),
                    r.getReceivedAt(), r.getAcceptedAt(), r.getTimeBasis(), r.getIdentityAssurance(),
                    r.getObservedUnit());
            return new Reading(r.getId(), r.getSensor().getId(), r.getValue(), r.getRecordAt(), r.getSource(), p,
                    selection);
        }).toList();
    }
}
