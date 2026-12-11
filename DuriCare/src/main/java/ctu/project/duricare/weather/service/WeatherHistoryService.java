package ctu.project.duricare.weather.service;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.dto.WeatherTypes;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.repository.WeatherQueryRepository;
import ctu.project.duricare.weather.repository.WeatherQuerySnapshots;

import static ctu.project.duricare.weather.dto.WeatherRequests.BackfillRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.CancelRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EnrollmentRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceReceipt;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceWriteResult;
import static ctu.project.duricare.weather.dto.WeatherRequests.JobWriteResult;
import static ctu.project.duricare.weather.dto.WeatherRequests.SummaryRequest;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Forecast;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Page;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Summary;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

public final class WeatherHistoryService implements IWeatherHistoryService {
    private record Actor(String reference, Long id) {
    }
    private record ReceiptPayload(UUID receiptId, Instant createdAt, long farmId, long locationRevision,
            String queryHash, Instant knownAt, List<Summary> windows, List<StoredValue> selectedValues,
            String algorithmVersion) {
    }
    private final WeatherSettings settings;
    private final CurrentUserContext users;
    private final WeatherDatabase db;
    private final WeatherAcquisitionRepository acquisitions;
    private final WeatherQueryRepository queries;
    private final WeatherQuerySnapshots snapshots;
    private final WeatherCursor cursors;
    private final WeatherJobRepository jobs;
    public WeatherHistoryService(WeatherSettings settings, CurrentUserContext users, WeatherDatabase db,
            WeatherAcquisitionRepository acquisitions, WeatherQueryRepository queries, WeatherQuerySnapshots snapshots,
            WeatherCursor cursors, WeatherJobRepository jobs) {
        this.settings = settings;
        this.users = users;
        this.db = db;
        this.acquisitions = acquisitions;
        this.queries = queries;
        this.snapshots = snapshots;
        this.cursors = cursors;
        this.jobs = jobs;
    }
    private Actor actor() {
        return actor(true);
    }
    private Actor actor(boolean lock) {
        var identity = users.requireOperationalUser();
        if (identity.systemInvocation()) {
            if (identity.role() != Role.OWNER || identity.farmId() == null) {
                throw new ForbiddenException();
            }
            return new Actor("SYSTEM_FARM:" + identity.farmId(), null);
        }
        var rows = db.jdbc.queryForList(
                "SELECT id,role,farm_id,enabled FROM " + db.table("app_user")
                        + " WHERE email=?" + (lock ? " FOR SHARE" : ""),
                identity.email());
        if (rows.size() != 1 || !Boolean.TRUE.equals(rows.get(0).get("enabled"))) {
            throw new AuthenticationCredentialsNotFoundException("Authentication required");
        }
        var r = rows.get(0);
        Long farm = r.get("farm_id") == null ? null : ((Number) r.get("farm_id")).longValue();
        if (!identity.role().name().equals(r.get("role")) || !Objects.equals(identity.farmId(), farm)) {
            throw new ForbiddenException();
        }
        long id = ((Number) r.get("id")).longValue();
        return new Actor("USER:" + id, id);
    }
    private void scope(long farm) {
        users.assertFarmAccess(farm);
        if (farm <= 0) {
            throw WeatherFailure.invalid("invalid_location");
        }
        settings.requireHistory();
    }
    private void admin() {
        if (users.requireOperationalUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        settings.requireHistory();
    }
    private <T> T scoped(long farm, Function<Actor, T> operation) {
        return scoped(farm, true, operation);
    }
    private <T> T scoped(long farm, boolean lock, Function<Actor, T> operation) {
        scope(farm);
        try {
            return db.tx(() -> {
                var actor = actor(lock);
                currentRevision(farm, lock);
                return operation.apply(actor);
            });
        } catch (DataAccessException unavailable) {
            throw WeatherFailure.unavailable();
        }
    }
    private long currentRevision(long farm) {
        return currentRevision(farm, true);
    }
    private long currentRevision(long farm, boolean lock) {
        var rows = db.jdbc.query("SELECT weather_location_revision FROM " + db.table("farm")
                        + " WHERE id=?" + (lock ? " FOR SHARE" : ""),
                (r, n) -> r.getLong(1), farm);
        if (rows.isEmpty()) {
            throw new WeatherFailure(404, "farm_not_found");
        }
        return rows.get(0);
    }
    private Location location(long farm, Long revision) {
        return location(farm, revision, true);
    }
    private Location location(long farm, Long revision, boolean lock) {
        long current = currentRevision(farm, lock);
        if (revision == null || revision == current) {
            return lock ? acquisitions.currentLocation(farm, true) : acquisitions.currentLocationRead(farm);
        }
        if (revision <= 0) {
            throw WeatherFailure.invalid("invalid_location");
        }
        var rows = acquisitions.locations(farm, revision);
        if (rows.isEmpty()) {
            throw WeatherFailure.invalid("invalid_location");
        }
        return rows.get(0);
    }
    private static void noOuterTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw WeatherFailure.unavailable();
        }
    }
    private static Instant known(Instant requested, Instant now) {
        var value = requested == null ? now : requested;
        if (value.isAfter(now)) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return value.truncatedTo(ChronoUnit.MICROS);
    }
    private static Window range(Instant from, Instant to, int days, Instant now, boolean past) {
        var w = new Window(from, to);
        if (Duration.between(from, to).compareTo(Duration.ofDays(days)) > 0
                || from.isBefore(now.minus(365, ChronoUnit.DAYS)) || past && to.isAfter(now)) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return w;
    }
    private static int limit(Integer input, int fallback, int max) {
        int n = input == null ? fallback : input;
        if (n < 1 || n > max) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return n;
    }
    private static String digest(Object object) {
        return WeatherJson.hash(WeatherJson.canonical(object));
    }
    @Override
    public Page<StoredValue> history(long farm, Kind kind, Instant from, Instant to, Long revision,
            Set<Variable> variables, Integer requestedLimit, Instant requestedKnownAt, String cursor) {
        scope(farm);
        noOuterTransaction();
        if (kind != Kind.HISTORICAL_FORECAST && kind != Kind.REANALYSIS) {
            throw WeatherFailure.invalid("invalid_kind");
        }
        return scoped(farm, actor -> {
            db.jdbc.execute("SET LOCAL lock_timeout='250ms'");
            Instant now = db.now();
            var token = cursor == null ? null : cursors.decode(cursor, actor.reference(), farm, "HISTORY");
            if (token != null && revision != null && revision != token.revision()) {
                throw WeatherFailure.invalid("invalid_cursor");
            }
            var loc = location(farm, token == null ? revision : Long.valueOf(token.revision()));
            Instant cutoff = known(requestedKnownAt == null && token != null ? token.knownAt() : requestedKnownAt, now);
            int n = limit(requestedLimit, token == null ? 200 : token.limit(), 500);
            var window = range(from, to, 31, now, true);
            var vars = variables == null ? EnumSet.allOf(Variable.class) : variables;
            String hash = digest(List.of("HISTORY", loc.revision(), kind, window, new TreeSet<>(vars), cutoff));
            var snapshot = token == null
                    ? snapshots.create(actor.reference(), loc, "HISTORY", hash, cutoff,
                            queries.historyQuery(loc, kind, window, vars, cutoff, 3001))
                    : snapshots.resume(token, hash, n);
            return snapshots.historyPage(snapshot, token == null ? 0 : token.nextOrdinal(), n);
        });
    }
    @Override
    public Page<WeatherTypes.Forecast> forecasts(long farm, Instant targetFrom, Instant targetTo, Instant capturedFrom,
            Instant capturedTo, Instant requestedKnownAt, Long revision, Integer requestedLimit, boolean includeValues,
            String cursor) {
        scope(farm);
        noOuterTransaction();
        return scoped(farm, actor -> {
            db.jdbc.execute("SET LOCAL lock_timeout='250ms'");
            Instant now = db.now();
            var token = cursor == null ? null : cursors.decode(cursor, actor.reference(), farm, "FORECAST");
            if (token != null && revision != null && revision != token.revision()) {
                throw WeatherFailure.invalid("invalid_cursor");
            }
            var loc = location(farm, token == null ? revision : Long.valueOf(token.revision()));
            Instant cutoff = known(requestedKnownAt == null && token != null ? token.knownAt() : requestedKnownAt, now);
            int n = limit(requestedLimit, token == null ? 50 : token.limit(), includeValues ? 10 : 100);
            var target = new Window(targetFrom, targetTo);
            if (Duration.between(targetFrom, targetTo).compareTo(Duration.ofHours(72)) > 0) {
                throw WeatherFailure.invalid("invalid_range");
            }
            var captured = range(capturedFrom == null ? cutoff.minus(31, ChronoUnit.DAYS) : capturedFrom,
                    capturedTo == null ? cutoff : capturedTo, 31, now, true);
            String hash = digest(List.of("FORECAST", loc.revision(), target, captured, cutoff, includeValues));
            var snapshot = token == null
                    ? snapshots.create(actor.reference(), loc, "FORECAST", hash, cutoff,
                            queries.forecastIds(loc, target, captured, cutoff))
                    : snapshots.resume(token, hash, n);
            var page = snapshots.forecastPage(snapshot, token == null ? 0 : token.nextOrdinal(), n, target,
                    includeValues);
            if (WeatherJson.json(page).getBytes(StandardCharsets.UTF_8).length > 2 * 1024 * 1024) {
                throw WeatherFailure.invalid("query_result_limit");
            }
            return page;
        });
    }
    private WeatherQueryRepository.Selection selection(SummaryRequest request, Instant now) {
        if (request == null) {
            throw WeatherFailure.invalid("invalid_range");
        }
        boolean past = "PAST".equals(request.direction());
        Kind kind = past ? request.kind() : Kind.FORECAST;
        if (past
                ? (kind != Kind.HISTORICAL_FORECAST && kind != Kind.REANALYSIS)
                : (request.kind() != null && request.kind() != Kind.FORECAST)) {
            throw WeatherFailure.invalid("invalid_kind");
        }
        var w = WeatherPlanner.summary(request.direction(), request.hours(), request.asOf(), now);
        if (w.from().isBefore(now.minus(365, ChronoUnit.DAYS))) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return new WeatherQueryRepository.Selection(kind, w);
    }
    @Override
    public Summary summary(long farm, String direction, int hours, Kind kind, Instant asOf, Instant requestedKnownAt,
            Long revision) {
        // Care budget GET shares its repeatable-read snapshot. Do not take row locks or
        // initialize location rows in that read-only transaction; writer paths retain locks.
        boolean lock = !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        return scoped(farm, lock, actor -> {
            var loc = location(farm, revision, lock);
            Instant now = db.now(), cutoff = known(requestedKnownAt, now);
            var s = selection(new SummaryRequest(direction, hours, kind, asOf), now);
            var rows = loc.id() == null ? List.<StoredValue>of()
                    : queries.selectWindows(loc, List.of(s), cutoff).getOrDefault(0, List.of());
            return WeatherAggregator.summarize(loc, currentRevision(farm, lock) == loc.revision(), s.kind(), s.window(),
                    asOf == null ? now : asOf, cutoff, rows);
        });
    }
    @Override
    public EvidenceWriteResult writeEvidence(long farm, UUID key, EvidenceRequest request) {
        scope(farm);
        noOuterTransaction();
        if (key == null || request == null || request.windows() == null || request.windows().isEmpty()
                || request.windows().size() > 2 || request.windows().stream().anyMatch(Objects::isNull)
                || request.windows().stream().mapToInt(SummaryRequest::hours).sum() > 144) {
            throw WeatherFailure.invalid("invalid_range");
        }
        if (WeatherJson.json(request).getBytes(StandardCharsets.UTF_8).length > 262144) {
            throw new WeatherFailure(413, "evidence_request_too_large");
        }
        return scoped(farm, actor -> {
            db.control();
            String queryHash = digest(List.of(farm, request));
            var old = db.jdbc.queryForList(
                    "SELECT r.receipt::text,r.request_sha256,l.farm_id FROM " + db.table("wx_evidence_receipt")
                            + " r JOIN " + db.table("wx_location_version")
                            + " l ON l.id=r.location_id WHERE r.actor_ref=? AND r.idempotency_key=?",
                    actor.reference(), key);
            if (!old.isEmpty()) {
                if (((Number) old.get(0).get("farm_id")).longValue() != farm
                        || !queryHash.equals(old.get(0).get("request_sha256"))) {
                    throw new WeatherFailure(409, "idempotency_conflict");
                }
                return new EvidenceWriteResult(decodeReceipt((String) old.get(0).get("receipt")), true);
            }
            var loc = location(farm, request.locationRevision());
            Instant now = db.now(), cutoff = known(request.knownAt(), now);
            var selections = request.windows().stream().map(r -> selection(r, now)).toList();
            var selected = queries.selectWindows(loc, selections, cutoff);
            var summaries = new ArrayList<Summary>();
            var values = new ArrayList<StoredValue>();
            for (int i = 0; i < selections.size(); i++) {
                var s = selections.get(i);
                var rows = selected.getOrDefault(i, List.of());
                values.addAll(rows);
                var asOf = request.windows().get(i).asOf();
                summaries.add(WeatherAggregator.summarize(loc, currentRevision(farm) == loc.revision(), s.kind(),
                        s.window(), asOf == null ? now : asOf, cutoff, rows));
            }
            UUID id = UUID.randomUUID();
            var payload = new ReceiptPayload(id, now, farm, loc.revision(), queryHash, cutoff, List.copyOf(summaries),
                    List.copyOf(values), "WX-SUM-1");
            String receiptHash = digest(payload);
            var receipt = new EvidenceReceipt(id, now, farm, loc.revision(), queryHash, cutoff, payload.windows(),
                    payload.selectedValues(), "WX-SUM-1", receiptHash);
            String json = WeatherJson.json(receipt);
            if (json.getBytes(StandardCharsets.UTF_8).length > 262144) {
                throw new WeatherFailure(413, "evidence_request_too_large");
            }
            db.jdbc.update("INSERT INTO " + db.table("wx_evidence_receipt")
                    + "(id,location_id,actor_ref,idempotency_key,request_sha256,receipt_sha256,known_at,created_at,algorithm_version,receipt) VALUES(?,?,?,?,?,?,?,?,'WX-SUM-1',?::jsonb)",
                    id, loc.id(), actor.reference(), key, queryHash, receiptHash, Timestamp.from(cutoff),
                    Timestamp.from(now), json);
            return new EvidenceWriteResult(receipt, false);
        });
    }
    private EvidenceReceipt decodeReceipt(String json) {
        try {
            var r = WeatherJson.JSON.readValue(json, EvidenceReceipt.class);
            var p = new ReceiptPayload(r.receiptId(), r.createdAt(), r.farmId(), r.locationRevision(), r.queryHash(),
                    r.knownAt(), r.windows(), r.selectedValues(), r.algorithmVersion());
            if (!digest(p).equals(r.receiptSha256())) {
                throw WeatherFailure.unavailable();
            }
            return r;
        } catch (RuntimeException bad) {
            throw WeatherFailure.unavailable();
        }
    }
    @Override
    public EvidenceReceipt receipt(long farm, UUID id) {
        return scoped(farm, actor -> {
            var rows = db.jdbc.queryForList(
                    "SELECT r.receipt::text FROM " + db.table("wx_evidence_receipt") + " r JOIN "
                            + db.table("wx_location_version") + " l ON l.id=r.location_id WHERE r.id=? AND l.farm_id=?",
                    id, farm);
            if (rows.size() != 1) {
                throw new WeatherFailure(404, "receipt_not_found");
            }
            return decodeReceipt((String) rows.get(0).get("receipt"));
        });
    }
    @Override
    public Location enroll(long farm, EnrollmentRequest request) {
        admin();
        if (request == null || request.expectedLocationRevision() < 1) {
            throw WeatherFailure.invalid("invalid_location");
        }
        if (request.enabled() && !settings.collector() && !settings.backfill()) {
            throw new WeatherFailure(503, "weather_feature_disabled");
        }
        return scoped(farm, actor -> jobs.enroll(farm, request.expectedLocationRevision(), request.enabled()));
    }
    @Override
    public JobWriteResult backfill(long farm, UUID key, BackfillRequest request) {
        admin();
        if (!settings.backfill()) {
            throw new WeatherFailure(503, "weather_feature_disabled");
        }
        if (key == null || request == null) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return scoped(farm, actor -> {
            Dataset d = request.kind() == Kind.REANALYSIS
                    ? Dataset.OPEN_METEO_ERA5_V1
                    : request.kind() == Kind.HISTORICAL_FORECAST ? Dataset.OPEN_METEO_FORECAST_V1 : null;
            if (d == null) {
                throw WeatherFailure.invalid("invalid_kind");
            }
            WeatherPlanner.backfill(d, request.from(), request.to(), db.now());
            var loc = location(farm, null);
            if (loc.revision() != request.expectedLocationRevision()) {
                throw new WeatherFailure(409, "location_changed");
            }
            db.control();
            String dedup = "BACKFILL:" + actor.reference() + ":" + key;
            boolean replay = Boolean.TRUE.equals(db.jdbc.queryForObject(
                    "SELECT EXISTS(SELECT FROM " + db.table("wx_job") + " WHERE dedup_key=?)", Boolean.class, dedup));
            var id = jobs.enqueue(loc, d, "BACKFILL", new Window(request.from(), request.to()), dedup, actor.id());
            return new JobWriteResult(jobRecord(id), replay);
        });
    }
    private String jobColumns() {
        return "j.id,l.farm_id,l.location_revision,j.dataset_key,j.job_type,j.state,j.version,j.next_chunk,j.chunk_count,j.from_time,j.to_time,j.created_at,j.started_at,j.finished_at,j.safe_error_code,j.lease_until,j.fence_epoch,(SELECT count(*) FROM "
                + db.table("wx_attempt") + " a WHERE a.job_id=j.id) claim_count,(SELECT count(*) FROM "
                + db.table("wx_capture") + " c WHERE c.job_id=j.id) capture_count,(SELECT count(*) FROM "
                + db.table("wx_capture_value") + " m JOIN " + db.table("wx_capture")
                + " c ON c.id=m.capture_id WHERE c.job_id=j.id) row_count";
    }
    private Map<String, Object> mapJob(ResultSet r) throws SQLException {
        var out = new LinkedHashMap<String, Object>();
        String[] columns = {"id", "farm_id", "location_revision", "dataset_key", "job_type", "state", "version",
                "next_chunk", "chunk_count", "from_time", "to_time", "created_at", "started_at", "finished_at",
                "safe_error_code", "lease_until", "fence_epoch", "claim_count", "capture_count", "row_count"};
        String[] names = {"jobId", "farmId", "locationRevision", "datasetKey", "jobType", "state", "version",
                "checkpoint", "chunkCount", "from", "to", "createdAt", "startedAt", "finishedAt", "safeErrorCode",
                "leaseUntil", "fenceEpoch", "claimCount", "captureCount", "rowCount"};
        for (int i = 0; i < columns.length; i++) {
            var value = r.getObject(columns[i]);
            out.put(names[i], value instanceof Timestamp t ? t.toInstant() : value);
        }
        return out;
    }
    private Map<String, Object> jobRecord(UUID id) {
        var rows = db.jdbc.query("SELECT " + jobColumns() + " FROM " + db.table("wx_job") + " j JOIN "
                + db.table("wx_location_version") + " l ON l.id=j.location_id WHERE j.id=?", (r, n) -> mapJob(r), id);
        if (rows.isEmpty()) {
            throw new WeatherFailure(404, "job_not_found");
        }
        var result = rows.get(0);
        result.put("attempts",
                db.jdbc.query(
                        "SELECT chunk_index,attempt_no,reserved_at,started_at,finished_at,outcome,safe_error_code FROM "
                                + db.table("wx_attempt") + " WHERE job_id=? ORDER BY chunk_index,attempt_no LIMIT 39",
                        (r, n) -> {
                            var v = new LinkedHashMap<String, Object>();
                            v.put("chunk", r.getInt(1));
                            v.put("attempt", r.getInt(2));
                            v.put("reservedAt", WeatherQueryRepository.instant(r, 3));
                            v.put("startedAt", WeatherQueryRepository.instant(r, 4));
                            v.put("finishedAt", WeatherQueryRepository.instant(r, 5));
                            v.put("outcome", r.getString(6));
                            v.put("safeErrorCode", r.getString(7));
                            return v;
                        }, id));
        return result;
    }
    @Override
    public Map<String, Object> job(UUID id) {
        admin();
        return db.tx(() -> {
            actor();
            return jobRecord(id);
        });
    }
    @Override
    public Map<String, Object> cancel(UUID id, CancelRequest request) {
        admin();
        if (request == null || request.expectedVersion() < 1) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return db.tx(() -> {
            actor();
            jobs.cancel(id, request.expectedVersion());
            return jobRecord(id);
        });
    }
    @Override
    public Map<String, Object> jobs(Long farm, String status, Instant from, Instant to, Integer requestedLimit,
            String cursor) {
        admin();
        return db.tx(() -> {
            var actor = actor();
            Instant now = db.now();
            var token = cursor == null ? null : cursors.decodeJob(cursor, actor.reference());
            if (token != null && token.expiresAt().isBefore(now)) {
                throw WeatherFailure.invalid("invalid_cursor");
            }
            Long actualFarm = farm == null && token != null ? token.farm() : farm;
            String actualStatus = status == null && token != null ? token.status() : status;
            if (actualFarm != null && actualFarm < 1 || actualStatus != null && !Set
                    .of("QUEUED", "RUNNING", "PARTIAL", "FAILED", "CANCELLED", "SUCCEEDED").contains(actualStatus)) {
                throw WeatherFailure.invalid("invalid_range");
            }
            var range = range(from == null ? (token == null ? now.minus(31, ChronoUnit.DAYS) : token.from()) : from,
                    to == null ? (token == null ? now : token.to()) : to, 31, now, true);
            int n = limit(requestedLimit, token == null ? 50 : token.limit(), 100);
            var filters = new LinkedHashMap<String, Object>();
            filters.put("farm", actualFarm);
            filters.put("status", actualStatus);
            filters.put("range", range);
            String hash = digest(filters);
            if (token != null && (!hash.equals(token.filterHash()) || n != token.limit())) {
                throw WeatherFailure.invalid("invalid_cursor");
            }
            var args = new ArrayList<Object>(List.of(Timestamp.from(range.from()), Timestamp.from(range.to())));
            String where = " WHERE j.created_at>=? AND j.created_at<=?";
            if (actualFarm != null) {
                where += " AND l.farm_id=?";
                args.add(actualFarm);
            }
            if (actualStatus != null) {
                where += " AND j.state=?";
                args.add(actualStatus);
            }
            if (token != null) {
                where += " AND (j.created_at,j.id)<(?,?)";
                args.add(Timestamp.from(token.lastCreated()));
                args.add(token.lastId());
            }
            args.add(n + 1);
            var rows = db.jdbc.query("SELECT " + jobColumns() + " FROM " + db.table("wx_job") + " j JOIN "
                    + db.table("wx_location_version") + " l ON l.id=j.location_id" + where
                    + " ORDER BY j.created_at DESC,j.id DESC LIMIT ?", (r, i) -> mapJob(r), args.toArray());
            String next = null;
            if (rows.size() > n) {
                rows = rows.subList(0, n);
                var last = rows.get(n - 1);
                next = cursors.encodeJob(new WeatherCursor.JobToken("WX-JOB-CURSOR-1", actor.reference(), hash,
                        actualFarm, actualStatus, range.from(), range.to(), n, (Instant) last.get("createdAt"),
                        (UUID) last.get("jobId"), token == null ? now.plusSeconds(86400) : token.expiresAt()));
            }
            var page = new LinkedHashMap<String, Object>();
            page.put("limit", n);
            page.put("nextCursor", next);
            page.put("view", "LIVE_OPERATIONAL");
            return Map.of("items", List.copyOf(rows), "page", page);
        });
    }
    @Override
    public void linkReceipt(UUID receipt, String targetKind, String targetId) {
        if (!settings.aiEvidence()) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Weather evidence use must join consumer save transaction");
        }
        if (!Set.of("ALERT", "CHAT_MESSAGE").contains(targetKind) || targetId == null || targetId.isBlank()
                || targetId.length() > 128) {
            throw WeatherFailure.unavailable();
        }
        var rows = db.jdbc.queryForList("SELECT l.farm_id,l.location_revision FROM " + db.table("wx_evidence_receipt")
                + " r JOIN " + db.table("wx_location_version") + " l ON l.id=r.location_id WHERE r.id=?", receipt);
        if (rows.size() != 1) {
            throw WeatherFailure.unavailable();
        }
        long farm = ((Number) rows.get(0).get("farm_id")).longValue();
        users.assertFarmAccess(farm);
        var actor = actor();
        long current = currentRevision(farm);
        if (current != ((Number) rows.get(0).get("location_revision")).longValue()) {
            throw new WeatherFailure(409, "location_changed");
        }
        long target;
        try {
            target = Long.parseLong(targetId);
            if (target < 1) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException bad) {
            throw WeatherFailure.unavailable();
        }
        Boolean valid;
        if ("ALERT".equals(targetKind)) {
            valid = db.jdbc.queryForObject(
                    "SELECT count(*)=1 FROM (SELECT a.id FROM " + db.table("alert") + " a JOIN " + db.table("zone")
                            + " z ON z.id=a.zone_id WHERE a.id=? AND z.farm_id=? FOR SHARE OF a,z NOWAIT) scoped",
                    Boolean.class, target, farm);
        } else {
            valid = actor.id() != null && Boolean.TRUE.equals(db.jdbc.queryForObject(
                    "SELECT count(*)=1 FROM (SELECT m.id FROM " + db.table("agent_message") + " m JOIN "
                            + db.table("agent_conversation")
                            + " c ON c.id=m.conversation_id WHERE m.id=? AND m.role='ASSISTANT' AND c.user_id=? FOR SHARE OF m,c NOWAIT) scoped",
                    Boolean.class, target, actor.id()));
        }
        if (!Boolean.TRUE.equals(valid)) {
            throw WeatherFailure.unavailable();
        }
        db.jdbc.update("INSERT INTO " + db.table("wx_evidence_use")
                + "(id,receipt_id,target_kind,target_id,use_status,created_at) VALUES(?,?,?,?,'PROVIDED_TO_MODEL',clock_timestamp()) ON CONFLICT(receipt_id,target_kind,target_id) DO NOTHING",
                UUID.randomUUID(), receipt, targetKind, targetId);
    }
}
