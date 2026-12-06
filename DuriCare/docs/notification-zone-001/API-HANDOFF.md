# API and frontend handoff

All application routes use current authenticated identity; no caller-supplied userId. ADMIN/OWNER only. New IDs/versions are canonical decimal strings within signed BIGINT, zero only for absent versions/cursors. Intent IDs are canonical UUIDs. Responses are no-store; existing authentication/CSRF remains unchanged.

| Method and route | Input / result |
| --- | --- |
| GET /api/notifications/telegram | status, bindingVersion, maskedTelegramLabel; never raw chat ID |
| POST /api/notifications/telegram/link-intents | exact `{}`; 201 intentId/version/expiresAt/deepLink returned once |
| GET /api/notifications/telegram/link-intents/{id} | Own status/version/expectedBindingVersion/expiresAt/maskedTelegramLabel |
| POST /api/notifications/telegram/link-intents/{id}/confirm | expectedVersion, expectedBindingVersion decimal strings; current binding; compatible confirmed replay is safe |
| POST /api/notifications/telegram/disconnect | expectedBindingVersion; atomic unlink, revoke pending intent, disable own subscriptions |
| GET /api/notifications/subscriptions | optional farmId, afterZoneId, limit1..100 default20; own existing subscription rows, items + nextAfterZoneId |
| PUT /api/notifications/zones/{zoneId}/subscription | expectedVersion, hardAlerts, agenticAlerts; current versioned setting |

Use the existing authorized Zone catalog to select new Zones. Listing subscriptions does not implicitly subscribe or disclose other users. An OWNER cannot select another Farm. Enabling requires an ACTIVE compatible binding; disabling both is allowed to reduce settings. An unknown write outcome is resolved by GET, not an automatically repeated new command.

Errors: `NF_VALIDATION`400, `NF_NOT_FOUND`404, `NF_VERSION_CONFLICT`409, `NF_LINK_CONFLICT`409, `NF_LINK_EXPIRED`410, `NF_LINK_REQUIRED`409, `NF_DISABLED`503, `NF_SCHEMA_NOT_READY`503, `NF_STORE_UNAVAILABLE`503. New safe envelope has error/code/fieldErrors; existing auth401/403 remain. Preserve form choices on409, reload current versions, require confirmation before resubmitting. Never display raw server/provider errors.

Link flow: POST intent → open returned t.me deepLink → bot Start creates CANDIDATE → poll own intent → display masked candidate and ask confirmation → confirm with observed versions → show ACTIVE. Pending links expire after ten minutes. A lost deepLink cannot be recovered from DB; offer explicit replacement. No email/password form in Telegram. Refresh/logout does not mutate confirmed bindings; changed OWNER auth epoch requires relink. On binding switch, old queued jobs are ineligible; existing selected settings remain, with no old-alert backfill.

Bot: `/help`, `/start`, `/zones`, `/settings`, `/stop`; ten Zones per page. Explicit per-kind set actions use compact canonical26-byte callback payloads and current binding/subscription versions. Stale or forged callbacks refuse generically. Duplicate update IDs do not repeat a mutation; lower IDs are still processed. Callback UI acknowledgment and optional command replies occur after commit and are best-effort, without automatic retry. A lost reply can be recovered by asking `/zones` again; the setting itself is durable.

Required FE design surfaces: unlinked/link pending/expired/candidate confirm/active/blocked/relink, per-Zone checkboxes, 409 reload, service error/retry and stop confirmation. Desktop/mobile375px, light/dark, keyboard/focus, long Zone names and VI/EN. Reuse approved sidebar/badge/button tokens; do not modify Anti's MQTT screens in this task. Masked Telegram suffix is a display cue, never an authentication factor.
