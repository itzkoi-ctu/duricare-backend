package ctu.project.duricare.care.planning.repository;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.service.CareCommandCodec;

/** SQL and immutable row snapshots only; callers own transactions and authorization. */
public final class CarePlanRepository {
    private final JdbcTemplate jdbc;
    private final String schema;

    public CarePlanRepository(JdbcTemplate jdbc, String schema) {
        if (schema == null || !schema.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("Invalid care schema");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public String table(String name) {
        if (!name.matches("[a-z_]+")) {
            throw new IllegalArgumentException("Invalid care table");
        }
        return "\"" + schema + "\".\"" + name + "\"";
    }

    public String schema() {
        return schema;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public boolean installed() {
        return Boolean.TRUE
                .equals(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, table("ccp_cycle")));
    }

    public void requireSchema() {
        for (String name : List.of("ccp_profile_revision", "ccp_rule_revision", "ccp_cycle", "ccp_plan",
                "ccp_plan_revision", "ccp_task", "ccp_execution", "ccp_operation", "ccp_audit",
                "ccp_reminder_subscription", "ccp_reminder_outbox")) {
            if (!Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT to_regclass(?) IS NOT NULL " + "AND has_table_privilege(current_user,?,'SELECT')",
                    Boolean.class, table(name), table(name)))) {
                throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
            }
        }
        for (String trigger : List.of("ccp_profile_immutable", "ccp_revision_immutable", "ccp_execution_immutable",
                "ccp_operation_immutable", "ccp_audit_immutable", "ccp_cycle_version", "ccp_plan_version",
                "ccp_task_version", "ccp_subscription_version", "ccp_cycle_scope", "ccp_legacy_care",
                "ccp_zone_history", "ccp_tree_context", "ccp_execution_scope", "ccp_execution_log_match",
                "ccp_revision_scope", "ccp_rule_immutable")) {
            if (!Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM pg_trigger t "
                            + "JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace "
                            + "WHERE n.nspname=? AND t.tgname=? AND t.tgenabled='O' AND NOT t.tgisinternal)",
                    Boolean.class, schema, trigger))) {
                throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
            }
        }
        CarePlanCatalog.verify(this);
    }

    public Map<String, Object> actor(String email, boolean lock) {
        return one("SELECT id,role,farm_id,owner_auth_version,enabled FROM " + table("app_user") + " WHERE email=?"
                + (lock ? " FOR UPDATE" : ""), email).orElseThrow(() -> new CarePlanFailure(403, "forbidden"));
    }

    public Map<String, Object> zone(long id, boolean lock) {
        return one("SELECT id,farm_id,code FROM " + table("zone") + " WHERE id=?" + (lock ? " FOR NO KEY UPDATE" : ""),
                id).orElseThrow(() -> new CarePlanFailure(404, "not_found"));
    }

    public Optional<Map<String, Object>> profile(long zone) {
        return one("SELECT * FROM " + table("ccp_profile_revision") + " WHERE zone_id=? ORDER BY revision DESC LIMIT 1",
                zone);
    }

    public Map<String, Object> profile(UUID id, long zone) {
        return one("SELECT * FROM " + table("ccp_profile_revision") + " WHERE id=? AND zone_id=?", id, zone)
                .orElseThrow(() -> new CarePlanFailure(404, "not_found"));
    }

    public Optional<Map<String, Object>> cycle(long zone, boolean lock) {
        return one("SELECT * FROM " + table("ccp_cycle") + " WHERE zone_id=? AND state<>'CLOSED'"
                + (lock ? " FOR UPDATE" : ""), zone);
    }

    public Map<String, Object> plan(UUID id, long zone, boolean lock) {
        return one("SELECT * FROM " + table("ccp_plan") + " WHERE id=? AND zone_id=?" + (lock ? " FOR UPDATE" : ""), id,
                zone).orElseThrow(() -> new CarePlanFailure(404, "not_found"));
    }

    public Optional<Map<String, Object>> optionalPlan(UUID id, long zone) {
        return one("SELECT * FROM " + table("ccp_plan") + " WHERE id=? AND zone_id=?", id, zone);
    }

    public Map<String, Object> task(UUID id, long zone, boolean lock) {
        return one("SELECT * FROM " + table("ccp_task") + " WHERE id=? AND zone_id=?" + (lock ? " FOR UPDATE" : ""), id,
                zone).orElseThrow(() -> new CarePlanFailure(404, "not_found"));
    }

    public Map<String, Object> revision(UUID id) {
        return one("SELECT * FROM " + table("ccp_plan_revision") + " WHERE id=?", id)
                .orElseThrow(() -> new CarePlanFailure(404, "not_found"));
    }

    public Optional<Map<String, Object>> one(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        if (rows.size() > 1) {
            throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
        }
        return rows.stream().findFirst();
    }

    public List<Map<String, Object>> reserved(UUID cycle) {
        var rows = jdbc.queryForList(
                "SELECT * FROM " + table("ccp_task") + " WHERE cycle_id=? AND state='SCHEDULED' ORDER BY id LIMIT 1001",
                cycle);
        if (rows.size() > 1000) {
            throw new CarePlanFailure(409, "CCP_HISTORY_UNRECONCILED");
        }
        return rows;
    }

    public List<Map<String, Object>> effectiveExecutions(UUID cycle) {
        var rows = jdbc.queryForList(
                "SELECT e.* FROM " + table("ccp_execution") + " e JOIN " + table("ccp_task")
                        + " t ON t.id=e.task_id WHERE t.cycle_id=? AND NOT EXISTS(SELECT 1 FROM "
                        + table("ccp_execution") + " x WHERE x.corrects_execution_id=e.id) ORDER BY e.id LIMIT 1001",
                cycle);
        if (rows.size() > 1000) {
            throw new CarePlanFailure(409, "CCP_HISTORY_UNRECONCILED");
        }
        return rows;
    }

    public Optional<JsonNode> receipt(long actor, UUID operation, long farm, long zone, String hash) {
        return one("SELECT * FROM " + table("ccp_operation") + " WHERE actor_id=? AND operation_id=?", actor, operation)
                .map(row -> {
                    if (number(row, "farm_id") != farm || number(row, "zone_id") != zone
                            || hash != null && !hash.equals(row.get("request_hash"))) {
                        throw CarePlanFailure.conflict("CCP_OPERATION_REUSE");
                    }
                    return json(row, "exact_result");
                });
    }

    public void record(long actor, CareCommand command, JsonNode result, Instant now) {
        String encoded = CareCommandCodec.JSON.writeValueAsString(result);
        if (encoded.getBytes(StandardCharsets.UTF_8).length > 524288) {
            throw CarePlanFailure.invalid("resultSize");
        }
        jdbc.update("INSERT INTO " + table("ccp_operation")
                + "(actor_id,operation_id,farm_id,zone_id,kind,request_hash,canonical_command,exact_result,applied_at) "
                + "VALUES(?,?,?,?,?,?,?,?::jsonb,?)", actor, command.operationId(), command.farmId(), command.zoneId(),
                command.kind(), command.requestHash(), command.canonical().getBytes(StandardCharsets.UTF_8), encoded,
                Timestamp.from(now));
        jdbc.update(
                "INSERT INTO " + table("ccp_audit")
                        + "(id,actor_id,operation_id,zone_id,snapshot,occurred_at) VALUES(?,?,?,?,?::jsonb,?)",
                UUID.randomUUID(), actor, command.operationId(), command.zoneId(), encoded, Timestamp.from(now));
    }

    public static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    public static UUID uuid(Map<String, Object> row, String key) {
        return (UUID) row.get(key);
    }

    public static JsonNode json(Map<String, Object> row, String key) {
        return CareCommandCodec.JSON.readTree(row.get(key).toString());
    }

    public static void expected(Map<String, Object> row, long value) {
        if (number(row, "version") != value) {
            throw CarePlanFailure.conflict("CCP_STALE_VERSION");
        }
    }

    public static void state(Map<String, Object> row, String value) {
        if (!value.equals(row.get("state"))) {
            throw CarePlanFailure.conflict("CCP_PLAN_STATE");
        }
    }

    public void insert(String name, Map<String, Object> values) {
        requireMutableTable(name);
        var columns = new ArrayList<String>();
        var placeholders = new ArrayList<String>();
        var parameters = new ArrayList<Object>();
        for (var value : values.entrySet()) {
            if (!value.getKey().matches("[a-z_]+")) {
                throw new IllegalArgumentException("Invalid column");
            }
            columns.add(value.getKey());
            placeholders.add(value.getValue() instanceof JsonNode ? "?::jsonb" : "?");
            parameters.add(parameter(value.getValue()));
        }
        jdbc.update("INSERT INTO " + table(name) + "(" + String.join(",", columns) + ") VALUES("
                + String.join(",", placeholders) + ")", parameters.toArray());
    }

    public void update(String name, UUID id, Map<String, Object> values) {
        requireMutableTable(name);
        var assignments = new ArrayList<String>();
        var parameters = new ArrayList<Object>();
        for (var value : values.entrySet()) {
            if (!value.getKey().matches("[a-z_]+")) {
                throw new IllegalArgumentException("Invalid column");
            }
            assignments.add(value.getKey() + (value.getValue() instanceof JsonNode ? "=?::jsonb" : "=?"));
            parameters.add(parameter(value.getValue()));
        }
        parameters.add(id);
        if (jdbc.update("UPDATE " + table(name) + " SET " + String.join(",", assignments) + " WHERE id=?",
                parameters.toArray()) != 1) {
            throw new CarePlanFailure(409, "CCP_STALE_CONTEXT");
        }
    }

    private static Object parameter(Object value) {
        if (value instanceof JsonNode json) {
            return CareCommandCodec.JSON.writeValueAsString(json);
        }
        if (value instanceof Instant instant) {
            return Timestamp.from(instant);
        }
        return value;
    }

    private static void requireMutableTable(String name) {
        if (!Set.of("ccp_profile_revision", "ccp_cycle", "ccp_plan", "ccp_plan_revision", "ccp_task", "ccp_execution",
                "ccp_reminder_subscription", "ccp_reminder_outbox").contains(name)) {
            throw new IllegalArgumentException("Unsupported care table");
        }
    }

    public Map<String, Object> rule(UUID id) {
        return one("SELECT * FROM " + table("ccp_rule_revision") + " WHERE id=?", id)
                .orElseThrow(() -> new CarePlanFailure(422, "CCP_NEEDS_AGRONOMIC_REVIEW"));
    }

    public List<Map<String, Object>> rules(UUID after, int limit) {
        return jdbc.queryForList("SELECT * FROM " + table("ccp_rule_revision")
                + " WHERE review_state='APPROVED' AND id>? ORDER BY id LIMIT ?", after, limit + 1);
    }

    public List<Map<String, Object>> tasks(UUID plan) {
        var result = jdbc.queryForList("SELECT * FROM " + table("ccp_task") + " WHERE plan_id=? ORDER BY id LIMIT 101",
                plan);
        if (result.size() > 100) {
            throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
        }
        return result;
    }

    public Map<String, Object> execution(UUID id, long zone) {
        return one("SELECT e.* FROM " + table("ccp_execution") + " e JOIN " + table("ccp_task")
                + " t ON t.id=e.task_id WHERE e.id=? AND t.zone_id=?", id, zone)
                .orElseThrow(() -> new CarePlanFailure(404, "not_found"));
    }

    public boolean hasCorrection(UUID execution) {
        return one("SELECT id FROM " + table("ccp_execution") + " WHERE corrects_execution_id=?", execution)
                .isPresent();
    }

    public long nextCareLogId() {
        return jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence(?, 'id'))", Long.class, table("care_log"));
    }

    public void insertManagedCareLog(long id, long zone, String action, String note, String actor, Instant performed) {
        jdbc.update(
                "INSERT INTO " + table("care_log")
                        + "(id,zone_id,action_type,note,perform_by,performed_at) VALUES(?,?,?,?,?,?)",
                id, zone, action, note, actor, Timestamp.from(performed));
    }

    public List<Map<String, Object>> page(String kind, long farm, long zone, UUID after, LocalDate from, LocalDate to,
            int limit) {
        String name = kind.equals("plans") ? "ccp_plan" : "ccp_task";
        if (!Set.of("plans", "tasks").contains(kind)) {
            throw new IllegalArgumentException("Unsupported page");
        }
        return kind.equals("plans")
                ? jdbc.queryForList(
                        "SELECT * FROM " + table(name) + " WHERE farm_id=? AND zone_id=? AND id>? ORDER BY id LIMIT ?",
                        farm, zone, after, limit + 1)
                : jdbc.queryForList("SELECT * FROM " + table(name)
                        + " WHERE farm_id=? AND zone_id=? AND id>? AND scheduled_date BETWEEN ? AND ? "
                        + "ORDER BY id LIMIT ?", farm, zone, after, from, to, limit + 1);
    }

    public Optional<Map<String, Object>> subscription(long actor, long zone) {
        return one("SELECT * FROM " + table("ccp_reminder_subscription") + " WHERE actor_id=? AND zone_id=?", actor,
                zone);
    }

    public void subscription(long actor, long zone, boolean enabled, long version) {
        jdbc.update(
                "INSERT INTO " + table("ccp_reminder_subscription")
                        + "(actor_id,zone_id,enabled,version) VALUES(?,?,?,?) ON CONFLICT(actor_id,zone_id) "
                        + "DO UPDATE SET enabled=EXCLUDED.enabled,version=EXCLUDED.version",
                actor, zone, enabled, version);
    }

    public List<Map<String, Object>> trees(long zone) {
        return jdbc.queryForList("SELECT id,variety,planting_date,growth_stage FROM " + table("tree")
                + " WHERE zone_id=? ORDER BY id LIMIT 101", zone);
    }

    public long historyCount(long zone, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table("care_log")
                + " WHERE zone_id=? AND (performed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date>=? "
                + "AND (performed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date<?", Long.class, zone, from, to);
    }

    public void beginCommand(long actor, CareCommand command) {
        jdbc.queryForObject("SELECT set_config('duricare.ccp_actor',?,true)", String.class, Long.toString(actor));
        jdbc.queryForObject("SELECT set_config('duricare.ccp_operation',?,true)", String.class,
                command.operationId().toString());
    }

}
