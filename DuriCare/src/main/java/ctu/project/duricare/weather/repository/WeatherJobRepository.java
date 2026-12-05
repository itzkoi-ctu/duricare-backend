package ctu.project.duricare.weather.repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import ctu.project.duricare.weather.client.WeatherAdapter;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherJson;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Batch;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

/** Durable admission, claims and checkpoint fencing. Every mutation takes control→slot→job→farm. */
public final class WeatherJobRepository {
    public record Lease(UUID jobId, int slotId, UUID owner, long jobFence, long slotFence, int chunk, int attemptNo,
            UUID attemptId, Location location, Dataset dataset, String jobType, Window window) {
    }
    private final WeatherDatabase db;
    private final WeatherAcquisitionRepository acquisitions;
    public WeatherJobRepository(WeatherDatabase db, WeatherAcquisitionRepository acquisitions) {
        this.db = db;
        this.acquisitions = acquisitions;
    }
    public UUID enqueue(Location location, Dataset dataset, String type, Window range, String dedup, Long actor) {
        return db.tx(() -> {
            db.control();
            acquisitions.assertCurrent(location);
            String requestHash = WeatherJson
                    .hash(WeatherJson.canonical(List.of(location.farmId(), location.revision(), dataset, type, range)));
            var existing = db.jdbc
                    .queryForList("SELECT id,request_sha256 FROM " + db.table("wx_job") + " WHERE dedup_key=?", dedup);
            if (!existing.isEmpty()) {
                if (!requestHash.equals(existing.get(0).get("request_sha256"))) {
                    throw new WeatherFailure(409, "idempotency_conflict");
                }
                return (UUID) existing.get(0).get("id");
            }
            if ("BACKFILL".equals(type)) {
                int farm = db.jdbc.queryForObject("SELECT count(*) FROM " + db.table("wx_job") + " j JOIN "
                        + db.table("wx_location_version")
                        + " l ON l.id=j.location_id WHERE j.job_type='BACKFILL' AND j.state IN ('QUEUED','RUNNING','PARTIAL') AND l.farm_id=?",
                        Integer.class, location.farmId());
                int total = db.jdbc.queryForObject(
                        "SELECT count(*) FROM " + db.table("wx_job")
                                + " WHERE job_type='BACKFILL' AND state IN ('QUEUED','RUNNING','PARTIAL')",
                        Integer.class);
                if (farm >= 10 || total >= 50) {
                    throw new WeatherFailure(429, "weather_queue_full");
                }
            } else {
                Integer active = db.jdbc.queryForObject(
                        "SELECT count(*) FROM " + db.table("wx_job")
                                + " WHERE location_id=? AND job_type=? AND state IN ('QUEUED','RUNNING','PARTIAL')",
                        Integer.class, location.id(), type);
                if (active != null && active > 0) {
                    return null;
                } // No unbounded durable scheduled backlog.
            }
            int chunks = "POLL".equals(type)
                    ? 1
                    : (int) ((Duration.between(range.from(), range.to()).toDays() + 6) / 7);
            if (chunks < 1 || chunks > 13) {
                throw WeatherFailure.invalid("invalid_range");
            }
            UUID id = UUID.randomUUID();
            db.jdbc.update("INSERT INTO " + db.table("wx_job")
                    + "(id,location_id,dataset_key,job_type,dedup_key,requested_by,request_sha256,from_time,to_time,chunk_count,state,next_attempt_at,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,'QUEUED',clock_timestamp(),clock_timestamp())",
                    id, location.id(), dataset.name(), type, dedup, actor, requestHash, Timestamp.from(range.from()),
                    Timestamp.from(range.to()), chunks);
            return id;
        });
    }
    public Location enroll(long farm, long expected, boolean enabled) {
        return db.tx(() -> {
            db.control();
            var loc = acquisitions.currentLocation(farm, true);
            if (loc.revision() != expected) {
                throw new WeatherFailure(409, "location_changed");
            }
            Integer count = db.jdbc.queryForObject("SELECT count(*) FROM " + db.table("wx_location_version")
                    + " l JOIN " + db.table("farm")
                    + " f ON f.id=l.farm_id AND f.weather_location_revision=l.location_revision WHERE l.enrolled",
                    Integer.class);
            if (enabled && !loc.enrolled() && count != null && count >= 5) {
                throw new WeatherFailure(429, "weather_queue_full");
            }
            db.jdbc.update("UPDATE " + db.table("wx_location_version")
                    + " SET enrolled=?,enrollment_version=enrollment_version+1 WHERE id=?", enabled, loc.id());
            if (!enabled) {
                db.jdbc.update("UPDATE " + db.table("wx_job")
                        + " SET state='CANCELLED',version=version+1,fence_epoch=fence_epoch+1,lease_owner=NULL,lease_until=NULL,finished_at=clock_timestamp(),safe_error_code='LOCATION_DISABLED' WHERE location_id=? AND state IN ('QUEUED','RUNNING','PARTIAL')",
                        loc.id());
            }
            return acquisitions.byId(loc.id());
        });
    }
    public List<Location> enrolled() {
        return db.tx(() -> {
            var result = db.jdbc.query(
                    "SELECT l.id,l.farm_id,l.location_revision,l.latitude,l.longitude,l.enrolled FROM "
                            + db.table("wx_location_version") + " l JOIN " + db.table("farm")
                            + " f ON f.id=l.farm_id AND f.weather_location_revision=l.location_revision WHERE l.enrolled ORDER BY l.farm_id LIMIT 6",
                    (r, n) -> WeatherAcquisitionRepository.location(r));
            if (result.size() > 5) {
                throw WeatherFailure.unavailable();
            }
            return result;
        });
    }
    public Lease claim(boolean collector, boolean backfill) {
        if (!collector && !backfill) {
            return null;
        }
        return db.tx(() -> {
            // Non-locking hint only: an idle poll must not serialize public pages.
            // False negatives caused by a concurrent enqueue are picked up next tick.
            // A positive hint grants no claim: all existing checks run under control.
            Boolean due = db.jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM " + db.table("wx_job")
                    + " WHERE (state IN ('QUEUED','PARTIAL') OR state='RUNNING' AND lease_until<=clock_timestamp()) AND next_attempt_at<=clock_timestamp() AND ((? AND job_type IN ('POLL','RECONCILE')) OR (? AND job_type='BACKFILL')))",
                    Boolean.class, collector, backfill);
            if (!Boolean.TRUE.equals(due)) {
                return null;
            }
            db.control();
            Instant now = db.now();
            int minute = db.jdbc.queryForObject(
                    "SELECT count(*) FROM " + db.table("wx_attempt") + " WHERE reserved_at>=?", Integer.class,
                    Timestamp.from(now.minusSeconds(60)));
            int day = db.jdbc.queryForObject("SELECT count(*) FROM " + db.table("wx_attempt") + " WHERE reserved_at>=?",
                    Integer.class, Timestamp.from(WeatherPlanner.day(now)));
            if (minute >= 10 || day >= 200) {
                return null;
            }
            var slots = db.jdbc.queryForList("SELECT id,fence_epoch FROM " + db.table("wx_worker_slot")
                    + " WHERE id>0 AND (lease_until IS NULL OR lease_until<=clock_timestamp()) ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED");
            if (slots.isEmpty()) {
                return null;
            }
            var rows = db.jdbc.queryForList("SELECT * FROM " + db.table("wx_job")
                    + " WHERE (state IN ('QUEUED','PARTIAL') OR state='RUNNING' AND lease_until<=clock_timestamp()) AND next_attempt_at<=clock_timestamp() AND ((? AND job_type IN ('POLL','RECONCILE')) OR (? AND job_type='BACKFILL')) ORDER BY next_attempt_at,created_at,id LIMIT 1 FOR UPDATE SKIP LOCKED",
                    collector, backfill);
            if (rows.isEmpty()) {
                return null;
            }
            var row = rows.get(0);
            UUID job = (UUID) row.get("id");
            int chunk = ((Number) row.get("next_chunk")).intValue();
            var location = acquisitions.byId((UUID) row.get("location_id"));
            try {
                acquisitions.assertCurrent(location);
            } catch (WeatherFailure changed) {
                failUnclaimed(job, "LOCATION_CHANGED");
                return null;
            }
            int attempts = db.jdbc.queryForObject(
                    "SELECT count(*) FROM " + db.table("wx_attempt") + " WHERE job_id=? AND chunk_index=?",
                    Integer.class, job, chunk);
            if (attempts >= 3) {
                failUnclaimed(job, "ATTEMPTS_EXHAUSTED");
                return null;
            }
            int slot = ((Number) slots.get(0).get("id")).intValue();
            long sf = ((Number) slots.get(0).get("fence_epoch")).longValue();
            long jf = ((Number) row.get("fence_epoch")).longValue();
            if (sf == Long.MAX_VALUE || jf == Long.MAX_VALUE) {
                throw WeatherFailure.unavailable();
            }
            sf++;
            jf++;
            UUID owner = UUID.randomUUID(), attempt = UUID.randomUUID();
            db.jdbc.update("UPDATE " + db.table("wx_worker_slot")
                    + " SET lease_owner=?,lease_until=clock_timestamp()+interval '90 seconds',fence_epoch=? WHERE id=?",
                    owner, sf, slot);
            db.jdbc.update("UPDATE " + db.table("wx_job")
                    + " SET state='RUNNING',version=version+1,fence_epoch=?,lease_owner=?,lease_until=clock_timestamp()+interval '90 seconds',started_at=coalesce(started_at,clock_timestamp()) WHERE id=?",
                    jf, owner, job);
            db.jdbc.update("INSERT INTO " + db.table("wx_attempt")
                    + "(id,job_id,chunk_index,attempt_no,fence_epoch,reserved_at,started_at,outcome) VALUES(?,?,?,?,?,clock_timestamp(),clock_timestamp(),'RESERVED')",
                    attempt, job, chunk, attempts + 1, jf);
            Instant from = ((Timestamp) row.get("from_time")).toInstant(),
                    to = ((Timestamp) row.get("to_time")).toInstant();
            String type = (String) row.get("job_type");
            if (!"POLL".equals(type)) {
                from = from.plus(chunk * 7L, ChronoUnit.DAYS);
                Instant end = from.plus(7, ChronoUnit.DAYS);
                if (end.isBefore(to)) {
                    to = end;
                }
            }
            return new Lease(job, slot, owner, jf, sf, chunk, attempts + 1, attempt, location,
                    Dataset.valueOf((String) row.get("dataset_key")), type, new Window(from, to));
        });
    }
    private void failUnclaimed(UUID id, String reason) {
        db.jdbc.update("UPDATE " + db.table("wx_job")
                + " SET state='FAILED',version=version+1,fence_epoch=fence_epoch+1,lease_owner=NULL,lease_until=NULL,finished_at=clock_timestamp(),safe_error_code=? WHERE id=?",
                reason, id);
    }
    private void fence(Lease lease) {
        db.control();
        var slots = db.jdbc.queryForList("SELECT id FROM " + db.table("wx_worker_slot")
                + " WHERE id=? AND lease_owner=? AND fence_epoch=? AND lease_until>clock_timestamp() FOR UPDATE",
                lease.slotId(), lease.owner(), lease.slotFence());
        var jobs = db.jdbc.queryForList("SELECT id FROM " + db.table("wx_job")
                + " WHERE id=? AND state='RUNNING' AND lease_owner=? AND fence_epoch=? AND next_chunk=? AND lease_until>clock_timestamp() FOR UPDATE",
                lease.jobId(), lease.owner(), lease.jobFence(), lease.chunk());
        if (slots.size() != 1 || jobs.size() != 1) {
            throw new WeatherFailure(409, "lease_lost");
        }
        acquisitions.assertCurrent(lease.location());
    }
    public boolean heartbeat(Lease lease) {
        try {
            return db.tx(() -> {
                fence(lease);
                db.jdbc.update(
                        "UPDATE " + db.table("wx_worker_slot")
                                + " SET lease_until=clock_timestamp()+interval '90 seconds' WHERE id=?",
                        lease.slotId());
                db.jdbc.update("UPDATE " + db.table("wx_job")
                        + " SET lease_until=clock_timestamp()+interval '90 seconds',version=version+1 WHERE id=?",
                        lease.jobId());
                return true;
            });
        } catch (RuntimeException lost) {
            return false;
        }
    }
    public List<UUID> complete(Lease lease, List<Batch> batches, int responseBytes) {
        return db.tx(() -> {
            db.control();
            if (batches.isEmpty() || responseBytes < 0 || responseBytes > WeatherAdapter.MAX_BYTES
                    || batches.stream().mapToInt(b -> b.points().size()).sum() > 5000
                    || batches.stream().map(Batch::kind).distinct().count() != batches.size()) {
                throw WeatherFailure.invalid("invalid_payload");
            }
            for (var b : batches) {
                if (b.dataset() != lease.dataset() || !b.window().equals(lease.window())) {
                    throw WeatherFailure.invalid("invalid_payload");
                }
            }
            var done = db.jdbc.queryForList("SELECT outcome FROM " + db.table("wx_attempt")
                    + " WHERE id=? AND job_id=? AND chunk_index=? AND fence_epoch=? AND outcome IN ('ACCEPTED','PARTIAL')",
                    lease.attemptId(), lease.jobId(), lease.chunk(), lease.jobFence());
            if (!done.isEmpty()) {
                var old = db.jdbc.queryForList(
                        "SELECT id,kind,payload_sha256,content_sha256 FROM " + db.table("wx_capture")
                                + " WHERE attempt_id=? AND job_id=? AND chunk_index=? AND location_id=?",
                        lease.attemptId(), lease.jobId(), lease.chunk(), lease.location().id());
                if (old.size() != batches.size()) {
                    throw new WeatherFailure(409, "idempotency_conflict");
                }
                var replay = new ArrayList<UUID>();
                for (var b : batches) {
                    var match = old.stream()
                            .filter(x -> b.kind().name().equals(x.get("kind"))
                                    && b.payloadHash().equals(x.get("payload_sha256"))
                                    && b.contentHash().equals(x.get("content_sha256")))
                            .findFirst().orElseThrow(() -> new WeatherFailure(409, "idempotency_conflict"));
                    replay.add((UUID) match.get("id"));
                }
                return List.copyOf(replay); // Acknowledgement only; no stale-worker mutation.
            }
            fence(lease);
            var captures = acquisitions.insert(lease.jobId(), lease.chunk(), lease.attemptId(), lease.location(),
                    batches);
            fence(lease); // Clock can pass during a large insert; rollback every row if lease expired.
            boolean complete = batches.stream().allMatch(Batch::complete);
            db.jdbc.update(
                    "UPDATE " + db.table("wx_attempt")
                            + " SET finished_at=clock_timestamp(),response_bytes=?,outcome=? WHERE id=?",
                    responseBytes, complete ? "ACCEPTED" : "PARTIAL", lease.attemptId());
            if (complete) {
                db.jdbc.update("UPDATE " + db.table("wx_job")
                        + " SET next_chunk=next_chunk+1,state=CASE WHEN next_chunk+1=chunk_count THEN 'SUCCEEDED' ELSE 'QUEUED' END,finished_at=CASE WHEN next_chunk+1=chunk_count THEN clock_timestamp() ELSE NULL END,version=version+1,lease_owner=NULL,lease_until=NULL,next_attempt_at=clock_timestamp(),safe_error_code=NULL WHERE id=?",
                        lease.jobId());
                releaseSlot(lease);
            } else {
                finishFailure(lease, "MISSING_LOGICAL_SLOTS", true, null);
            }
            return captures;
        });
    }
    public void failed(Lease lease, String code, boolean retry, Integer retryAfterSeconds) {
        db.tx(() -> {
            fence(lease);
            db.jdbc.update(
                    "UPDATE " + db.table("wx_attempt")
                            + " SET finished_at=clock_timestamp(),safe_error_code=?,outcome='FAILED' WHERE id=?",
                    safe(code), lease.attemptId());
            finishFailure(lease, safe(code), retry, retryAfterSeconds);
            return null;
        });
    }
    private void finishFailure(Lease lease, String code, boolean retry, Integer retryAfterSeconds) {
        boolean again = retry && lease.attemptNo() < 3;
        int delay = lease.attemptNo() == 1 ? 5 : 30;
        if (retryAfterSeconds != null) {
            delay = Math.max(delay, Math.min(60, Math.max(0, retryAfterSeconds)));
        }
        db.jdbc.update("UPDATE " + db.table("wx_job")
                + " SET state=?,version=version+1,lease_owner=NULL,lease_until=NULL,next_attempt_at=clock_timestamp()+(? * interval '1 second'),finished_at=CASE WHEN ? THEN NULL ELSE clock_timestamp() END,safe_error_code=? WHERE id=?",
                again ? "PARTIAL" : "FAILED", delay, again, safe(code), lease.jobId());
        releaseSlot(lease);
    }
    private void releaseSlot(Lease lease) {
        db.jdbc.update(
                "UPDATE " + db.table("wx_worker_slot")
                        + " SET lease_owner=NULL,lease_until=NULL WHERE id=? AND lease_owner=? AND fence_epoch=?",
                lease.slotId(), lease.owner(), lease.slotFence());
    }
    private static String safe(String code) {
        return Set.of("MISSING_LOGICAL_SLOTS", "HTTP_RETRYABLE", "HTTP_TERMINAL", "TRANSPORT_TIMEOUT",
                "INVALID_PAYLOAD", "LEASE_LOST", "LOCATION_CHANGED").contains(code) ? code : "INVALID_PAYLOAD";
    }
    public Map<String, Object> cancel(UUID id, long version) {
        return db.tx(() -> {
            db.control();
            var rows = db.jdbc.queryForList("SELECT * FROM " + db.table("wx_job") + " WHERE id=? FOR UPDATE", id);
            if (rows.isEmpty()) {
                throw new WeatherFailure(404, "job_not_found");
            }
            var row = rows.get(0);
            if ("CANCELLED".equals(row.get("state"))) {
                return row;
            }
            if (((Number) row.get("version")).longValue() != version) {
                throw new WeatherFailure(409, "version_conflict");
            }
            db.jdbc.update("UPDATE " + db.table("wx_job")
                    + " SET state='CANCELLED',version=version+1,fence_epoch=fence_epoch+1,lease_owner=NULL,lease_until=NULL,finished_at=clock_timestamp() WHERE id=?",
                    id);
            return db.jdbc.queryForMap("SELECT * FROM " + db.table("wx_job") + " WHERE id=?", id);
        });
    }
}
