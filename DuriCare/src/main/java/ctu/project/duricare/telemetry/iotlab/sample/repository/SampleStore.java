package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;

import jakarta.persistence.PersistenceException;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.sample.config.SampleSettings;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.telemetry.source.service.ZoneSourceRoutingCoordinator;

/** Short READ COMMITTED transactions only. HTTP never runs inside this boundary. */
@Component
public class SampleStore {
    final JdbcTemplate jdbc;
    final String app;
    private final DataSource dataSource;
    private final PlatformTransactionManager manager;
    private final CurrentUserContext users;
    private final SampleSettings settings;
    private final SourceIdentityProperties identity;
    private final IotLabProperties polling;
    private final ZoneSourceRoutingCoordinator routing;
    private final ZoneSourceCatalog sourceCatalog;
    private final SampleCatalog catalog;
    private final SampleResources isolated;
    private final SampleRouting isolatedRouting;
    private final boolean routingEnabled;
    @Autowired
    public SampleStore(SampleResources isolated, CurrentUserContext users, SampleSettings settings,
            SourceIdentityProperties identity, IotLabProperties polling, ZoneSourceSettings zoneSettings,
            SampleCatalog catalog) {
        this.isolated = isolated;
        this.users = users;
        this.settings = settings;
        this.identity = identity;
        this.polling = polling;
        this.catalog = catalog;
        this.app = isolated.schema + ".";
        this.jdbc = isolated.jdbc;
        this.manager = isolated.manager;
        this.dataSource = isolated.allocated() ? isolated.dataSource() : null;
        this.isolatedRouting = isolated.allocated() ? new SampleRouting(jdbc, app, users) : null;
        this.routing = null;
        this.sourceCatalog = null;
        this.routingEnabled = zoneSettings.enabled();
    }
    /** Existing explicit fixture constructor; not selected by Spring production wiring. */
    static final String OPS = "duricare_iotlab_sample.operation", ITEMS = "duricare_iotlab_sample.item",
            SLOTS = "duricare_iotlab_sample.active_slot";
    public SampleStore(DataSource ds, PlatformTransactionManager manager, SourceSchemaCheck schema,
            CurrentUserContext users, SampleSettings settings, SourceIdentityProperties identity,
            IotLabProperties polling, ZoneSourceRoutingCoordinator routing, ZoneSourceCatalog sourceCatalog,
            SampleCatalog catalog) {
        this.isolated = null;
        this.isolatedRouting = null;
        this.routingEnabled = routing.enabled();
        this.dataSource = ds;
        this.jdbc = new JdbcTemplate(ds);
        this.manager = manager;
        this.app = schema.schema() + ".";
        this.users = users;
        this.settings = settings;
        this.identity = identity;
        this.polling = polling;
        this.routing = routing;
        this.sourceCatalog = sourceCatalog;
        this.catalog = catalog;
    }
    public CurrentUserContext.Identity identity() {
        var u = users.getCurrentUser();
        if (u.role() != Role.ADMIN || u.systemInvocation() || u.farmId() != null) {
            throw new ForbiddenException();
        }
        return u;
    }
    public long actor() {
        var u = identity();
        var found = jdbc.queryForList(
                "SELECT id FROM " + app + "app_user WHERE email=? AND enabled AND role='ADMIN' AND farm_id IS NULL"
                        + (TransactionSynchronizationManager.isCurrentTransactionReadOnly() ? "" : " FOR SHARE"),
                Long.class, u.email());
        if (found.size() != 1) {
            throw new ForbiddenException();
        }
        return found.get(0);
    }
    void flags() {
        if (!settings.enabled()) {
            throw new SampleFailure(503, "ITS_DISABLED");
        }
        if (polling.isEnabled() || !identity.metadataEnabled() || identity.scopedWriterEnabled() || !routingEnabled
                || !settings.farmVisualEnabled()) {
            throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
        }
    }
    void ready() {
        if (!settings.enabled()) {
            throw new SampleFailure(503, "ITS_DISABLED");
        }
        try {
            if (isolated == null) {
                sourceCatalog.requireReady();
            } else {
                isolated.requireReady();
            }
            catalog.requireReady(jdbc);
        } catch (ZoneSourceFailure | SourceIdentityException e) {
            throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
        }
    }
    public <T> T tx(boolean readOnly, Supplier<T> work) {
        identity();
        if (isolated != null) {
            isolated.requireEnabled();
        }
        try {
            var pool = dataSource instanceof HikariDataSource h ? h : dataSource.unwrap(HikariDataSource.class);
            if (pool == null || pool.getConnectionTimeout() <= 0 || pool.getConnectionTimeout() > 5000) {
                throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
            }
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
            }
            var t = new TransactionTemplate(manager);
            t.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            t.setReadOnly(readOnly);
            t.setTimeout(10);
            return t.execute(status -> {
                Boolean valid = jdbc.execute((ConnectionCallback<Boolean>) c -> !c.getAutoCommit()
                        && c.getTransactionIsolation() == Connection.TRANSACTION_READ_COMMITTED);
                if (!Boolean.TRUE.equals(valid)) {
                    throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
                }
                jdbc.queryForMap(
                        "SELECT set_config('TimeZone','UTC',true),set_config('lock_timeout','2s',true),set_config('statement_timeout','5s',true),set_config('idle_in_transaction_session_timeout','10s',true)");
                if (isolated != null) {
                    isolated.verifyConnection();
                }
                return work.get();
            });
        } catch (SQLException | DataAccessException | TransactionException | PersistenceException e) {
            throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
        }
    }
    public IdempotentReadingWriter sampleWriter(IdempotentReadingWriter legacy) {
        return isolated == null ? legacy : isolated.writer();
    }
    public void requireTransaction(DataSource writerDataSource) {
        if (writerDataSource != dataSource || !TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.getResource(dataSource) == null) {
            throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
        }
        if (isolated != null && TransactionSynchronizationManager.getResource(manager) == null) {
            // JDBC manager binds to DataSource, not to itself; verify the actual holder is transactional.
            Object holder = TransactionSynchronizationManager.getResource(dataSource);
            if (!(holder instanceof ConnectionHolder c) || !c.isSynchronizedWithTransaction()) {
                throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
            }
        }
    }
    public List<Map<String, Object>> existingReading(String externalId) {
        return jdbc.queryForList(
                "SELECT id,sensor_id,source_stream_id,source_assignment_id,value,record_at,source,observed_unit FROM "
                        + app + "sensor_reading WHERE source='IOTLAB' AND external_id=?",
                externalId);
    }
    public Instant now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant();
    }
    public static Instant instant(Object v) {
        return ((Timestamp) v).toInstant();
    }
    Map<String, Object> row(long actor, UUID op, boolean lock) {
        var rows = jdbc.queryForList(
                "SELECT * FROM " + OPS + " WHERE actor_id=? AND operation_id=?" + (lock ? " FOR UPDATE" : ""), actor,
                op);
        return rows.isEmpty() ? null : rows.get(0);
    }
    static boolean terminal(Map<String, Object> r) {
        return Set.of("TERMINAL", "EXPIRED").contains(r.get("state"));
    }
    static Map<String, Object> object(Object raw) {
        if (raw == null) {
            return null;
        }
        return SampleCodec.readJson(raw.toString(), Map.class);
    }
    public record Admission(boolean fresh, long actor, UUID op, UUID token, SampleCodec.Command command,
            Map<String, Object> target) {
    }
    public Admission admit(SampleCodec.Command c) {
        return admit(c, () -> {
        });
    }
    public Admission admit(SampleCodec.Command c, Runnable transportPreflight) {
        return tx(false, () -> {
            long a = actor();
            ready();
            long key = Long.parseUnsignedLong(SampleCodec.sha("ITS-1\n" + a + "\n" + c.operationId()).substring(0, 16),
                    16);
            jdbc.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, key);
            // Separate statement after the advisory lock: READ COMMITTED replay sees a just-committed admission.
            var existing = row(a, c.operationId(), false);
            if (existing != null) {
                if (!Arrays.equals((byte[]) existing.get("request_sha256"), HexFormat.of().parseHex(c.hash()))) {
                    throw SampleFailure.conflict("ITS_OPERATION_BODY_CONFLICT");
                }
                return new Admission(false, a, c.operationId(), null, c, object(existing.get("target_snapshot")));
            }
            flags();
            lock(c);
            Map<String, Object> target = target(c);
            transportPreflight.run(); // Pure policy only, after replay and target authorization, before durable admission.
            Instant n = now();
            if (c.to().isAfter(n) || c.from().isBefore(n.minus(Duration.ofDays(30)))) {
                throw new SampleFailure(400, "ITS_WINDOW_INVALID");
            }
            var slot = jdbc.queryForList("SELECT o.state,o.deadline_at FROM " + SLOTS + " s JOIN " + OPS
                    + " o ON o.actor_id=s.actor_id AND o.operation_id=s.operation_id WHERE s.mapping_id=? FOR UPDATE OF s,o",
                    c.id("mappingId"));
            if (!slot.isEmpty() && !terminal(slot.get(0)) && instant(slot.get(0).get("deadline_at")).isAfter(now())) {
                throw SampleFailure.conflict("ITS_MAPPING_BUSY");
            }
            UUID claim = UUID.randomUUID();
            jdbc.update("INSERT INTO " + OPS
                    + "(actor_id,operation_id,request_sha256,canonical_body,mapping_id,source_stream_id,assignment_id,sensor_id,zone_id,farm_id,expected_mapping_version,expected_assignment_version,target_snapshot,mapping_snapshot,progress_snapshot,from_at,to_at,reason,created_at,deadline_at,claim_token,state) VALUES(?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?::jsonb,(SELECT to_jsonb(m) FROM "
                    + app + "iotlab_stream_mapping m WHERE id=?),(SELECT to_jsonb(p) FROM " + app
                    + "iotlab_mapping_progress p WHERE mapping_id=?),?,?,?,?,?,?,'ADMITTED')", a, c.operationId(),
                    HexFormat.of().parseHex(c.hash()), c.canonical(), c.id("mappingId"), c.id("sourceStreamId"),
                    c.id("assignmentId"), c.id("sensorId"), Long.parseLong(target.get("zoneId").toString()),
                    Long.parseLong(target.get("farmId").toString()), c.id("expectedMappingVersion"),
                    c.id("expectedAssignmentVersion"), SampleCodec.json(target), c.id("mappingId"), c.id("mappingId"),
                    Timestamp.from(c.from()), Timestamp.from(c.to()), c.text("reason"), Timestamp.from(n),
                    Timestamp.from(n.plusSeconds(90)), claim);
            jdbc.update("INSERT INTO " + SLOTS
                    + "(mapping_id,actor_id,operation_id) VALUES(?,?,?) ON CONFLICT(mapping_id) DO UPDATE SET actor_id=excluded.actor_id,operation_id=excluded.operation_id",
                    c.id("mappingId"), a, c.operationId());
            return new Admission(true, a, c.operationId(), claim, c, target);
        });
    }
    private void lock(SampleCodec.Command c) {
        if (isolatedRouting != null) {
            isolatedRouting.lock(c);
            return;
        }
        try {
            routing.lock(List.of(c.id("sourceStreamId")), c.id("sensorId"), c.id("mappingId"));
        } catch (ZoneSourceFailure e) {
            throw new SampleFailure(e.status() >= 500 ? 503 : 409,
                    e.status() >= 500 ? "ITS_STORE_UNAVAILABLE" : "ITS_TARGET_CHANGED");
        } catch (SourceIdentityException | ResourceNotFoundException e) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
    }
    /** Reads only after the coordinator's stream/parent/Zone/Sensor/mapping locks. */
    Map<String, Object> target(SampleCodec.Command c) {
        try {
            if (isolatedRouting == null) {
                users.assertZoneAccess(c.text("zoneCode"));
            } else {
                isolatedRouting.zone(c.text("zoneCode"));
            }
        } catch (ResourceNotFoundException e) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        var rows = jdbc.queryForList(
                "SELECT m.*,s.id AS sensor_id,s.unit AS sensor_unit,s.type AS sensor_type_live,z.code AS zone_code,z.farm_id,x.id AS assignment_id,x.version AS assignment_version,x.effective_to,x.expected_unit AS assignment_unit,x.expected_external_sensor_id,x.zone_id AS assignment_zone,x.farm_id AS assignment_farm,t.external_id AS stream_external,t.provider_id AS stream_provider,t.retired_at AS stream_retired,p.adapter_kind,p.config_ref,p.retired_at AS provider_retired,n.external_id AS station_external,n.kind AS node_kind,n.provider_id AS node_provider,n.retired_at AS node_retired,t.sensor_type AS stream_type,x.sensor_type AS assignment_type FROM "
                        + app + "iotlab_stream_mapping m JOIN " + app + "sensor s ON s.id=? JOIN " + app
                        + "zone z ON z.id=s.zone_id JOIN " + app
                        + "source_assignment x ON x.source_stream_id=m.source_stream_id JOIN " + app
                        + "source_stream t ON t.id=m.source_stream_id JOIN " + app
                        + "source_provider p ON p.id=t.provider_id JOIN " + app
                        + "source_node n ON n.id=t.node_id WHERE m.id=? AND x.id=?",
                c.id("sensorId"), c.id("mappingId"), c.id("assignmentId"));
        if (rows.size() != 1) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        var r = rows.get(0);
        if (Boolean.TRUE.equals(r.get("enabled"))) {
            throw SampleFailure.conflict("ITS_MAPPING_STATE_CONFLICT");
        }
        if (!Objects.equals(r.get("version"), c.id("expectedMappingVersion"))
                || !Objects.equals(r.get("assignment_version"), c.id("expectedAssignmentVersion"))) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        for (String k : List.of("pending_from", "pending_to", "pending_end")) {
            if (r.get(k) != null) {
                throw SampleFailure.conflict("ITS_PENDING_OR_BLOCKED");
            }
        }
        if (!jdbc.queryForList("SELECT mapping_id FROM " + app
                + "iotlab_mapping_progress WHERE mapping_id=? AND (blocked_since IS NOT NULL OR restart_from IS NOT NULL)",
                c.id("mappingId")).isEmpty()) {
            throw SampleFailure.conflict("ITS_PENDING_OR_BLOCKED");
        }
        boolean valid = Objects.equals(r.get("source_stream_id"), c.id("sourceStreamId"))
                && Objects.equals(r.get("zone_id"), r.get("assignment_zone"))
                && Objects.equals(r.get("farm_id"), r.get("assignment_farm"))
                && Objects.equals(r.get("zone_code"), c.text("zoneCode"))
                && Objects.equals(r.get("sensor_type"), r.get("sensor_type_live"))
                && Objects.equals(r.get("stream_type"), r.get("sensor_type_live"))
                && Objects.equals(r.get("assignment_type"), r.get("sensor_type_live"))
                && Objects.equals(r.get("provider_id"), r.get("stream_provider"))
                && Objects.equals(r.get("provider_id"), r.get("node_provider"))
                && Objects.equals(r.get("stream_external"), Objects.toString(r.get("stream_id")))
                && Objects.equals(r.get("station_external"), Objects.toString(r.get("station_id")))
                && Objects.equals(r.get("expected_unit"), r.get("assignment_unit")) && r.get("expected_unit") != null
                && ObservationResultParser.normalizeUnit(Objects.toString(r.get("sensor_unit"), ""))
                        .equals(ObservationResultParser.normalizeUnit(r.get("expected_unit").toString()))
                && Objects.equals(r.get("expected_external_sensor_id"),
                        Objects.toString(r.get("expected_sensor_id"), null))
                && "IOTLAB_HTTP".equals(r.get("adapter_kind")) && "legacy-iotlab".equals(r.get("config_ref"))
                && "STATION".equals(r.get("node_kind"));
        for (String k : List.of("effective_to", "stream_retired", "provider_retired", "node_retired")) {
            if (r.get(k) != null) {
                valid = false;
            }
        }
        // Confirm exact Sensor membership too, not merely same Zone/type.
        if (!jdbc.queryForList("SELECT id FROM " + app
                + "source_assignment WHERE id=? AND sensor_id=? AND zone_id=? AND farm_id=? AND effective_to IS NULL",
                c.id("assignmentId"), c.id("sensorId"), r.get("zone_id"), r.get("farm_id")).isEmpty() && valid) {
            var t = new LinkedHashMap<String, Object>();
            for (String k : List.of("mappingId", "sourceStreamId", "assignmentId", "sensorId")) {
                t.put(k, c.text(k));
            }
            t.put("zoneId", r.get("zone_id").toString());
            t.put("farmId", r.get("farm_id").toString());
            t.put("zoneCode", c.text("zoneCode"));
            t.put("mappingVersion", c.text("expectedMappingVersion"));
            t.put("assignmentVersion", c.text("expectedAssignmentVersion"));
            t.put("rawStreamId", r.get("stream_id").toString());
            t.put("expectedUnit", r.get("expected_unit"));
            t.put("expectedExternalSensorId", r.get("expected_external_sensor_id"));
            return t;
        }
        throw SampleFailure.conflict("ITS_TARGET_CHANGED");
    }
    public Map<String, Object> fence(Admission a) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
        }
        if (actor() != a.actor()) {
            throw new ForbiddenException();
        }
        flags();
        var c = a.command();
        lock(c);
        target(c);
        var r = row(a.actor(), a.op(), true);
        if (r == null || !Objects.equals(r.get("claim_token"), a.token()) || terminal(r)) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        if (!instant(r.get("deadline_at")).isAfter(now())) {
            throw new SampleFailure(409, "ITS_EXPIRED");
        }
        if (jdbc.queryForList(
                "SELECT mapping_id FROM " + SLOTS + " WHERE mapping_id=? AND actor_id=? AND operation_id=? FOR UPDATE",
                c.id("mappingId"), a.actor(), a.op()).size() != 1) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        jdbc.queryForObject("SELECT duricare_iotlab_sample.check_fence(?,?)", Object.class, a.actor(), a.op());
        return r;
    }
    public void start(Admission a) {
        tx(false, () -> {
            var r = fence(a);
            if (!"ADMITTED".equals(r.get("state"))) {
                throw SampleFailure.conflict("ITS_MAPPING_BUSY");
            }
            jdbc.update("UPDATE " + OPS + " SET state='RUNNING' WHERE actor_id=? AND operation_id=?", a.actor(),
                    a.op());
            return null;
        });
    }
    public Duration reserve(Admission a) {
        long started = System.nanoTime();
        Duration remaining = tx(false, () -> {
            var r = fence(a);
            if (!"RUNNING".equals(r.get("state"))) {
                throw SampleFailure.conflict("ITS_MAPPING_BUSY");
            }
            if (((Number) r.get("reserved_http")).intValue() >= 4) {
                throw new SampleFailure(409, "ITS_HTTP_LIMIT");
            }
            jdbc.update("UPDATE " + OPS + " SET reserved_http=reserved_http+1 WHERE actor_id=? AND operation_id=?",
                    a.actor(), a.op());
            Duration d = Duration.between(now(), instant(r.get("deadline_at")));
            return d.compareTo(Duration.ofSeconds(15)) > 0 ? Duration.ofSeconds(15) : d;
        });
        return remaining.minusNanos(System.nanoTime() - started);
    }
    public void page(Admission a, long count, int rows) {
        tx(false, () -> {
            fence(a);
            jdbc.update(
                    "UPDATE " + OPS
                            + " SET provider_count=?,truncated=?,received_rows=? WHERE actor_id=? AND operation_id=?",
                    count, count > 10, rows, a.actor(), a.op());
            return null;
        });
    }
    public void item(Admission a, String id, String outcome, Long reading, Instant at, String unit, String hash) {
        if (!Set.of("INSERTED", "DUPLICATE", "SKIPPED_UNIT", "SKIPPED_MALFORMED", "SKIPPED_UNMAPPED",
                "LEGACY_COLLISION", "CONTENT_CONFLICT", "REJECTED_WINDOW", "ERROR").contains(outcome)) {
            throw SampleFailure.invalid();
        }
        var existing = jdbc.queryForList("SELECT content_sha256 FROM " + ITEMS
                + " WHERE actor_id=? AND operation_id=? AND provider_external_id=?", a.actor(), a.op(), id);
        if (!existing.isEmpty()) {
            if (!Arrays.equals((byte[]) existing.get(0).get("content_sha256"), HexFormat.of().parseHex(hash))) {
                throw new SampleFailure(409, "ITS_CONTENT_CONFLICT");
            }
            return;
        }
        jdbc.update("INSERT INTO " + ITEMS
                + "(actor_id,operation_id,provider_external_id,outcome,reading_id,record_at,observed_unit,content_sha256) VALUES(?,?,?,?,?,?,?,?)",
                a.actor(), a.op(), id, outcome, reading, at == null ? null : Timestamp.from(at), unit,
                HexFormat.of().parseHex(hash));
        String counter = switch (outcome) {
            case "INSERTED" -> "inserted";
            case "DUPLICATE" -> "duplicate";
            case "LEGACY_COLLISION" -> "collision";
            case "ERROR", "CONTENT_CONFLICT" -> "errors";
            default -> "skipped";
        };
        jdbc.update("UPDATE " + OPS + " SET " + counter + "=" + counter + "+1 WHERE actor_id=? AND operation_id=?",
                a.actor(), a.op());
    }
    public void finish(Admission a, String failure) {
        tx(false, () -> {
            actor();
            var r = row(a.actor(), a.op(), true);
            if (r == null || terminal(r) || !Objects.equals(r.get("claim_token"), a.token())) {
                return null;
            }
            boolean expired = !instant(r.get("deadline_at")).isAfter(now());
            int inserted = ((Number) r.get("inserted")).intValue(), dup = ((Number) r.get("duplicate")).intValue(),
                    collision = ((Number) r.get("collision")).intValue(),
                    errors = ((Number) r.get("errors")).intValue(), skips = ((Number) r.get("skipped")).intValue(),
                    n = ((Number) r.get("received_rows")).intValue();
            String outcome;
            if (expired) {
                outcome = "EXPIRED";
            } else if (failure != null) {
                outcome = inserted + dup > 0
                        ? "PARTIAL"
                        : Set.of("ITS_TARGET_CHANGED", "ITS_RUNTIME_NOT_READY").contains(failure)
                                ? "ABORTED"
                                : "FAILED";
            } else if (collision > 0) {
                outcome = inserted + dup > 0 ? "PARTIAL" : "LEGACY_COLLISION";
            } else if (errors + skips > 0) {
                outcome = inserted + dup > 0 ? "PARTIAL" : "FAILED";
            } else if (Boolean.TRUE.equals(r.get("truncated"))) {
                outcome = "LIMIT_REACHED";
            } else {
                outcome = n == 0 ? "EMPTY" : inserted == 0 ? "NO_NEW_ROWS" : "COMPLETED_SAMPLE";
            }
            String safe = expired
                    ? "ITS_EXPIRED"
                    : failure != null
                            ? failure
                            : collision > 0 ? "ITS_LEGACY_COLLISION" : errors > 0 ? "ITS_CONTENT_CONFLICT" : null;
            jdbc.update("UPDATE " + OPS
                    + " SET state=?,outcome=?,completed_at=clock_timestamp(),safe_error_code=? WHERE actor_id=? AND operation_id=?",
                    expired ? "EXPIRED" : "TERMINAL", outcome, safe, a.actor(), a.op());
            return null;
        });
    }
    public Map<String, Object> read(UUID op, boolean replayed) {
        return tx(true, () -> {
            long a = actor();
            var r = row(a, op, false);
            if (r == null) {
                throw new SampleFailure(404, "ITS_OPERATION_NOT_FOUND");
            }
            ready();
            return response(r, replayed);
        });
    }
    Map<String, Object> response(Map<String, Object> r, boolean replayed) {
        var out = new LinkedHashMap<String, Object>();
        boolean expired = !terminal(r) && !instant(r.get("deadline_at")).isAfter(now());
        out.put("operationId", r.get("operation_id").toString());
        out.put("replayed", replayed);
        out.put("resultSemantics", "HISTORICAL_SAMPLE");
        out.put("state", expired ? "EXPIRED" : r.get("state"));
        out.put("outcome", expired ? "EXPIRED" : r.get("outcome"));
        for (String k : List.of("created_at", "deadline_at", "completed_at")) {
            out.put(switch (k) {
                case "created_at" -> "createdAt";
                case "deadline_at" -> "deadlineAt";
                default -> "completedAt";
            }, r.get(k) == null ? null : instant(r.get(k)).toString());
        }
        out.put("target", object(r.get("target_snapshot")));
        out.put("window", Map.of("from", object(r.get("canonical_body")).get("from"), "to",
                object(r.get("canonical_body")).get("to")));
        out.put("providerCount", r.get("provider_count"));
        out.put("truncated", r.get("truncated"));
        out.put("httpReservations", r.get("reserved_http"));
        out.put("statistics",
                Map.of("candidate", r.get("received_rows"), "inserted", r.get("inserted"), "duplicate",
                        r.get("duplicate"), "skipped", r.get("skipped"), "collision", r.get("collision"), "error",
                        r.get("errors")));
        out.put("items", jdbc.query("SELECT provider_external_id,outcome,reading_id,record_at,observed_unit FROM "
                + ITEMS + " WHERE actor_id=? AND operation_id=? ORDER BY provider_external_id", (rs, i) -> {
                    var m = new LinkedHashMap<String, Object>();
                    m.put("externalId", rs.getString(1));
                    m.put("outcome", rs.getString(2));
                    m.put("readingId", rs.getObject(3) == null ? null : rs.getString(3));
                    m.put("recordAt", rs.getObject(4) == null ? null : rs.getTimestamp(4).toInstant().toString());
                    m.put("observedUnit", rs.getString(5));
                    return m;
                }, r.get("actor_id"), r.get("operation_id")));
        out.put("safeErrorCode", expired ? "ITS_EXPIRED" : r.get("safe_error_code"));
        out.put("pollingUnchanged", true);
        out.put("checkpointUnchanged", true);
        return out;
    }
}
