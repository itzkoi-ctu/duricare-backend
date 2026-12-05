package ctu.project.duricare.knowledge.importing.repository;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess.Actor;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ConfirmReceipt;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.FileInfo;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.MetadataSuggestion;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.PreviewSession;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.SessionPage;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.SessionSummary;

/** JDBC-only expansion; caller owns the short transaction and actor locks. */
public final class ImportStore {
    public record Session(UUID id, long owner, String state, long version, Instant created, Instant expires,
            Instant purge, FileInfo file, PreviewSession preview, UUID requestId, String digest,
            ConfirmReceipt receipt) {
        public PreviewSession dto() {
            return new PreviewSession(id, version, state, created, expires, purge, file,
                    preview == null ? null : preview.extraction(),
                    preview == null ? null : preview.metadataSuggestion(),
                    preview == null ? List.of() : preview.proposals(),
                    preview == null ? null : preview.chunkingStatus(), receipt);
        }
    }
    final JdbcTemplate jdbc;
    private final String schema;
    public String schema() {
        return schema;
    }
    public void requireReady() {
        ImportCatalog.requireReady(Objects.requireNonNull(jdbc.getDataSource()), schema);
    }
    public ImportStore(JdbcTemplate jdbc, String schema) {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new ImportFailure(503, "import_schema_not_ready");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }
    String table(String name) {
        return schema + ".knowledge_import_" + name;
    }
    public ImportStore on(Connection c) {
        return new ImportStore(new JdbcTemplate(new SingleConnectionDataSource(c, true)), schema);
    }
    static <T> T decode(String value, Class<T> type) {
        return value == null ? null : ImportJson.read(value.getBytes(StandardCharsets.UTF_8), type);
    }
    private Session row(ResultSet r, int ignored) throws SQLException {
        return new Session(r.getObject("id", UUID.class), r.getLong("owner_user_id"), r.getString("state"),
                r.getLong("version"), r.getTimestamp("created_at").toInstant(),
                r.getTimestamp("expires_at").toInstant(), r.getTimestamp("purge_after").toInstant(),
                decode(r.getString("file_info"), FileInfo.class), decode(r.getString("preview"), PreviewSession.class),
                r.getObject("request_id", UUID.class), r.getString("request_sha256"),
                decode(r.getString("receipt"), ConfirmReceipt.class));
    }
    public Session owned(UUID id, long owner, boolean lock) {
        var rows = jdbc.query("SELECT * FROM " + table("session")
                + " WHERE id=? AND owner_user_id=? AND (state='READY' OR purge_after>clock_timestamp())"
                + (lock ? " FOR UPDATE" : ""), this::row, id, owner);
        if (rows.isEmpty()) {
            throw new ImportFailure(404, "import_not_found");
        }
        return rows.get(0);
    }
    public boolean expired(Session value) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT clock_timestamp()>=?::timestamptz", Boolean.class,
                Timestamp.from(value.expires())));
    }
    public void scrubExpired(long owner) {
        jdbc.update("UPDATE " + table("session")
                + " SET state='EXPIRED' WHERE owner_user_id=? AND state='READY' AND expires_at<=clock_timestamp()",
                owner);
    }
    public Session expireIfDue(Session value) {
        if (value.state().equals("READY") && expired(value)) {
            jdbc.update("UPDATE " + table("session") + " SET state='EXPIRED' WHERE id=?", value.id());
            return owned(value.id(), value.owner(), true);
        }
        return value;
    }
    public void purge(long owner) {
        jdbc.update("DELETE FROM " + table("session") + " WHERE id IN(SELECT id FROM " + table("session")
                + " WHERE owner_user_id=? AND state<>'READY' AND purge_after<=clock_timestamp() ORDER BY purge_after,id LIMIT 100 FOR UPDATE SKIP LOCKED)",
                owner);
    }
    public Session insert(Actor actor, FileInfo file, Extraction extraction, ImportChunking.Proposal proposal) {
        recheck(actor);
        scrubExpired(actor.id());
        purge(actor.id());
        if (jdbc.queryForObject("SELECT count(*) FROM " + table("session") + " WHERE owner_user_id=? AND state='READY'",
                Long.class, actor.id()) >= 3) {
            throw new ImportFailure(429, "too_many_previews");
        }
        UUID id = UUID.randomUUID();
        var preview = new PreviewSession(id, 0L, "READY", null, null, null, file, extraction,
                new MetadataSuggestion(null, null, "UNKNOWN"), proposal.chunks(), proposal.status(), null);
        jdbc.update("INSERT INTO " + table("session")
                + "(id,owner_user_id,state,version,created_at,expires_at,purge_after,file_info,preview) VALUES (?,?,'READY',0,transaction_timestamp(),transaction_timestamp()+interval '30 minutes',transaction_timestamp()+interval '30 minutes 30 days',?::jsonb,?::jsonb)",
                id, actor.id(), ImportJson.encode(file), ImportJson.encode(preview));
        return owned(id, actor.id(), false);
    }
    /** Same physical admission session; no pool/reconnect after extracting. */
    private void recheck(Actor actor) {
        var users = jdbc.queryForList(
                "SELECT email,role,enabled,farm_id FROM " + schema + ".app_user WHERE id=? FOR SHARE", actor.id());
        if (users.size() != 1) {
            throw new ForbiddenException();
        }
        var u = users.get(0);
        if (!Boolean.TRUE.equals(u.get("enabled")) || u.get("farm_id") != null || !actor.email().equals(u.get("email"))
                || !actor.role().name().equals(u.get("role"))) {
            throw new ForbiddenException();
        }
        if (actor.role() == Role.EXPERT) {
            var profiles = jdbc.queryForList(
                    "SELECT verification_status FROM " + schema + ".expert_profile WHERE user_id=? FOR UPDATE",
                    actor.id());
            if (profiles.size() != 1 || !"VERIFIED".equals(profiles.get(0).get("verification_status"))) {
                throw new ForbiddenException();
            }
        }
    }
    public SessionPage list(long owner, int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ImportFailure(400, "invalid_request");
        }
        scrubExpired(owner);
        purge(owner);
        String visible = " WHERE owner_user_id=? AND (state='READY' OR purge_after>clock_timestamp())";
        long count = jdbc.queryForObject("SELECT count(*) FROM " + table("session") + visible, Long.class, owner);
        var values = jdbc.query(
                "SELECT id,version,state,created_at,expires_at,purge_after,file_info FROM " + table("session") + visible
                        + " ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",
                (r, n) -> new SessionSummary(r.getObject("id", UUID.class), r.getLong("version"), r.getString("state"),
                        r.getTimestamp("created_at").toInstant(), r.getTimestamp("expires_at").toInstant(),
                        r.getTimestamp("purge_after").toInstant(), decode(r.getString("file_info"), FileInfo.class)),
                owner, size, (long) page * size);
        return new SessionPage(values, (long) page, (long) size, count, (count + size - 1) / size);
    }
    public boolean requestUsed(long owner, UUID key, UUID except) {
        jdbc.update("DELETE FROM " + table("session")
                + " WHERE owner_user_id=? AND request_id=? AND state<>'READY' AND purge_after<=clock_timestamp()",
                owner, key);
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT FROM " + table("session") + " WHERE owner_user_id=? AND request_id=? AND id<>?)",
                Boolean.class, owner, key, except));
    }
    public void cancel(UUID id) {
        jdbc.update("UPDATE " + table("session") + " SET state='CANCELLED' WHERE id=?", id);
    }
    public void consumed(Session s, String digest, ConfirmReceipt receipt) {
        jdbc.update("UPDATE " + table("session")
                + " SET state='CONSUMED',request_id=?,request_sha256=?,receipt=?::jsonb,source_id=?,revision_id=?,document_id=? WHERE id=?",
                receipt.requestId(), digest, ImportJson.encode(receipt), receipt.created().source().id(),
                receipt.created().revision().id(), receipt.documentId(), s.id());
    }
    public Instant now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", (r, n) -> r.getTimestamp(1).toInstant());
    }
    public void sweepExpired() {
        jdbc.update("UPDATE " + table("session") + " SET state='EXPIRED' WHERE id IN(SELECT id FROM " + table("session")
                + " WHERE state='READY' AND expires_at<=clock_timestamp() ORDER BY expires_at,id LIMIT 100 FOR UPDATE SKIP LOCKED)");
        jdbc.update("DELETE FROM " + table("session") + " WHERE id IN(SELECT id FROM " + table("session")
                + " WHERE state<>'READY' AND purge_after<=clock_timestamp() ORDER BY purge_after,id LIMIT 100 FOR UPDATE SKIP LOCKED)");
    }
}
