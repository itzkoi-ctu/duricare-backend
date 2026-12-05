package ctu.project.duricare.weather.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import ctu.project.duricare.weather.exception.WeatherFailure;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Forecast;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

public final class WeatherQueryRepository {
    public record Query(String sql, List<Object> args) {
    }
    private final WeatherDatabase db;
    public WeatherQueryRepository(WeatherDatabase db) {
        this.db = db;
    }
    String columns() {
        return "v.id AS value_id,c.id AS capture_id,l.farm_id,l.location_revision,c.kind,c.dataset_key,v.variable,v.unit,v.interval_start,v.interval_end,v.time_support,v.value,v.status,c.fetched_at,c.provider_issued_at,v.content_sha256";
    }
    String joins() {
        return db.table("wx_capture") + " c JOIN " + db.table("wx_location_version") + " l ON l.id=c.location_id JOIN "
                + db.table("wx_capture_value") + " m ON m.capture_id=c.id JOIN " + db.table("wx_value_revision")
                + " v ON v.id=m.value_id";
    }
    public Query historyQuery(Location location, Kind kind, Window range, Set<Variable> variables, Instant knownAt,
            int limit) {
        if (kind != Kind.HISTORICAL_FORECAST && kind != Kind.REANALYSIS) {
            throw WeatherFailure.invalid("invalid_kind");
        }
        var args = new ArrayList<Object>(List.of(location.id(), kind.name(), floor(knownAt), ceil(range.from()),
                floor(range.to()), ceil(range.from()), ceil(range.to())));
        var vars = variables.stream().sorted().toList();
        if (vars.isEmpty()) {
            throw WeatherFailure.invalid("invalid_range");
        }
        vars.forEach(v -> args.add(v.name()));
        args.add(limit);
        String chosen = "SELECT DISTINCT ON(v.variable,v.interval_start,v.interval_end) " + columns() + " FROM "
                + joins()
                + " WHERE c.location_id=? AND c.kind=? AND c.fetched_at<=? AND ((v.variable='precipitation' AND v.interval_start>=? AND v.interval_end<=?) OR (v.variable<>'precipitation' AND v.interval_start>=? AND v.interval_start<?)) AND v.variable IN ("
                + String.join(",", Collections.nCopies(vars.size(), "?"))
                + ") ORDER BY v.variable,v.interval_start,v.interval_end,c.fetched_at DESC,c.id DESC";
        return new Query("SELECT * FROM (" + chosen + ") chosen ORDER BY interval_end,variable,value_id LIMIT ?",
                List.copyOf(args));
    }
    public List<StoredValue> history(Location loc, Kind kind, Window range, Set<Variable> variables, Instant knownAt) {
        var q = historyQuery(loc, kind, range, variables, knownAt, 3001);
        return db.jdbc.query(q.sql(), (r, n) -> value(r), q.args().toArray());
    }
    public List<StoredValue> forecast(Location loc, Window range, Instant knownAt) {
        var captures = db.jdbc.query("SELECT id FROM " + db.table("wx_capture")
                + " WHERE location_id=? AND kind='FORECAST' AND fetched_at<=? ORDER BY fetched_at DESC,id DESC LIMIT 1",
                (r, n) -> r.getObject(1, UUID.class), loc.id(), Timestamp.from(knownAt));
        if (captures.isEmpty()) {
            return List.of();
        }
        return captureValues(loc, captures.get(0), range, 5000);
    }
    List<StoredValue> captureValues(Location loc, UUID capture, Window range, int max) {
        return db.jdbc.query("SELECT " + columns() + " FROM " + joins()
                + " WHERE c.location_id=? AND c.id=? AND ((v.variable='precipitation' AND v.interval_start>=? AND v.interval_end<=?) OR (v.variable<>'precipitation' AND v.interval_start>=? AND v.interval_start<?)) ORDER BY v.interval_end,v.variable,v.id LIMIT ?",
                (r, n) -> value(r), loc.id(), capture, Timestamp.from(range.from()), Timestamp.from(range.to()),
                Timestamp.from(range.from()), Timestamp.from(range.to()), max);
    }
    public Query forecastIds(Location loc, Window target, Window captured, Instant knownAt) {
        return new Query("SELECT id AS capture_id,fetched_at FROM " + db.table("wx_capture")
                + " WHERE location_id=? AND kind='FORECAST' AND fetched_at>=? AND fetched_at<=? AND fetched_at<=? AND from_time<? AND to_time>? ORDER BY fetched_at DESC,id DESC LIMIT 3001",
                List.of(loc.id(), Timestamp.from(captured.from()), Timestamp.from(captured.to()),
                        Timestamp.from(knownAt), Timestamp.from(target.to()), Timestamp.from(target.from())));
    }
    public record Selection(Kind kind, Window window) {
    }
    public Map<Integer, List<StoredValue>> selectWindows(Location loc, List<Selection> selections, Instant knownAt) {
        var parts = new ArrayList<String>();
        var args = new ArrayList<Object>();
        for (int i = 0; i < selections.size(); i++) {
            var s = selections.get(i);
            Query q;
            if (s.kind() != Kind.FORECAST) {
                q = historyQuery(loc, s.kind(), s.window(), Set.of(Variable.precipitation), knownAt, 577);
            } else {
                String sql = "SELECT " + columns() + " FROM " + joins()
                        + " WHERE c.location_id=? AND c.id=(SELECT id FROM " + db.table("wx_capture")
                        + " WHERE location_id=? AND kind='FORECAST' AND fetched_at<=? ORDER BY fetched_at DESC,id DESC LIMIT 1) AND v.variable='precipitation' AND v.interval_start>=? AND v.interval_end<=? ORDER BY v.interval_end,v.id LIMIT 577";
                q = new Query(sql,
                        List.of(loc.id(), loc.id(), floor(knownAt), ceil(s.window().from()), floor(s.window().to())));
            }
            parts.add("SELECT " + i + " AS window_index,x.* FROM (" + q.sql() + ") x");
            args.addAll(q.args());
        }
        var result = new HashMap<Integer, List<StoredValue>>();
        db.jdbc.query(String.join(" UNION ALL ", parts), r -> {
            result.computeIfAbsent(r.getInt("window_index"), k -> new ArrayList<>()).add(value(r));
        }, args.toArray());
        if (result.values().stream().mapToInt(List::size).sum() > 576) {
            throw WeatherFailure.invalid("query_result_limit");
        }
        return result;
    }
    Forecast forecastRecord(Location loc, UUID capture, Window target, boolean includeValues) {
        var rows = db.jdbc.query(
                "SELECT id,fetched_at,provider_issued_at,returned_model,kind,dataset_key,payload_sha256 FROM "
                        + db.table("wx_capture") + " WHERE id=? AND location_id=? AND kind='FORECAST'",
                (r, n) -> new Forecast(r.getObject(1, UUID.class), r.getTimestamp(2).toInstant(), instant(r, 3),
                        r.getString(4), Kind.valueOf(r.getString(5)), Dataset.valueOf(r.getString(6)), loc.revision(),
                        target.from(), target.to(), r.getString(7), List.of()),
                capture, loc.id());
        if (rows.size() != 1) {
            throw WeatherFailure.unavailable();
        }
        var r = rows.get(0);
        var values = includeValues ? captureValues(loc, capture, target, 293) : List.<StoredValue>of();
        if (values.size() > 292) {
            throw WeatherFailure.invalid("query_result_limit");
        }
        return new Forecast(r.captureId(), r.fetchedAt(), r.providerIssuedAt(), r.returnedModel(), r.kind(),
                r.datasetKey(), r.locationRevision(), r.targetFrom(), r.targetTo(), r.payloadSha256(), values);
    }
    public static Instant instant(ResultSet r, int index) throws SQLException {
        var t = r.getTimestamp(index);
        return t == null ? null : t.toInstant();
    }
    static Timestamp floor(Instant instant) {
        return Timestamp.from(instant.truncatedTo(ChronoUnit.MICROS));
    }
    static Timestamp ceil(Instant instant) {
        var floor = instant.truncatedTo(ChronoUnit.MICROS);
        return Timestamp.from(floor.equals(instant) ? floor : floor.plusNanos(1000));
    }
    static StoredValue value(ResultSet r) throws SQLException {
        return new StoredValue(r.getObject("value_id", UUID.class), r.getObject("capture_id", UUID.class),
                r.getLong("farm_id"), r.getLong("location_revision"), Kind.valueOf(r.getString("kind")),
                Dataset.valueOf(r.getString("dataset_key")), Variable.valueOf(r.getString("variable")),
                r.getString("unit"), r.getTimestamp("interval_start").toInstant(),
                r.getTimestamp("interval_end").toInstant(), r.getString("time_support"), r.getBigDecimal("value"),
                r.getString("status"), r.getTimestamp("fetched_at").toInstant(),
                r.getTimestamp("provider_issued_at") == null ? null : r.getTimestamp("provider_issued_at").toInstant(),
                r.getString("content_sha256"));
    }
}
