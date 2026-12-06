package ctu.project.duricare.notification.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.notification.dto.NotificationModels.Actor;
import ctu.project.duricare.notification.dto.NotificationModels.Binding;
import ctu.project.duricare.notification.dto.NotificationModels.Intent;
import ctu.project.duricare.notification.dto.NotificationModels.Subscription;
import ctu.project.duricare.notification.exception.NotificationFailure;

/** Explicitly qualified SQL; no notification table is a Hibernate auto-DDL entity. */
public class NotificationRepository {
    private final JdbcTemplate jdbc;
    private final String schema;

    public NotificationRepository(JdbcTemplate jdbc, String schema) {
        if (schema == null || !schema.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("Invalid notification schema");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public String table(String name) {
        return "\"" + schema + "\"." + name;
    }
    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public void requireSchema() {
        List<String> tables = List.of("notification_telegram_binding", "notification_telegram_link_intent",
                "notification_zone_subscription", "notification_telegram_update", "notification_delivery");
        for (String table : tables) {
            if (!Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM information_schema.tables " + "WHERE table_schema=? AND table_name=?)",
                    Boolean.class, schema, table))) {
                throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
            }
        }
        requireColumnsAndGrants();
        // Required uniqueness/indexes are part of readiness, not inferred from row count.
        for (String index : List.of("nf_binding_chat", "nf_binding_telegram", "nf_one_pending_intent",
                "nf_subscription_zone", "nf_delivery_pending", "nf_delivery_user")) {
            if (!Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM pg_indexes " + "WHERE schemaname=? AND indexname=?)", Boolean.class,
                    schema, index))) {
                throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
            }
        }
    }

    private void requireColumnsAndGrants() {
        Map<String, String> columns = jdbc.query(
                "SELECT table_name,column_name,udt_name FROM "
                        + "information_schema.columns WHERE table_schema=? AND table_name LIKE 'notification_%'",
                rows -> {
                    Map<String, String> found = new HashMap<>();
                    while (rows.next()) {
                        found.put(rows.getString(1) + "." + rows.getString(2), rows.getString(3));
                    }
                    return found;
                }, schema);
        Map<String, String> required = Map.of("notification_telegram_binding",
                "app_user_id:int8,telegram_user_id:int8,private_chat_id:int8,"
                        + "status:varchar,generation:int8,owner_auth_epoch:int8,linked_at:timestamptz,updated_at:timestamptz",
                "notification_telegram_link_intent",
                "id:uuid,app_user_id:int8,token_hash:bytea,status:varchar,"
                        + "expected_binding_generation:int8,issuer_owner_epoch:int8,version:int8,expires_at:timestamptz,"
                        + "created_at:timestamptz,candidate_telegram_id:int8,candidate_chat_id:int8,candidate_label:varchar",
                "notification_zone_subscription",
                "app_user_id:int8,zone_id:int8,hard_enabled:bool,agentic_enabled:bool,"
                        + "hard_since:timestamptz,agentic_since:timestamptz,version:int8,updated_at:timestamptz",
                "notification_telegram_update",
                "bot_alias:varchar,update_id:int8,body_hash:bytea," + "processed_at:timestamptz,outcome_code:varchar",
                "notification_delivery",
                "id:uuid,alert_id:int8,zone_id:int8,source_farm_id:int8,destination_key:varchar,"
                        + "recipient_user_id:int8,binding_generation:int8,kind:varchar,created_at:timestamptz,"
                        + "not_before:timestamptz,expires_at:timestamptz,state:varchar,attempts:int4,fence:int8,"
                        + "lease_until:timestamptz,telegram_message_id:int8,safe_error_code:varchar");
        for (var entry : required.entrySet()) {
            for (String spec : entry.getValue().split(",")) {
                String[] parts = spec.split(":");
                if (!parts[1].equals(columns.get(entry.getKey() + "." + parts[0]))) {
                    throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
                }
            }
            String name = table(entry.getKey());
            if (!Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT has_schema_privilege(current_user,?,'USAGE') "
                            + "AND has_table_privilege(current_user,?,'SELECT') "
                            + "AND has_table_privilege(current_user,?,'INSERT') "
                            + "AND has_table_privilege(current_user,?,'UPDATE')",
                    Boolean.class, schema, name, name, name))) {
                throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
            }
        }
    }

    private Actor actor(ResultSet row, int number) throws SQLException {
        return new Actor(row.getLong("id"), row.getString("role"), nullableLong(row, "farm_id"),
                row.getLong("owner_auth_version"), row.getBoolean("enabled"));
    }

    public Actor actorByEmail(String email, boolean lock) {
        return jdbc
                .query("SELECT id,role,farm_id,owner_auth_version,enabled FROM " + table("app_user") + " WHERE email=?"
                        + (lock ? " FOR UPDATE" : ""), this::actor, email)
                .stream().findFirst().orElseThrow(ForbiddenException::new);
    }

    public Actor actor(long id, boolean lock) {
        return jdbc
                .query("SELECT id,role,farm_id,owner_auth_version,enabled FROM " + table("app_user") + " WHERE id=?"
                        + (lock ? " FOR UPDATE" : ""), this::actor, id)
                .stream().findFirst().orElseThrow(ForbiddenException::new);
    }

    public long zoneFarm(long zoneId, Actor actor) {
        return jdbc
                .query("SELECT farm_id FROM " + table("zone") + " WHERE id=? " + "AND (?='ADMIN' OR farm_id=?)",
                        (row, n) -> row.getLong(1), zoneId, actor.role(), actor.farmId())
                .stream().findFirst().orElseThrow(ForbiddenException::new);
    }

    public List<Subscription> zones(Actor actor, Long farm, long after, int limit, boolean selectedOnly) {
        return jdbc.query("SELECT z.id,z.code,z.farm_id,COALESCE(s.hard_enabled,false) h,"
                + "COALESCE(s.agentic_enabled,false) a,COALESCE(s.version,0) v FROM " + table("zone") + " z LEFT JOIN "
                + table("notification_zone_subscription") + " s ON s.zone_id=z.id AND s.app_user_id=? "
                + "WHERE z.id>? AND (?='ADMIN' OR z.farm_id=?) AND (?::bigint IS NULL OR z.farm_id=?) "
                + (selectedOnly ? "AND s.app_user_id IS NOT NULL " : "") + "ORDER BY z.id LIMIT ?",
                (r, n) -> new Subscription(r.getLong("id"), r.getString("code"), r.getLong("farm_id"),
                        r.getBoolean("h"), r.getBoolean("a"), r.getLong("v")),
                actor.id(), after, actor.role(), actor.farmId(), farm, farm, limit);
    }

    public boolean pending(long actor, Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM " + table("notification_telegram_link_intent")
                        + " WHERE app_user_id=? AND status IN ('ISSUED','CANDIDATE') AND expires_at>?)",
                Boolean.class, actor, Timestamp.from(now)));
    }

    public Binding binding(Actor actor, boolean create, boolean lock, Instant now) {
        if (create) {
            jdbc.update("INSERT INTO " + table("notification_telegram_binding")
                    + "(app_user_id,status,generation,owner_auth_epoch,updated_at) VALUES(?,'UNLINKED',0,?,?) "
                    + "ON CONFLICT(app_user_id) DO NOTHING", actor.id(), actor.epoch(), Timestamp.from(now));
        }
        return jdbc
                .query("SELECT * FROM " + table("notification_telegram_binding") + " WHERE app_user_id=?"
                        + (lock ? " FOR UPDATE" : ""),
                        (r, n) -> new Binding(r.getLong("app_user_id"), nullableLong(r, "telegram_user_id"),
                                nullableLong(r, "private_chat_id"), r.getString("status"), r.getLong("generation"),
                                r.getLong("owner_auth_epoch")),
                        actor.id())
                .stream().findFirst().orElse(new Binding(actor.id(), null, null, "UNLINKED", 0, actor.epoch()));
    }

    public Optional<Long> actorByChat(long chatId) {
        return jdbc
                .query("SELECT app_user_id FROM " + table("notification_telegram_binding")
                        + " WHERE private_chat_id=? AND status='ACTIVE'", (r, n) -> r.getLong(1), chatId)
                .stream().findFirst();
    }

    public void revokeIntents(long actor, Instant now) {
        jdbc.update("UPDATE " + table("notification_telegram_link_intent")
                + " SET status='REVOKED',version=version+1 WHERE app_user_id=? AND status IN ('ISSUED','CANDIDATE')",
                actor);
    }

    public void insertIntent(UUID id, Actor actor, Binding binding, byte[] hash, Instant now) {
        jdbc.update(
                "INSERT INTO " + table("notification_telegram_link_intent")
                        + "(id,app_user_id,token_hash,status,expected_binding_generation,issuer_owner_epoch,version,"
                        + "expires_at,created_at) VALUES(?,?,?,'ISSUED',?,?,0,?,?)",
                id, actor.id(), hash, binding.generation(), actor.epoch(), Timestamp.from(now.plusSeconds(600)),
                Timestamp.from(now));
    }

    private Intent intent(ResultSet r, int number) throws SQLException {
        return new Intent(r.getObject("id", UUID.class), r.getLong("app_user_id"), r.getString("status"),
                r.getLong("version"), r.getLong("expected_binding_generation"), r.getLong("issuer_owner_epoch"),
                r.getTimestamp("expires_at").toInstant(), nullableLong(r, "candidate_telegram_id"),
                nullableLong(r, "candidate_chat_id"), r.getString("candidate_label"));
    }

    public Intent intent(UUID id, long actor, boolean lock) {
        return jdbc
                .query("SELECT * FROM " + table("notification_telegram_link_intent") + " WHERE id=? AND app_user_id=?"
                        + (lock ? " FOR UPDATE" : ""), this::intent, id, actor)
                .stream().findFirst().orElseThrow(() -> new NotificationFailure(404, "NF_NOT_FOUND"));
    }

    public Optional<Intent> intentByHash(byte[] hash) {
        return jdbc.query("SELECT * FROM " + table("notification_telegram_link_intent") + " WHERE token_hash=?",
                this::intent, hash).stream().findFirst();
    }

    public void candidate(UUID id, long telegramId, Instant now) {
        String label = "Telegram · …"
                + String.valueOf(telegramId).substring(Math.max(0, String.valueOf(telegramId).length() - 4));
        jdbc.update(
                "UPDATE " + table("notification_telegram_link_intent")
                        + " SET status='CANDIDATE',version=version+1,candidate_telegram_id=?,candidate_chat_id=?,"
                        + "candidate_label=? WHERE id=? AND status='ISSUED' AND expires_at>?",
                telegramId, telegramId, label, id, Timestamp.from(now));
    }

    public void activate(Actor actor, Intent intent, Binding binding, Instant now) {
        jdbc.update(
                "UPDATE " + table("notification_telegram_binding")
                        + " SET telegram_user_id=?,private_chat_id=?,status='ACTIVE',generation=generation+1,"
                        + "owner_auth_epoch=?,linked_at=?,updated_at=? WHERE app_user_id=? AND generation=?",
                intent.telegramId(), intent.chatId(), actor.epoch(), Timestamp.from(now), Timestamp.from(now),
                actor.id(), binding.generation());
        jdbc.update("UPDATE " + table("notification_telegram_link_intent")
                + " SET status='CONFIRMED',version=version+1 WHERE id=?", intent.id());
    }

    public void disconnect(long actor, Instant now) {
        jdbc.update("UPDATE " + table("notification_telegram_binding")
                + " SET telegram_user_id=NULL,private_chat_id=NULL,status='UNLINKED',generation=generation+1,"
                + "updated_at=? WHERE app_user_id=? AND status<>'UNLINKED'", Timestamp.from(now), actor);
        revokeIntents(actor, now);
        jdbc.update(
                "UPDATE " + table("notification_zone_subscription")
                        + " SET hard_enabled=false,agentic_enabled=false,hard_since=NULL,agentic_since=NULL,"
                        + "version=version+1,updated_at=? WHERE app_user_id=? AND (hard_enabled OR agentic_enabled)",
                Timestamp.from(now), actor);
    }

    public Subscription subscription(Actor actor, long zoneId) {
        zoneFarm(zoneId, actor);
        return jdbc.query(
                "SELECT z.id,z.code,z.farm_id,COALESCE(s.hard_enabled,false) h,"
                        + "COALESCE(s.agentic_enabled,false) a,COALESCE(s.version,0) v FROM " + table("zone")
                        + " z LEFT JOIN " + table("notification_zone_subscription")
                        + " s ON s.zone_id=z.id AND s.app_user_id=? WHERE z.id=? AND (?='ADMIN' OR z.farm_id=?)",
                (r, n) -> new Subscription(r.getLong("id"), r.getString("code"), r.getLong("farm_id"),
                        r.getBoolean("h"), r.getBoolean("a"), r.getLong("v")),
                actor.id(), zoneId, actor.role(), actor.farmId()).stream().findFirst()
                .orElseThrow(ForbiddenException::new);
    }

    public void subscribe(Actor actor, long zone, long expected, boolean hard, boolean agentic, Instant now) {
        Subscription current = subscription(actor, zone);
        if (current.version() != expected) {
            throw NotificationFailure.conflict();
        }
        if (expected == 0) {
            jdbc.update("INSERT INTO " + table("notification_zone_subscription")
                    + "(app_user_id,zone_id,hard_enabled,agentic_enabled,hard_since,agentic_since,version,updated_at) "
                    + "VALUES(?,?,?,?,?,?,1,?)", actor.id(), zone, hard, agentic, hard ? Timestamp.from(now) : null,
                    agentic ? Timestamp.from(now) : null, Timestamp.from(now));
        } else {
            int count = jdbc.update(
                    "UPDATE " + table("notification_zone_subscription")
                            + " SET hard_since=CASE WHEN ? THEN COALESCE(hard_since,?) ELSE NULL END,"
                            + "agentic_since=CASE WHEN ? THEN COALESCE(agentic_since,?) ELSE NULL END,"
                            + "hard_enabled=?,agentic_enabled=?,version=version+1,updated_at=? "
                            + "WHERE app_user_id=? AND zone_id=? AND version=?",
                    hard, Timestamp.from(now), agentic, Timestamp.from(now), hard, agentic, Timestamp.from(now),
                    actor.id(), zone, expected);
            if (count != 1) {
                throw NotificationFailure.conflict();
            }
        }
    }

    /** Null means reserved now; existing hash is returned for duplicate or conflict discrimination. */
    public byte[] reserveUpdate(long id, byte[] hash, Instant now) {
        int count = jdbc.update("INSERT INTO " + table("notification_telegram_update")
                + "(bot_alias,update_id,body_hash,processed_at,outcome_code) VALUES('primary',?,?,?,'PROCESSED') "
                + "ON CONFLICT(bot_alias,update_id) DO NOTHING", id, hash, Timestamp.from(now));
        return count == 1
                ? null
                : jdbc.queryForObject("SELECT body_hash FROM " + table("notification_telegram_update")
                        + " WHERE bot_alias='primary' AND update_id=?", byte[].class, id);
    }

    private static Long nullableLong(ResultSet row, String field) throws SQLException {
        Object value = row.getObject(field);
        return value == null ? null : ((Number) value).longValue();
    }
}
