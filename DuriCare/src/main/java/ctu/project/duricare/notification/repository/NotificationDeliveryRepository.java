package ctu.project.duricare.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import ctu.project.duricare.notification.dto.DeliveryAttempt;
import ctu.project.duricare.notification.dto.NotificationModels.Delivery;
import ctu.project.duricare.notification.dto.NotificationModels.SendTarget;
import ctu.project.duricare.notification.dto.NotificationModels.TelegramResult;
import ctu.project.duricare.notification.dto.ZoneNotification;

public final class NotificationDeliveryRepository {
    private final NotificationRepository store;

    public NotificationDeliveryRepository(NotificationRepository store) {
        this.store = store;
    }

    public void enqueue(ZoneNotification event, boolean adminCopy, String legacyChat, Instant now) {
        String columns = "(id,alert_id,zone_id,source_farm_id,destination_key,recipient_user_id,binding_generation,"
                + "kind,created_at,not_before,expires_at,state) ";
        store.jdbc().update("INSERT INTO " + store.table("notification_delivery") + columns
                + "SELECT pg_catalog.gen_random_uuid(),a.id,z.id,z.farm_id,'USER:'||u.id,u.id,b.generation,a.source,"
                + "a.created_at,?,a.created_at+interval '24 hours','PENDING' FROM " + store.table("alert") + " a JOIN "
                + store.table("zone") + " z ON z.id=a.zone_id JOIN " + store.table("notification_zone_subscription")
                + " s ON s.zone_id=z.id JOIN " + store.table("app_user") + " u ON u.id=s.app_user_id JOIN "
                + store.table("notification_telegram_binding") + " b ON b.app_user_id=u.id "
                + "WHERE a.id=? AND z.id=? AND z.farm_id=? AND a.source=? AND NOT a.resolved "
                + "AND u.enabled AND (u.role='ADMIN' OR (u.role='OWNER' AND u.farm_id=z.farm_id)) "
                + "AND b.status='ACTIVE' AND b.owner_auth_epoch=u.owner_auth_version "
                + "AND ((a.source='HARD' AND s.hard_enabled AND a.created_at>=s.hard_since) "
                + "OR (a.source='AGENTIC' AND s.agentic_enabled AND a.created_at>=s.agentic_since)) "
                + "ON CONFLICT(alert_id,destination_key) DO NOTHING", Timestamp.from(now), event.alertId(),
                event.zoneId(), event.farmId(), event.kind());
        if (adminCopy) {
            store.jdbc().update("INSERT INTO " + store.table("notification_delivery") + columns
                    + "SELECT pg_catalog.gen_random_uuid(),a.id,z.id,z.farm_id,'LEGACY_ADMIN',NULL,NULL,a.source,"
                    + "a.created_at,?,a.created_at+interval '24 hours','PENDING' FROM " + store.table("alert")
                    + " a JOIN " + store.table("zone") + " z ON z.id=a.zone_id WHERE a.id=? AND z.id=? "
                    + "AND z.farm_id=? AND a.source=? AND NOT a.resolved AND NOT EXISTS(SELECT 1 FROM "
                    + store.table("notification_delivery") + " d JOIN " + store.table("notification_telegram_binding")
                    + " b ON b.app_user_id=d.recipient_user_id WHERE d.alert_id=a.id AND b.private_chat_id::text=?) "
                    + "ON CONFLICT(alert_id,destination_key) DO NOTHING", Timestamp.from(now), event.alertId(),
                    event.zoneId(), event.farmId(), event.kind(), legacyChat);
        }
    }

    public DeliveryAttempt claim(Instant now, boolean adminCopy, String legacyChat) {
        store.jdbc()
                .update("UPDATE " + store.table("notification_delivery")
                        + " SET state='UNKNOWN',lease_until=NULL,safe_error_code='ATTEMPT_LEASE_EXPIRED' "
                        + "WHERE state='ATTEMPTING' AND lease_until<=?", Timestamp.from(now));
        var rows = store.jdbc().query("SELECT * FROM " + store.table("notification_delivery")
                + " WHERE state='PENDING' AND not_before<=? ORDER BY not_before,id LIMIT 1 FOR UPDATE SKIP LOCKED",
                (r, n) -> new Delivery(r.getObject("id", UUID.class), r.getLong("alert_id"), r.getLong("zone_id"),
                        r.getLong("source_farm_id"), r.getObject("recipient_user_id", Long.class),
                        r.getObject("binding_generation", Long.class), r.getString("kind"),
                        r.getString("destination_key"), r.getInt("attempts"), r.getLong("fence"),
                        r.getTimestamp("expires_at").toInstant()),
                Timestamp.from(now));
        if (rows.isEmpty()) {
            return null;
        }
        Delivery row = rows.get(0);
        SendTarget target = target(row, adminCopy, legacyChat);
        if (target == null || !row.expiresAt().isAfter(now) || row.attempts() >= 3) {
            store.jdbc().update("UPDATE " + store.table("notification_delivery")
                    + " SET state='SUPPRESSED',safe_error_code='NO_LONGER_ELIGIBLE' WHERE id=?", row.id());
            return null;
        }
        long fence = Math.addExact(row.fence(), 1);
        store.jdbc()
                .update("UPDATE " + store.table("notification_delivery")
                        + " SET state='ATTEMPTING',attempts=attempts+1,fence=?,lease_until=? WHERE id=?", fence,
                        Timestamp.from(now.plusSeconds(30)), row.id());
        return new DeliveryAttempt(new Delivery(row.id(), row.alertId(), row.zoneId(), row.farmId(), row.actorId(),
                row.bindingGeneration(), row.kind(), row.destination(), row.attempts() + 1, fence, row.expiresAt()),
                target);
    }

    private SendTarget target(Delivery row, boolean adminCopy, String legacyChat) {
        String alert = "SELECT a.message,z.code,a.created_at FROM " + store.table("alert") + " a JOIN "
                + store.table("zone")
                + " z ON z.id=a.zone_id WHERE a.id=? AND z.id=? AND z.farm_id=? AND a.source=? AND NOT a.resolved";
        if (row.actorId() == null) {
            if (!adminCopy || legacyChat == null || legacyChat.isBlank()) {
                return null;
            }
            return store.jdbc()
                    .query(alert,
                            (r, n) -> new SendTarget(legacyChat, r.getString("message"), r.getString("code"),
                                    row.farmId(), r.getTimestamp("created_at").toInstant(), row.kind()),
                            row.alertId(), row.zoneId(), row.farmId(), row.kind())
                    .stream().findFirst().orElse(null);
        }
        String sql = "SELECT b.private_chat_id::text chat,a.message,z.code,a.created_at FROM " + store.table("alert")
                + " a JOIN " + store.table("zone") + " z ON z.id=a.zone_id JOIN "
                + store.table("notification_zone_subscription") + " s ON s.zone_id=z.id AND s.app_user_id=? JOIN "
                + store.table("app_user") + " u ON u.id=s.app_user_id JOIN "
                + store.table("notification_telegram_binding") + " b ON b.app_user_id=u.id WHERE a.id=? AND z.id=? "
                + "AND z.farm_id=? AND a.source=? AND NOT a.resolved AND u.enabled "
                + "AND (u.role='ADMIN' OR (u.role='OWNER' AND u.farm_id=z.farm_id)) "
                + "AND b.status='ACTIVE' AND b.generation=? AND b.owner_auth_epoch=u.owner_auth_version "
                + "AND ((a.source='HARD' AND s.hard_enabled AND a.created_at>=s.hard_since) "
                + "OR (a.source='AGENTIC' AND s.agentic_enabled AND a.created_at>=s.agentic_since))";
        return store.jdbc()
                .query(sql,
                        (r, n) -> new SendTarget(r.getString("chat"), r.getString("message"), r.getString("code"),
                                row.farmId(), r.getTimestamp("created_at").toInstant(), row.kind()),
                        row.actorId(), row.alertId(), row.zoneId(), row.farmId(), row.kind(), row.bindingGeneration())
                .stream().findFirst().orElse(null);
    }

    public void complete(Delivery row, TelegramResult result, Instant now) {
        String state = result.state();
        if (state.equals("PENDING")
                && (row.attempts() >= 3 || !now.plusSeconds(result.retryAfter()).isBefore(row.expiresAt()))) {
            state = "FAILED";
        }
        int updated = store.jdbc()
                .update("UPDATE " + store.table("notification_delivery")
                        + " SET state=?,telegram_message_id=?,safe_error_code=?,not_before=?,lease_until=NULL "
                        + "WHERE id=? AND state='ATTEMPTING' AND fence=?", state, result.messageId(), result.code(),
                        Timestamp.from(result.retryAfter() == null ? now : now.plusSeconds(result.retryAfter())),
                        row.id(), row.fence());
        if (updated == 1 && "BOT_BLOCKED".equals(result.code()) && row.actorId() != null) {
            store.jdbc().update("UPDATE " + store.table("notification_telegram_binding")
                    + " SET status='BLOCKED',updated_at=? WHERE app_user_id=? AND generation=? AND status='ACTIVE'",
                    Timestamp.from(now), row.actorId(), row.bindingGeneration());
        }
    }
}
