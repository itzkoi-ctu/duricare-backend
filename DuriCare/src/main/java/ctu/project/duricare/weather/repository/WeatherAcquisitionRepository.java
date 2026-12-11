package ctu.project.duricare.weather.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataRetrievalFailureException;

import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherJson;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Batch;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;

/** Acquisition identity and immutable rows; fenced job writer owns the transaction. */
public final class WeatherAcquisitionRepository {
    private final WeatherDatabase db;
    public WeatherAcquisitionRepository(WeatherDatabase db) {
        this.db = db;
    }
    public Location currentLocation(long farmId, boolean create) {
        return currentLocation(farmId, create, true);
    }
    /** Resolve saved or transient location metadata without writes or row locks. */
    public Location currentLocationRead(long farmId) {
        return currentLocation(farmId, false, false);
    }
    private Location currentLocation(long farmId, boolean create, boolean lock) {
        var farms = db.jdbc.query("SELECT id,weather_location_revision,latitude,longitude FROM " + db.table("farm")
                + " WHERE id=?" + (lock ? " FOR SHARE" : ""), (r, n) -> {
                    Double lat = (Double) r.getObject(3), lon = (Double) r.getObject(4);
                    WeatherPlanner.coordinates(lat, lon);
                    return new Location(null, r.getLong(1), r.getLong(2), lat, lon, false);
                }, farmId);
        if (farms.isEmpty()) {
            throw new WeatherFailure(404, "farm_not_found");
        }
        var farm = farms.get(0);
        var found = locations(farmId, farm.revision());
        if (!found.isEmpty()) {
            return found.get(0);
        }
        if (!create) {
            return farm;
        }
        var id = UUID.randomUUID();
        db.jdbc.update("INSERT INTO " + db.table("wx_location_version")
                + "(id,farm_id,location_revision,latitude,longitude,coordinate_sha256,request_timezone,enrolled,created_at) VALUES(?,?,?,?,?,?,'UTC',false,clock_timestamp()) ON CONFLICT(farm_id,location_revision) DO NOTHING",
                id, farmId, farm.revision(), farm.latitude(), farm.longitude(),
                WeatherPlanner.coordinateHash(farmId, farm.revision(), farm.latitude(), farm.longitude()));
        return locations(farmId, farm.revision()).get(0);
    }
    public List<Location> locations(long farm, long revision) {
        return db.jdbc.query(
                "SELECT id,farm_id,location_revision,latitude,longitude,enrolled FROM "
                        + db.table("wx_location_version") + " WHERE farm_id=? AND location_revision=?",
                (r, n) -> location(r), farm, revision);
    }
    public Location byId(UUID id) {
        var rows = db.jdbc.query("SELECT id,farm_id,location_revision,latitude,longitude,enrolled FROM "
                + db.table("wx_location_version") + " WHERE id=?", (r, n) -> location(r), id);
        if (rows.isEmpty()) {
            throw WeatherFailure.unavailable();
        }
        return rows.get(0);
    }
    static Location location(ResultSet r) throws SQLException {
        return new Location(r.getObject(1, UUID.class), r.getLong(2), r.getLong(3), r.getDouble(4), r.getDouble(5),
                r.getBoolean(6));
    }
    public void assertCurrent(Location location) {
        var current = currentLocation(location.farmId(), false);
        if (current.revision() != location.revision() || Double.compare(current.latitude(), location.latitude()) != 0
                || Double.compare(current.longitude(), location.longitude()) != 0) {
            throw new WeatherFailure(409, "location_changed");
        }
        if (!byId(location.id()).enrolled()) {
            throw new WeatherFailure(409, "location_changed");
        }
    }
    List<UUID> insert(UUID job, int chunk, UUID attempt, Location location, List<Batch> batches) {
        var ids = new ArrayList<UUID>();
        for (var batch : batches) {
            if (batch.points().size() > 5000) {
                throw WeatherFailure.invalid("invalid_payload");
            }
            UUID capture = UUID.randomUUID();
            int count = db.jdbc.update("INSERT INTO " + db.table("wx_capture")
                    + "(id,location_id,job_id,chunk_index,attempt_id,provider,dataset_key,kind,requested_model,request_started_at,fetched_at,from_time,to_time,request_start_date,request_end_date_inclusive,grid_latitude,grid_longitude,grid_elevation,returned_timezone,returned_utc_offset_seconds,adapter_version,request_sha256,payload_sha256,content_sha256,quality) VALUES(?,?,?,?,?,'OPEN_METEO',?,?,?,?,?,?,?,?,?,?,?,?,?,?,'WX-ADAPTER-1',?,?,?,?) ON CONFLICT(job_id,chunk_index,attempt_id,kind) DO NOTHING",
                    capture, location.id(), job, chunk, attempt, batch.dataset().name(), batch.kind().name(),
                    batch.dataset().requestedModel, Timestamp.from(batch.requestStartedAt()),
                    Timestamp.from(batch.fetchedAt()), Timestamp.from(batch.window().from()),
                    Timestamp.from(batch.window().to()), batch.requestStartDate(), batch.requestEndDateInclusive(),
                    batch.gridLatitude(), batch.gridLongitude(), batch.elevation(), batch.returnedTimezone(),
                    batch.offset(), batch.requestHash(), batch.payloadHash(), batch.contentHash(),
                    batch.complete() ? "COMPLETE" : "PARTIAL");
            if (count == 0) {
                var existing = db.jdbc.queryForMap(
                        "SELECT id,payload_sha256,content_sha256 FROM " + db.table("wx_capture")
                                + " WHERE job_id=? AND chunk_index=? AND attempt_id=? AND kind=?",
                        job, chunk, attempt, batch.kind().name());
                if (!batch.payloadHash().equals(existing.get("payload_sha256"))
                        || !batch.contentHash().equals(existing.get("content_sha256"))) {
                    throw new WeatherFailure(409, "idempotency_conflict");
                }
                ids.add((UUID) existing.get("id"));
                continue;
            }
            insertPoints(capture, location, batch);
            ids.add(capture);
        }
        return List.copyOf(ids);
    }
    // Three statements per bounded group, not per observation. Separate lookup after
    // INSERT is intentional: an ON CONFLICT loser must see the committed winner.
    private void insertPoints(UUID capture, Location location, Batch batch) {
        for (int from = 0; from < batch.points().size(); from += 250) {
            var points = batch.points().subList(from, Math.min(from + 250, batch.points().size()));
            var rows = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < points.size(); i++) {
                var point = points.get(i);
                var row = new LinkedHashMap<String, Object>();
                row.put("id", UUID.randomUUID());
                row.put("ordinal", i);
                row.put("variable", point.variable().name());
                row.put("unit", point.variable().unit);
                row.put("time_support", point.support());
                row.put("interval_start", point.start().toString());
                row.put("interval_end", point.end().toString());
                row.put("status", point.status());
                row.put("value", point.value());
                row.put("content_sha256", point.contentHash());
                rows.add(row);
            }
            String json = WeatherJson.json(rows);
            String input = "pg_catalog.jsonb_to_recordset(?::jsonb) AS x(id uuid,ordinal integer,variable text,unit text,time_support text,interval_start timestamptz,interval_end timestamptz,status text,value numeric,content_sha256 text)";
            db.jdbc.update("INSERT INTO " + db.table("wx_value_revision")
                    + "(id,location_id,kind,dataset_key,variable,unit,time_support,interval_start,interval_end,status,value,content_sha256) SELECT x.id,?,?,?,x.variable,x.unit,x.time_support,x.interval_start,x.interval_end,x.status,x.value,x.content_sha256 FROM "
                    + input
                    + " ORDER BY x.ordinal ON CONFLICT(location_id,kind,dataset_key,variable,interval_start,interval_end,content_sha256) DO NOTHING",
                    location.id(), batch.kind().name(), batch.dataset().name(), json);
            var existing = db.jdbc.query("SELECT v.id FROM " + input + " JOIN " + db.table("wx_value_revision")
                    + " v ON v.variable=x.variable AND v.interval_start=x.interval_start AND v.interval_end=x.interval_end AND v.content_sha256=x.content_sha256 WHERE v.location_id=? AND v.kind=? AND v.dataset_key=? ORDER BY x.ordinal",
                    (rs, n) -> rs.getObject(1, UUID.class), json, location.id(), batch.kind().name(),
                    batch.dataset().name());
            if (existing.size() != points.size()) {
                throw new DataRetrievalFailureException("Weather value lookup incomplete");
            }
            for (int i = 0; i < rows.size(); i++) {
                rows.get(i).put("id", existing.get(i));
            }
            db.jdbc.update("INSERT INTO " + db.table("wx_capture_value")
                    + "(capture_id,value_id,location_id,kind,dataset_key,variable,interval_start,interval_end) SELECT ?,x.id,?,?,?,x.variable,x.interval_start,x.interval_end FROM "
                    + input + " ORDER BY x.ordinal", capture, location.id(), batch.kind().name(),
                    batch.dataset().name(), WeatherJson.json(rows));
        }
    }

}
