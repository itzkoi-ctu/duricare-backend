package ctu.project.duricare.weather.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.weather.dto.WeatherTypes;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherCursor;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Forecast;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Page;
import static ctu.project.duricare.weather.dto.WeatherTypes.PageInfo;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

/** Frozen IDs, not an open MVCC transaction or a guessed commit watermark. */
public final class WeatherQuerySnapshots {
    public record Snapshot(UUID id, String actor, Location location, String type, String filterHash,
            String selectionHash, Instant knownAt, Instant expiresAt, int count) {
    }
    private final WeatherDatabase db;
    private final WeatherQueryRepository queries;
    private final WeatherCursor cursors;
    public WeatherQuerySnapshots(WeatherDatabase db, WeatherQueryRepository queries, WeatherCursor cursors) {
        this.db = db;
        this.queries = queries;
        this.cursors = cursors;
    }
    public Snapshot create(String actor, Location loc, String type, String filterHash, Instant knownAt,
            WeatherQueryRepository.Query chosen) {
        if (!actor.matches("USER:[1-9][0-9]*")) {
            throw WeatherFailure.invalid("invalid_cursor");
        }
        db.jdbc.execute("SET LOCAL lock_timeout='250ms'");
        db.control();
        db.jdbc.queryForObject("SELECT " + db.schema + ".wx_expire_query_snapshots()", Long.class);
        var counts = db.jdbc.queryForMap(
                "SELECT count(*) AS total,count(*) FILTER(WHERE actor_ref=?) AS actor,count(*) FILTER(WHERE farm_id=?) AS farm FROM "
                        + db.table("wx_query_snapshot"),
                actor, loc.farmId());
        if (((Number) counts.get("total")).intValue() >= 100 || ((Number) counts.get("actor")).intValue() >= 5
                || ((Number) counts.get("farm")).intValue() >= 20) {
            throw new WeatherFailure(429, "weather_query_snapshot_capacity");
        }
        UUID id = UUID.randomUUID();
        String ids = "HISTORY".equals(type)
                ? "jsonb_build_object('captureId',capture_id,'valueId',value_id)"
                : "jsonb_build_object('captureId',capture_id)";
        // row_number freezes the chosen ORDER BY before jsonb_agg. One statement's snapshot.
        String order = "HISTORY".equals(type) ? "interval_end,variable,value_id" : "fetched_at DESC,capture_id DESC";
        String sql = "WITH chosen AS MATERIALIZED (" + chosen.sql()
                + "), ordered AS (SELECT *,row_number() OVER(ORDER BY " + order
                + ") ord FROM chosen), result AS (SELECT coalesce(jsonb_agg(" + ids
                + " ORDER BY ord),'[]'::jsonb) selection,count(*) n FROM ordered), stamp AS (SELECT statement_timestamp() created) INSERT INTO "
                + db.table("wx_query_snapshot")
                + "(id,actor_ref,farm_id,location_id,location_revision,query_type,filter_sha256,selection_sha256,known_at,created_at,expires_at,result_count,selection) SELECT ?,?,?,?,?,?,?,encode(sha256(convert_to(result.selection::text,'UTF8')),'hex'),?,stamp.created,stamp.created+interval '24 hours',result.n,result.selection FROM result,stamp WHERE result.n<=3000 AND octet_length(result.selection::text)<=524288 RETURNING id";
        var args = new ArrayList<>(chosen.args());
        Collections.addAll(args, id, actor, loc.farmId(), loc.id(), loc.revision(), type, filterHash,
                Timestamp.from(knownAt));
        var inserted = db.jdbc.query(sql, (r, n) -> r.getObject(1, UUID.class), args.toArray());
        if (inserted.isEmpty()) {
            throw WeatherFailure.invalid("query_result_limit");
        }
        return load(id, actor, loc.farmId(), type);
    }
    Snapshot load(UUID id, String actor, long farm, String type) {
        var rows = db.jdbc.query(
                "SELECT s.*,l.latitude,l.longitude,l.enrolled,(s.selection_sha256=encode(sha256(convert_to(s.selection::text,'UTF8')),'hex')) AS coherent FROM "
                        + db.table("wx_query_snapshot") + " s JOIN " + db.table("wx_location_version")
                        + " l ON l.id=s.location_id WHERE s.id=? AND s.actor_ref=? AND s.farm_id=? AND s.query_type=? AND s.expires_at>clock_timestamp()",
                (r, n) -> {
                    if (!r.getBoolean("coherent")) {
                        throw WeatherFailure.unavailable();
                    }
                    return new Snapshot(r.getObject("id", UUID.class), actor,
                            new Location(r.getObject("location_id", UUID.class), farm, r.getLong("location_revision"),
                                    r.getDouble("latitude"), r.getDouble("longitude"), r.getBoolean("enrolled")),
                            type, r.getString("filter_sha256"), r.getString("selection_sha256"),
                            r.getTimestamp("known_at").toInstant(), r.getTimestamp("expires_at").toInstant(),
                            r.getInt("result_count"));
                }, id, actor, farm, type);
        if (rows.size() != 1) {
            throw WeatherFailure.invalid("query_snapshot_expired");
        }
        return rows.get(0);
    }
    public Snapshot resume(WeatherCursor.Token t, String filterHash, int limit) {
        var s = load(t.snapshot(), t.actor(), t.farm(), t.type());
        if (!s.filterHash().equals(filterHash) || !s.filterHash().equals(t.filterHash())
                || !s.selectionHash().equals(t.selectionHash()) || s.location().revision() != t.revision()
                || !s.knownAt().equals(t.knownAt()) || !s.expiresAt().equals(t.expiresAt()) || limit != t.limit()
                || t.nextOrdinal() > s.count()) {
            throw WeatherFailure.invalid("invalid_cursor");
        }
        return s;
    }
    public Page<StoredValue> historyPage(Snapshot snapshot, int ordinal, int limit) {
        String sql = "SELECT " + queries.columns() + " FROM " + db.table("wx_query_snapshot")
                + " s CROSS JOIN LATERAL jsonb_array_elements(s.selection) WITH ORDINALITY e(value,ord) JOIN "
                + db.table("wx_capture")
                + " c ON c.id=(e.value->>'captureId')::uuid AND c.location_id=s.location_id JOIN "
                + db.table("wx_location_version") + " l ON l.id=c.location_id JOIN " + db.table("wx_capture_value")
                + " m ON m.capture_id=c.id AND m.value_id=(e.value->>'valueId')::uuid JOIN "
                + db.table("wx_value_revision")
                + " v ON v.id=m.value_id WHERE s.id=? AND e.ord>? AND e.ord<=? ORDER BY e.ord";
        var values = db.jdbc.query(sql, (r, n) -> WeatherQueryRepository.value(r), snapshot.id(), ordinal,
                ordinal + limit);
        requireCount(snapshot, ordinal, limit, values.size());
        return new Page<>(List.copyOf(values), info(snapshot, ordinal, limit));
    }
    public Page<WeatherTypes.Forecast> forecastPage(Snapshot snapshot, int ordinal, int limit, Window target,
            boolean includeValues) {
        String base = " FROM " + db.table("wx_query_snapshot")
                + " s CROSS JOIN LATERAL jsonb_array_elements(s.selection) WITH ORDINALITY e(value,ord) JOIN "
                + db.table("wx_capture") + " c ON c.id=(e.value->>'captureId')::uuid AND c.location_id=s.location_id";
        var records = db.jdbc.query(
                "SELECT c.id,c.fetched_at,c.provider_issued_at,c.returned_model,c.kind,c.dataset_key,c.payload_sha256"
                        + base + " WHERE s.id=? AND e.ord>? AND e.ord<=? ORDER BY e.ord",
                (r, n) -> new WeatherTypes.Forecast(r.getObject(1, UUID.class), r.getTimestamp(2).toInstant(),
                        WeatherQueryRepository.instant(r, 3), r.getString(4), Kind.valueOf(r.getString(5)),
                        Dataset.valueOf(r.getString(6)), snapshot.location().revision(), target.from(), target.to(),
                        r.getString(7), List.of()),
                snapshot.id(), ordinal, ordinal + limit);
        requireCount(snapshot, ordinal, limit, records.size());
        if (includeValues) {
            String sql = "SELECT " + queries.columns() + base + " JOIN " + db.table("wx_location_version")
                    + " l ON l.id=c.location_id JOIN " + db.table("wx_capture_value") + " m ON m.capture_id=c.id JOIN "
                    + db.table("wx_value_revision")
                    + " v ON v.id=m.value_id WHERE s.id=? AND e.ord>? AND e.ord<=? AND ((v.variable='precipitation' AND v.interval_start>=? AND v.interval_end<=?) OR (v.variable<>'precipitation' AND v.interval_start>=? AND v.interval_start<?)) ORDER BY e.ord,v.interval_end,v.variable,v.id LIMIT 2921";
            var values = db.jdbc.query(sql, (r, n) -> WeatherQueryRepository.value(r), snapshot.id(), ordinal,
                    ordinal + limit, Timestamp.from(target.from()), Timestamp.from(target.to()),
                    Timestamp.from(target.from()), Timestamp.from(target.to()));
            var grouped = values.stream().collect(Collectors.groupingBy(StoredValue::captureId));
            var hydrated = new ArrayList<WeatherTypes.Forecast>();
            for (var r : records) {
                var rows = grouped.getOrDefault(r.captureId(), List.of());
                if (rows.size() > 292) {
                    throw WeatherFailure.invalid("query_result_limit");
                }
                hydrated.add(new WeatherTypes.Forecast(r.captureId(), r.fetchedAt(), r.providerIssuedAt(),
                        r.returnedModel(), r.kind(), r.datasetKey(), r.locationRevision(), r.targetFrom(), r.targetTo(),
                        r.payloadSha256(), rows));
            }
            records = hydrated;
        }
        return new Page<>(List.copyOf(records), info(snapshot, ordinal, limit));
    }
    private static void requireCount(Snapshot s, int ordinal, int limit, int actual) {
        if (actual != Math.min(limit, s.count() - ordinal)) {
            throw WeatherFailure.unavailable();
        }
    }
    private PageInfo info(Snapshot s, int ordinal, int limit) {
        String next = ordinal + limit < s.count()
                ? cursors.encode(new WeatherCursor.Token("WX-CURSOR-2", s.actor(), s.location().farmId(),
                        s.location().revision(), s.type(), s.filterHash(), s.knownAt(), s.id(), s.selectionHash(),
                        limit, ordinal + limit, s.expiresAt()))
                : null;
        Long current = db.jdbc.queryForObject(
                "SELECT weather_location_revision FROM " + db.table("farm") + " WHERE id=?", Long.class,
                s.location().farmId());
        return new PageInfo(limit, next, s.knownAt(), s.id(), s.selectionHash(), s.expiresAt(),
                current != null && current == s.location().revision());
    }
}
