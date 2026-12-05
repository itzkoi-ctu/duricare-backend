package ctu.project.duricare.weather.service;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import ctu.project.duricare.weather.dto.WeatherTypes;
import ctu.project.duricare.weather.repository.WeatherQueryRepository;

import static ctu.project.duricare.weather.dto.WeatherRequests.BackfillRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.CancelRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EnrollmentRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceReceipt;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceWriteResult;
import static ctu.project.duricare.weather.dto.WeatherRequests.JobWriteResult;
import static ctu.project.duricare.weather.dto.WeatherTypes.Forecast;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Page;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Summary;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;

public interface IWeatherHistoryService {
    Page<StoredValue> history(long farm, Kind kind, Instant from, Instant to, Long revision, Set<Variable> variables,
            Integer limit, Instant knownAt, String cursor);
    Summary summary(long farm, String direction, int hours, Kind kind, Instant asOf, Instant knownAt, Long revision);
    Page<WeatherTypes.Forecast> forecasts(long farm, Instant targetFrom, Instant targetTo, Instant capturedFrom,
            Instant capturedTo, Instant knownAt, Long revision, Integer limit, boolean includeValues, String cursor);
    EvidenceWriteResult writeEvidence(long farm, UUID key, EvidenceRequest request);
    default EvidenceReceipt evidence(long farm, UUID key, EvidenceRequest request) {
        return writeEvidence(farm, key, request).receipt();
    }
    EvidenceReceipt receipt(long farm, UUID id);
    Location enroll(long farm, EnrollmentRequest request);
    JobWriteResult backfill(long farm, UUID key, BackfillRequest request);
    Map<String, Object> job(UUID id);
    Map<String, Object> jobs(Long farm, String status, Instant from, Instant to, Integer limit, String cursor);
    Map<String, Object> cancel(UUID id, CancelRequest request);
    void linkReceipt(UUID receipt, String targetKind, String targetId);
}
