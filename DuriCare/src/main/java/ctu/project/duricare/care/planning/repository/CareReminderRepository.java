package ctu.project.duricare.care.planning.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Bounded keyset admission and fenced outbox, no Telegram HTTP. */
public final class CareReminderRepository {
    private final CarePlanRepository store;

    public CareReminderRepository(CarePlanRepository store) {
        this.store = store;
    }

    public List<Map<String, Object>> due(LocalDate day, long afterActor, UUID afterTask) {
        return store.jdbc()
                .queryForList("SELECT s.actor_id,t.* FROM " + store.table("ccp_task") + " t JOIN "
                        + store.table("ccp_reminder_subscription") + " s ON s.zone_id=t.zone_id AND s.enabled JOIN "
                        + store.table("app_user")
                        + " u ON u.id=s.actor_id WHERE t.state='SCHEDULED' AND t.scheduled_date<=? AND u.enabled "
                        + "AND (u.role='ADMIN' OR(u.role='OWNER' AND u.farm_id=t.farm_id)) "
                        + "AND (s.actor_id,t.id)>(?,?) AND NOT EXISTS(SELECT 1 FROM "
                        + store.table("ccp_reminder_outbox") + " o WHERE o.actor_id=s.actor_id AND o.task_id=t.id "
                        + "AND o.schedule_generation=t.schedule_generation AND o.local_date=?) "
                        + "ORDER BY s.actor_id,t.id LIMIT 20", day, afterActor, afterTask, day);
    }

    public UUID enqueue(Map<String, Object> task, long actor, long binding, LocalDate day,
            tools.jackson.databind.JsonNode eligibility, Instant now) {
        UUID id = UUID.randomUUID();
        store.jdbc()
                .update("INSERT INTO " + store.table("ccp_reminder_outbox")
                        + "(id,actor_id,zone_id,task_id,schedule_generation,local_date,binding_generation,state,"
                        + "attempt_fence,eligibility_snapshot,created_at) VALUES(?,?,?,?,?,?,?,'QUEUED',1,?::jsonb,?) "
                        + "ON CONFLICT(actor_id,task_id,schedule_generation,local_date) DO NOTHING", id, actor,
                        task.get("zone_id"), task.get("id"), task.get("schedule_generation"), day, binding,
                        eligibility.toString(), Timestamp.from(now));
        return id;
    }

    public Optional<Map<String, Object>> claim(Instant now) {
        store.jdbc().update("UPDATE " + store.table("ccp_reminder_outbox")
                + " SET state='UNKNOWN' WHERE state='SENDING' AND claimed_until<?", Timestamp.from(now));
        var row = store.one("SELECT * FROM " + store.table("ccp_reminder_outbox")
                + " WHERE state='QUEUED' ORDER BY local_date,id LIMIT 1 FOR UPDATE SKIP LOCKED");
        row.ifPresent(value -> store.jdbc()
                .update("UPDATE " + store.table("ccp_reminder_outbox")
                        + " SET state='SENDING',attempt_fence=attempt_fence+1,claimed_until=? WHERE id=?",
                        Timestamp.from(now.plusSeconds(60)), value.get("id")));
        return row.map(value -> store
                .one("SELECT * FROM " + store.table("ccp_reminder_outbox") + " WHERE id=?", value.get("id"))
                .orElseThrow());
    }

    public void finish(UUID id, long fence, String state) {
        if (!List.of("SENT", "SUPPRESSED", "UNKNOWN").contains(state)) {
            throw new IllegalArgumentException("Invalid outbox result");
        }
        store.jdbc()
                .update("UPDATE " + store.table("ccp_reminder_outbox")
                        + " SET state=?,claimed_until=NULL WHERE id=? AND attempt_fence=? AND state='SENDING'", state,
                        id, fence);
    }
}
