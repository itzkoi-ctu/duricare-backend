# Phase 1A.1' verification report

Evidence captured 2026-10-14, 09:55–09:58 Asia/Bangkok. Report finalized 2026-10-16. These snapshots do not assert current or overnight health.

## Implemented

- ADMIN status now exposes serverTime, trigger and newest 20 durable runs. iotlab_run_log stores timestamps, trigger, outcome and statsJson; daily pruning retains 30 days.
- Monotonic fetch/duplicate-check/insert timing and one INFO summary per run. No ingestion optimization or batching.
- Optional stale/BLOCKED operational notifications, durable per-mapping transition state and one recovery. Existing NotificationSender/Telegram chat; no LLM or agronomic alerts.
- Separate PostgreSQL test datasource, explicit missing-configuration skip and fail-fast dev-URL guard. No test changes search_path.
- Original mapping entity, parser, platform authentication, ingestion locking and SAVE-ONLY semantics retained.

File list: [production-file-manifest.txt](production-file-manifest.txt). Method changes against the pre-phase local snapshot: [important-methods.diff](important-methods.diff). Runtime/configuration and delivery limitations: [operating guide](../../docs/IOTLAB_PHASE1A1_PRIME.md).

## Real HTTP and database evidence

A normal backend process on localhost:8087 used the existing dev mappings and real IoT Lab credentials. JUnit integration tests separately used PostgreSQL 17 Docker on port 55432. The operational process created no fixture schemas or zones and never set search_path. Its MQTT subscription was a task-only topic; AI scheduling and knowledge startup were delayed/disabled.

Executed requests with an ADMIN token held only in memory:

```http
GET /api/admin/iotlab/status
Authorization: Bearer <redacted>

POST /api/admin/iotlab/sync?days=1
Authorization: Bearer <redacted>

GET /api/admin/iotlab/status
Authorization: Bearer <redacted>
```

[Status with three genuinely scheduled runs](status-three-scheduled.json) was collected after Spring scheduling completed three runs (temporary 20-second delay). [Status after manual sync](status-after-manual.json) shows serverTime 2026-10-14T02:57:29.252215900Z and newest-first MANUAL, SCHEDULED, SCHEDULED, SCHEDULED history. All four completed with zero errors.

| Run | durationMs | fetchMs | dbCheckMs | dbInsertMs | fetched | inserted | duplicates |
|---|---:|---:|---:|---:|---:|---:|---:|
| Scheduled 1 | 6574 | 332 | 984 | 0 | 9 | 0 | 9 |
| Scheduled 2 | 4712 | 72 | 885 | 0 | 9 | 0 | 9 |
| Scheduled 3 | 5075 | 53 | 895 | 0 | 9 | 0 | 9 |
| Manual 24h | 39894 | 90 | 37429 | 0 | 276 | 0 | 276 |

[Manual response](manual-24h.json): stream 95 fetched/duplicates=86; 104=95; 105=95; all inserted/skipped=0. Manual duration is below the requested 60-second threshold, so batching was not proposed or implemented. dbCheckMs accounts for most of the measured manual duration. No insert time can be inferred from this duplicate-only live run.

All three mappings were READY, stale=false, pending fields null and lastError=null. Last result: 95 at 02:43:13.364Z; 104/105 at 02:46:18.134Z. [Independent read-only database inspection](database-operational-evidence.json) confirms persisted run order/timestamps, final health state, RLS enabled and anon/authenticated SELECT denied on both new tables. Dev fixture schema/zone counts are both zero.

## Telegram evidence

User explicitly authorized the existing Telegram configuration as a test chat. The probe changed bound properties only in its process: health-notify=true, freshness-warn-minutes=1; checked twice; restored freshness-warn-minutes=120; checked twice again. The same production health service and NotificationSender were used. Health scheduling was delayed during this controlled check, so these calls were explicit checks rather than evidence of the periodic health scheduler firing.

| Stream | STALE message ID | RECOVERED message ID |
|---|---:|---:|
| 95 | 456 | 459 |
| 104 | 457 | 460 |
| 105 | 458 | 461 |

Exactly one stale and one recovery per enabled mapping, six accepted messages total. Repeated checks produced no additional sends. [Accepted-message log](operational-summary.log), [persisted stale state](health-stale-state.json), [persisted recovery state](health-recovery-state.json). Telegram API acknowledgement is verified; human reading of the messages is not asserted. The probe restored threshold 120 and health-notify=false, then stopped. .env was not changed.

## Full project test result

One complete `mvn -o test` run finished at 2026-10-14T09:57:20+07:00: **275 total, 269 passed, 6 skipped, 0 failed/errors**. [Totals](full-suite-totals.json), [console summary](full-suite-summary.log), [all individual test names/results](full-suite-test-names.csv).

Required new/extended checks passed:

- triggerTaggingDistinguishesScheduledAndManualRuns
- runLogPersistedRecentRunsNewestTwentyAndPrunedAfterThirtyDays (real isolated DB; includes RESET tagging and reload)
- healthMessageSentOnceNoRepeatAfterRestartAndRecoverySentOnce
- healthNotifiedStateSurvivesDatabaseReloadAndRecovery (real isolated DB)
- flagOffSendsNothingAndDoesNotClaimTransition
- blockedMappingNotifiesEvenWhenFresh
- devUrlGuardRejectsSameDatabaseEvenWithDifferentCredentials
- separateDatabaseIsAllowed
- malformedUrlFailsClosedWithoutLeakingSecrets
- adminAuthorizedForEveryEndpoint
- ownerForbiddenForEveryEndpointBeforeServiceCalls
- anonymousUnauthorizedForEveryEndpoint
- resetProgressRejectsAnonymous401AndOwner403AndMalformedInput400

The six skipped cases require external/live opt-in: AgentToolDiagnosticsLiveTest (1), HardAlertRuleEngineLiveTest (1), IotLabLiveTest (1), IotLabRecoveryLiveTest (1), IotLabTimeWindowDiagnosticLiveTest (2). They are explicitly listed in the CSV. The new database integration cases ran, not skipped.

Earlier attempts: sandbox denied local DB sockets; rerun with authorized access. One fixture needed to use the entity returned by saveAndFlush to retain its optimistic-lock version. The first full run had one AdminSeedRunnerTest failure from inherited ADMIN_SEED_ENABLED=true; the final full run used ADMIN_SEED_ENABLED=false. No auth production code was changed for this phase.

A separate missing-DB invocation verified an explicit skip before context startup: [missing-test-database-skip.log](missing-test-database-skip.log). This extra invocation is not included in the 275-test full-run totals.

## Cleanup and limits

- Isolated test schema count was zero after the suite; the task-created PostgreSQL container was stopped. It remains available for reuse. Real readings and run logs were preserved.
- Operational backend closed after the probe; no deployment or commit performed. Enable IOTLAB_HEALTH_NOTIFY=true in the deployed process to receive ongoing health messages.
- No overnight soak or real 30-day wait performed. Retention boundary was tested with controlled timestamps against the isolated DB.
- Restart dedup was tested by reconstructing services and reloading persisted state; a real process kill between Telegram claim and delivery was not tested.
- Delivery is an at-most-once attempt: claim-before-send prevents repetition but a crash/delivery failure may lose a message. Existing void NotificationSender does not support acknowledged retries. A stopped backend cannot notify by itself; external uptime monitoring is outside this change.
- Historical RUNNING rows can remain if the process crashes; top-level running describes the current process. Existing process-local ingestion locking is unchanged.
- The dev-URL guard compares normalized host/port/database, not all possible DNS aliases.
- Shutdown logged the existing MQTT client close warning (Client is connected); the probe process exited. This unrelated lifecycle behavior was not changed.
- Repository-wide diff --check found pre-existing whitespace in AgentSystemPrompt.java and AgenticAlertScheduler.java, outside this phase; those files were not edited for this task.
