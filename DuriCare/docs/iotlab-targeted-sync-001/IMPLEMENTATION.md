# IOTLAB-TARGETED-SYNC-001 — implementation, pending human review

Date: 2026-11-28 (Asia/Bangkok). Branch `be/IOTLAB-TARGETED-SYNC-001`; base `d119597bb859978ad042440956da18ce2dafbb12`.
Approved C0: `ed30e1e378eb50163e347b72c5b0dd84382b81f53e0a306ac82aae50f143f8ae`. The eleven approved proposal files in `approved-c0/` are preserved byte for byte. They remain historical proposal artifacts; executable implementation is outside that directory.

## Behavior

An enabled ADMIN explicitly requests one historical sample from one paused, currently bound IoTLab mapping. This does not turn on scheduled polling. It does not change mapping version, enabled state, last observed unit, progress, checkpoint, health/cadence or assignments. Ordinary ingestion still refuses a paused mapping. A new internal permit is accepted only inside the same transaction as the item ledger and reading; clients cannot supply a permit or bypass flag.

New POST and actor-private GET: `/api/v2/admin/iotlab/sample-operations[/{operationId}]`. POST accepts the exact thirteen ITS-1 fields in the approved API. Unknown fields, duplicate JSON keys, non-string/overflow IDs, noncanonical UUIDs, invalid UTF-8, controls, malformed surrogates and non-millisecond UTC windows are refused. Body limit 4096 bytes. IDs/versions are decimal strings; providerCount and the bounded statistics are numeric. Window strings retain the exact accepted representation.

The creator executes synchronously once. Same actor/UUID/hash reads the durable record; changed body returns 409. Replay is 202 while nonterminal and 200 after completion/derived expiry, with no provider request. A fresh persisted terminal outcome returns 201, including EMPTY/NO_NEW_ROWS/FAILED/PARTIAL. A 503 with operationId can follow partial commit; GET is the recovery path. GET 404 during an uncommitted admission is not proof of rollback. Never automatically submit another UUID, restart an admitted run, or treat a successful HTTP status as proof of new telemetry.

## Bounds and concurrency

One configured raw provider stream, one page, top10/skip0, no station lookup/pagination. The per-run client has no shared token, no redirects, default certificate verification, connect timeout 5s, physical-request timeout at most 15s and the remaining deadline. Every auth/re-auth/data send reserves one of four slots in a separately committed transaction before send. Remaining duration conservatively subtracts transaction/commit acknowledgement elapsed time. Response accumulation cancels before exceeding 5,000,000 bytes, before JSON parsing. 401 alone allows one re-authentication; 429/5xx/timeout do not cause retries or provider fallback.

The database sets a 90s admission deadline. Every I/O reservation and observation transaction rechecks actor, flags, fresh route/version, slot owner and database time; deferred precommit guards recheck the durable fence. Late fetched data is discarded. This is a checked deadline, not a guarantee that the OS can cancel a frozen JVM or deliver a physical commit acknowledgement at an exact wall-clock instant.

Short READ COMMITTED transactions use transaction advisory locks for actor/operation replay and the existing stream → provider/node → Zone → Sensor → mapping lock order. Receipt SELECT is a separate statement after the advisory lock. Membership is reread after waiting. The per-mapping durable slot fences replicas across requests; the existing JVM execution gate additionally coordinates with legacy sync/mapping writes. That JVM gate serializes legacy contenders in one process and is not a distributed legacy-poller lock. Before live use, operators must prove global polling OFF and no other pollers/writers. No SQL transaction or lock spans provider HTTP.

## Storage and privilege

Explicit operator template `src/main/resources/db/iotlab-sample-expand.sql` creates only private JDBC-owned `duricare_iotlab_sample.operation`, `item`, `active_slot`, indexes, invoker functions, RLS/policies and guards. No automatic initializer references this file; no existing observation/source table or uniqueness is changed. The original refusal-only C0 SQL remains untouched. Render only explicitly verified `__APP_SCHEMA__` and `__RUNTIME_ROLE__`; runtime role must be limited, not superuser/BYPASSRLS/CREATEROLE. Runtime must already have the reviewed grants on existing app/source objects; this template adds only private storage grants. It never creates credentials or a role.

Private schema/table/function ACLs exclude PUBLIC/browser roles. Runtime cannot delete/truncate history, mutate items, reset immutable operation identity, widen deadlines/budgets or restart terminal operations. Operation/item counters reconcile at deferred commit; reading, item and counter writes commit together. Exact catalog resources bind columns, constraints, indexes, triggers, function bodies, owner relationships, policies and effective access. Readiness fails closed and does not repair DDL. A real Supabase Data API exposure check and actual pooler/role inventory remain separate deployment gates.

Receipts/items are retained indefinitely. Per-request/response/row limits bound individual operations; total history and index size grow over time. There is no automatic TTL, archival, deletion, reset or quota. A future retention policy requires a separate contract preserving exact replay semantics.

Legacy unprovenanced IDs produce LEGACY_COLLISION with no readingId, provenance relabel or overwrite. Same-stream duplicates require matching content/time/unit/Sensor/assignment. Conflicting content remains a conflict. Reading timestamps use existing production precision and production observation parsing; no unit conversion or physical connectivity/calibration assurance is invented.

## Verification and boundaries

Named final results, cases not fully exercised, failed attempts, source hashes, full diff and seal are in the task evidence report. Java/JDBC/JPA tests use only an isolated PostgreSQL 17 fixture and an explicit localhost HTTP double; security tests use the actual filter/JWT chain and servlet tests exercise the production controller/service. None is evidence of live IoTLab acquisition, current sensor connectivity or production pooler behavior. No new Maven dependency, MQTT/AI/notification hook, Docker Compose or CI/CD change.

Default `IOTLAB_TARGETED_SYNC_ENABLED=false`. Implementation approval does not authorize a real migration, provider request, flag change, production restart or deployment. FE remains a separate design/implementation gate. Human review of the exact final diff precedes any stage/commit/push; PR creation/merge remain human-only.
