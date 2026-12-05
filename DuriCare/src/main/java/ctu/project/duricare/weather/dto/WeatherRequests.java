package ctu.project.duricare.weather.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Summary;

public final class WeatherRequests {
    private WeatherRequests() {
    }
    public record SummaryRequest(String direction, int hours, Kind kind, Instant asOf) {
    }
    public record EvidenceRequest(List<SummaryRequest> windows, Instant knownAt, Long locationRevision) {
    }
    public record EnrollmentRequest(boolean enabled, long expectedLocationRevision) {
    }
    public record BackfillRequest(Kind kind, Instant from, Instant to, long expectedLocationRevision) {
    }
    public record CancelRequest(long expectedVersion) {
    }
    public record EvidenceWriteResult(EvidenceReceipt receipt, boolean replayed) {
    }
    public record JobWriteResult(Map<String, Object> job, boolean replayed) {
    }
    public record EvidenceReceipt(UUID receiptId, Instant createdAt, long farmId, long locationRevision,
            String queryHash, Instant knownAt, List<Summary> windows, List<StoredValue> selectedValues,
            String algorithmVersion, String receiptSha256) {
    }
}
