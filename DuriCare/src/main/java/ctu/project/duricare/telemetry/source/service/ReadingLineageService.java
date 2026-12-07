package ctu.project.duricare.telemetry.source.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;
import ctu.project.duricare.telemetry.source.repository.ReadingLineageRepository;

/** Call only after Farm/Zone authorization, over that query's selected rows. */
@Service
@Transactional(readOnly = true)
public class ReadingLineageService {
    private static final int BATCH_SIZE = 512;
    private final SourceIdentityProperties settings;
    private final ReadingLineageRepository repository;

    public ReadingLineageService(SourceIdentityProperties settings, ReadingLineageRepository repository) {
        this.settings = settings;
        this.repository = repository;
    }

    public Map<Long, PublicReadingLineage> labels(List<SensorReading> readings) {
        if (!settings.metadataEnabled()) {
            return Map.of();
        }
        List<Long> ids = readings.stream().filter(Objects::nonNull)
                .filter(r -> r.getId() != null && r.getId() > 0 && r.getSourceStreamId() != null
                        && r.getSourceStreamId() > 0 && r.getSourceAssignmentId() != null
                        && r.getSourceAssignmentId() > 0)
                .map(SensorReading::getId).distinct().toList();
        var result = new HashMap<Long, PublicReadingLineage>();
        for (int from = 0; from < ids.size(); from += BATCH_SIZE) {
            var batch = ids.subList(from, Math.min(ids.size(), from + BATCH_SIZE));
            for (var item : repository.findPublicLabels(batch)) {
                if (batch.contains(item.readingId())) {
                    result.put(item.readingId(), item);
                }
            }
        }
        return Map.copyOf(result);
    }

    /** Defends against stale/mismatched lookup results without replacing the reading's own IDs. */
    public static PublicReadingLineage matching(SensorReading reading, Map<Long, PublicReadingLineage> labels) {
        if (reading == null || reading.getId() == null) {
            return null;
        }
        var match = labels.get(reading.getId());
        return match != null && Objects.equals(match.readingId(), reading.getId())
                && Objects.equals(match.streamId(), reading.getSourceStreamId())
                && Objects.equals(match.assignmentId(), reading.getSourceAssignmentId()) ? match : null;
    }
}
