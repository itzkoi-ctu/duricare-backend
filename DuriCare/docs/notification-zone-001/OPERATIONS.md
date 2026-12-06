# Controlled rollout and rollback

## Defaults and boundaries

`NOTIFICATION_ZONE_ENABLED=false`, `NOTIFICATION_LEGACY_ADMIN_COPY_ENABLED=false`. Existing `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` remain. ON additionally needs `TELEGRAM_BOT_USERNAME` (5..32 letters/digits/underscore) and a separate random `TELEGRAM_WEBHOOK_SECRET` (32..256 URL-safe characters). Do not use the bot token as webhook secret. Application validates configuration and new table/column-type/index-name/grant readiness at startup; it does not call Telegram then.

No real migration, restart, flag change, bot API registration or private alert is authorized by this document. Confirm bot ownership and absence of another webhook/getUpdates consumer before activation. Confirm legacy ADMIN channel ACL separately before enabling optional admin copy. A common channel cannot enforce per-reader Zone isolation.

## Explicit additive migration proposal

Back up and inspect the intended database/schema and execution role first. Use reviewed `tools/sql/notification-zone-expand.sql` in one session with explicit application-schema search_path and `SET duricare.notification_zone_expansion='EXPLICITLY_APPROVED'`. It refuses without that session approval; it is not an initialization resource and is not rerunnable over existing tables. Do not run it blindly after a lost response: inspect catalog first. Five tables plus indexes only; no changes to existing role, RLS, MQTT, CI/CD or provider configuration. This SQL was tested only against disposable PostgreSQL17.6 and synthetic parent tables.

Grant the actual application role USAGE on schema and SELECT/INSERT/UPDATE on the five tables. Parent app_user/zone/alert lookups need their existing SELECT rights. No sequence grants are needed. Verify actual VPS role/pooler/search_path and RLS policies independently; superuser tests are not a production least-privilege certificate. Startup checks required tables, column types, named indexes and grants; it is not a complete catalog tamper-proof fingerprint.

With feature still OFF, deploy the reviewed code/image and verify legacy behavior. Then the human controls webhook registration for exact HTTPS POST `/api/notifications/telegram/webhook`, with the separate secret header. Missing/wrong secret fails before parsing/DB. Cap incoming body64KiB. Do not register a webhook by embedding secrets in logs, command history or checked-in URLs. Restrict pilot recipients and permit a real Alert only under separate approval.

## Delivery semantics

Unique(Alert,destination) outbox insertion commits with Alert. Short claim transaction uses SKIP LOCKED and fencing; provider HTTP holds no DB connection. Explicit acknowledged ok/message_id → SENT. Explicit Telegram403 → binding BLOCKED; generic proxy403 is UNKNOWN. Explicit400 → FAILED. Explicit429 with retry_after is scheduled, max3 attempts and24-hour deadline. Timeout/5xx/invalid ack or expired ATTEMPTING lease → terminal UNKNOWN; no blind resend or exactly-once claim. A reserved in-flight message may arrive after a later unsubscribe/unlink. New unreserved jobs recheck permissions/settings. Telegram failure cannot roll back an already committed Alert; outbox DB failure before commit can abort the Alert transaction.

There is no historical Alert backfill, automatic receipt/inbox cleanup or lifetime write cap. Stored history and indexes grow with subscriptions, updates and alerts; parent deletion cascades related rows. Monitor disk, table/index growth, pending age and UNKNOWN/BLOCKED counts using existing DB operational tools. No new monitoring feature is claimed. Worker handles up to ten claims per cycle on a dedicated one-thread scheduler; this is not a measured capacity/SLA. The implementation does not add public link-request rate limiting: existing edge protections and abuse review are activation gates.

## Rollback

Human first disables `NOTIFICATION_ZONE_ENABLED`, controls webhook traffic and verifies legacy destination/ACL before restoring legacy behavior; do not accidentally broadcast private payloads into an unreviewed channel. Stop the notification worker before draining/inspecting in-flight jobs. Keep five additive tables/history and restore the previous application image; old image ignores these tables. Do not drop tables, delete volumes, reset subscription versions or replay UNKNOWN jobs. If rolling back after mode ON, inspect user selections and pending state before re-enabling later. Real old-image/full-system rollback has not been exercised by the local module tests.

Production acceptance still needs approved portal UI, private bot ownership/consumer inventory, actual role/pooler/migration readback and explicit allowlisted end-to-end Telegram delivery. No local fake-server result substitutes for those gates.

References: https://core.telegram.org/bots/features#deep-linking and https://core.telegram.org/bots/api (sendMessage, setWebhook, answerCallbackQuery).
