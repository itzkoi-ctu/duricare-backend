# IoT Lab Phase 1A.2: time windows and recovery

The live precision experiment confirmed that the platform reads fractional digits as a millisecond integer. On stream 104, `.595000` selected the same IDs as a canonical window shifted by 594.405 seconds. `.595000000` matched a window shifted by 594999.405 seconds. Omitting the fraction returned HTTP 404. Evidence: `verification/iotlab-phase1a2/time-window-diagnostic.json`.

## Wire contract

`IotLabTimeWindow` is the single production formatter: UTC with exactly three fractional digits. Start is floored to milliseconds; end is ceiled (an already aligned bound is unchanged). The client metadata, durable pending boundaries, and inclusive response validation use these normalized bounds. Old pending windows are normalized before retry. Authentication and observation parsing are unchanged.

The poller now requests one stream at a time while preserving the global rotating page budget. A second live probe found that a batch of streams 95/104/105 returned count 501 (45 null results in its first 90 rows), whereas individual requests returned counts 82/85/85 with no null results. Individual requests avoid the platform's null padding and make per-stream fetched counts directly reconcilable. See `batch-shape-diagnostic.json`; no parser rule was loosened.

## Progress and status

The routing entity `IotLabStreamMapping` is unchanged. The new backend-only `iotlab_mapping_progress` table stores diagnostics and recovery state keyed by mapping ID. It uses optimistic versioning; the existing JVM execution gate still governs sync and mapping mutations. The new table has RLS enabled and grants revoked from PUBLIC, anon and authenticated, as for the existing mapping table.

Each mapping DTO adds:

- `lastErrorDetail`: the exact `startTime` / `endTime` strings sent, minimum and maximum parsable result time across received pages, and the platform `count` field for that stream. HTTP failures before a response have a null count/extrema.
- `consecutiveFailures`: consecutive identical error codes for the same normalized pending window. A changed error/window starts at 1; a successful window clears it. Page-budget waiting does not count as an attempted failure.
- `state` / `blockedSince`: after three identical failures, state is `BLOCKED`; subsequent scheduled/manual syncs skip it until reset. The original `lastError` stays available.
- `emptyRuns`: cumulative completed retrievals with no observations for that mapping, reset by reset-progress. This is not a consecutive counter.
- `observedCadenceMillis`: median positive gap between distinct returned observation timestamps when at least two timestamps are available. No cadence is invented for a never-ingested stream.
- `stale`: true if enabled and the last observed measurement is absent or older than `iotlab.freshness-warn-minutes` (env `IOTLAB_FRESHNESS_WARN_MINUTES`, default 120). It uses measurement time, not last HTTP success time.
- `restartFrom`: the explicit next start bound after reset; consumed once a new pending window is persisted.

An empty window longer than three observed cadences emits one WARN per mapping/run, increments `emptyRuns`, sets `EMPTY_WINDOW`, preserves the pending range, and is not healthy. Three identical attempts block it. When cadence is unknown, an empty complete window is visibly `EMPTY_WINDOW_CADENCE_UNKNOWN`/INCOMPLETE, does not update `lastSuccessAt`, and can advance backfill; unknown cadence alone does not justify permanently blocking an empty historical gap.

`lastRun.statistics.perStream` contains `fetched`, `inserted`, `duplicates`, and `skipped`. Their sums match the corresponding totals. `skipped` totals all skip categories, including `skippedResponse` for a rejected page. Invalid source stream IDs use the bounded `unmapped` bucket; other unexpected numeric source IDs retain their own bucket. Disabled mappings are omitted; blocked enabled mappings have zero counters. Existing totals and `insertedPerStream` remain available.

## Reset an existing mapping

```http
POST /api/admin/iotlab/mappings/{mappingId}/reset-progress
Authorization: Bearer <ADMIN access token>
Content-Type: application/json

{"from":"2026-10-12T15:00:00Z"}
```

Use the mapping `id` from GET `/api/admin/iotlab/status`, **not** its external `streamId`. The example instant must be replaced with a current permitted instant.

- Omit the body, send `{}`, or set `from` null to use the configured default backfill relative to the reset request time.
- `from` must parse as an instant, be no later than now and no older than 30 days, consistent with the existing maximum backfill.
- 401 anonymous; 403 OWNER; 400 invalid ID/time; 404 missing mapping; 409 when another thread owns the existing execution gate.
- Clears pending boundaries, blocking/error diagnostics, failure/empty counters; records the new start. Preserves all readings, routing, calibration/unit settings, `lastResultTime` and `lastSuccessAt`.
- A supplied reset start takes precedence over `sync?days=...` for the next window. Reset does not start sync itself.
- One audit line after transaction commit contains the existing admin's numeric ID, mapping ID, and normalized start. No credentials or tokens.

Then POST `/api/admin/iotlab/sync?days=1`; poll GET `/api/admin/iotlab/status`. The existing single-flight lock remains JVM-local; do not run old and new backend instances concurrently against the same mappings during rollout.

## Verification commands

All credentials come from environment variables; do not paste them into commands/logs.

```powershell
# Read-only experiment; requires IOTLAB_AUTH_URL/API_URL/USERNAME/PASSWORD.
$env:IOTLAB_LIVE_TEST='true'
mvn '-Dtest=IotLabTimeWindowDiagnosticLiveTest' test

# Normal tests; keep live/DB opt-ins false unless deliberately running them.
mvn '-Dtest=IotLab*Test,ObservationResultParserTest' test

# Real PostgreSQL, isolated disposable TEST schema + local mock IoT Lab.
$env:IOTLAB_DB_TEST='true'
mvn '-Dtest=IotLabDatabaseIntegrationTest' test

# OPERATOR OPT-IN: resets existing public mappings 104/105/95 and retains real readings.
# Requires normal backend env, real IoT Lab credentials, and ADMIN_SEED_EMAIL identifying
# an existing enabled ADMIN. It uses backend JwtService for that identity; not a login test.
$env:IOTLAB_RECOVERY_LIVE_TEST='true'
mvn '-Dtest=IotLabRecoveryLiveTest' test
```

The diagnostic accepts optional `IOTLAB_DIAGNOSTIC_STREAM`, `IOTLAB_DIAGNOSTIC_FROM`, and `IOTLAB_DIAGNOSTIC_TO`; use a historical millisecond-aligned window. Its zero-fraction control truncates the subsecond component; 3/6/9 variants represent identical instants. Count -1 means unavailable because the server returned a non-200 response. Diagnostic test completion alone is not confirmation: inspect `hypothesisConfirmed`.

The live recovery test starts a local HTTP backend against the configured real public DB, with unrelated MQTT, hard-alert, notification and LLM components mocked and schedulers delayed. It checks real source counts, DB rows, reset authorization, preserved readings, second-run dedup and freshness. It does not deploy/restart the user's VPS/IntelliJ backend. See the verification report for actual outcomes and limitations.
