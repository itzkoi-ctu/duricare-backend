# IoT Lab Phase 1A.1' — operational hardening

## Runtime behavior

`GET /api/admin/iotlab/status` remains ADMIN-only (anonymous 401, OWNER 403). It now returns UTC `serverTime`, `lastRun.trigger`, and `recentRuns` (newest 20, ordered by startedAt then ID). Each run includes startedAt, completedAt, outcome, trigger, durationMs, and statistics with perStream counts and fetchMs/dbCheckMs/dbInsertMs.

Triggers: SCHEDULED comes from the Spring scheduler; MANUAL comes from POST /sync; RESET records a successful reset-progress operation, without starting ingestion. BUSY/DISABLED responses are not executed runs and are not persisted. RUNNING has no completedAt or durationMs. Run history survives process restarts in `iotlab_run_log`; pruning removes starts older than 30 days once daily. An interrupted process can leave a historical RUNNING row; top-level `running` describes only the current process. No distributed ingestion lock was added.

Timing uses monotonic elapsed nanoseconds, exposed as milliseconds. fetchMs includes calls to the platform client (including authentication when required). dbCheckMs covers source/external-ID duplicate lookups. dbInsertMs covers reading-writer transactions. durationMs also includes mapping/progress updates, parsing and other overhead; it is not the sum of the three component measurements. The counters do not change ingestion or add batching.

## Pipeline notifications

Set `IOTLAB_HEALTH_NOTIFY=true` to enable operational notifications (default false). `IOTLAB_FRESHNESS_WARN_MINUTES` defaults to 120; an enabled mapping with no lastResultTime is also stale. BLOCKED takes precedence over STALE. Every mapping transitions once to UNHEALTHY and once to RECOVERED; repeated checks and restarting the service retain the persisted notified state in `iotlab_health_notification_state`. Disabled mappings are not evaluated. Turning notifications off preserves state.

Messages use the existing NotificationSender and **the same Telegram chat configured for other notifications** (`TELEGRAM_CHAT_ID`). They contain zone, streamId, lastResultTime and state. They never create agronomic alert rows and never call an LLM. The health check has its own scheduler so ingestion does not delay it. Default health interval: 60 seconds.

Delivery semantics: the database claims a transition before calling the existing void NotificationSender. This prevents repeated sends after restart, but is an at-most-once attempt, not transactional exactly-once delivery. A crash after claim or a Telegram failure can lose that notification; no automatic retry is claimed. Telegram responses log only the accepted message ID; failures redact the URL/token. A completely stopped backend cannot send its own health warning; external uptime monitoring remains necessary for that case.

Both new tables follow existing backend-only RLS and PUBLIC/anon/authenticated privilege revocation. No mapping entity, reading parser, platform authentication, ingestion locking or SAVE-ONLY behavior changed.

## Isolated integration tests

All full Spring/DB tests use `@IsolatedDatabaseTest`. Configure:

```text
IOTLAB_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/duricare_iotlab_test
IOTLAB_TEST_DB_USERNAME=iotlab_test
IOTLAB_TEST_DB_PASSWORD=<separate test password>
```

Run `mvn test` from DuriCare. Missing TEST_DB_URL explicitly skips database tests before Spring starts. Never point these settings at a shared database. The guard rejects the dev DB_URL/SPRING_DATASOURCE_URL from environment, JVM, application properties and local .env before a connection/fixture is opened. Credentials/query parameters cannot bypass matching of host, port and database; localhost and loopback aliases are normalized. Different DNS aliases for the same server cannot be reliably identified by this URL comparison, so an independently provisioned database is still required.

The IoT Lab HTTP/JPA fixture creates and drops its own TEST schema only inside the separate test database. No test sets search_path. Live external tests retain their additional explicit opt-in flags; DB live tests also require the separate database. Keep them off for the full suite. No schema is created in shared dev by JUnit tests.

## Configuration

- `IOTLAB_HEALTH_NOTIFY=false`
- `IOTLAB_HEALTH_CHECK_INTERVAL_MS=60000`
- `IOTLAB_RUN_LOG_PRUNE_INTERVAL_MS=86400000`
- `IOTLAB_RUN_LOG_PRUNE_INITIAL_DELAY_MS=60000`
- Existing `IOTLAB_POLL_INTERVAL_MS` and `IOTLAB_FRESHNESS_WARN_MINUTES` retain their defaults.

Verification evidence and test names: `verification/iotlab-phase1a1-prime/`. The operational HTTP check uses a normal backend with real existing mappings; it is separate from JUnit and does not create dev fixtures or change search_path. Temporary operational settings are process-local, never written into .env.
