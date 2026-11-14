# WEATHER-001 — rollout/rollback proposal

C0 only; **NOT an execution approval or executable production runbook**. No
provider, application, Docker, database or deployed flag was changed in this phase.
Do not copy SCHEMA-PROPOSAL.sql into a real database. Actual targets, topology,
roles, image digests and generated SQL hashes are unavailable and must be pinned
after implementation, reviewed tests and separate HUMAN real-target approval.

## Proposed configuration (not yet implemented)

| Variable | Default / relationship | Effect after implementation |
| --- | --- | --- |
| WEATHER_HISTORY_ENABLED | false | Explicit JDBC query/store startup validation; no new persistence beans/table reads while false |
| WEATHER_COLLECTOR_ENABLED | false; requires history | Enables only bounded jobs for explicitly enrolled locations |
| WEATHER_BACKFILL_ENABLED | false; requires history | Allows ADMIN bounded enqueue, no automatic backfill |
| WEATHER_AI_EVIDENCE_ENABLED | false; requires history | New typed tool/scheduler evidence, no irrigation algorithm change |

These names do not currently enable anything on baseline. No env addition is
needed for C0. All limits in contract are fixed validated upper bounds for A–F,
not extra env knobs to silently increase budgets. An enablement deployment must
list all new values explicitly and retain existing knowledge worker/activation/
governed retrieval settings unchanged. No Gemini key or model service is needed
for weather fixtures. No JPA weather entities, Flyway/Liquibase or new dependency.

## Expand → validate → enable

1. After HUMAN approves exact C0, implement/run T01–T44 offline/disposable. Inspect
   current source again and pin base/candidate/dependencies. Resolve schema/role/
   Farm type/legacy constraints from proven catalog. Prepared SQL must reject
   unexpected preexisting weather objects; never use IF NOT EXISTS as drift repair.
2. Produce deterministic LF-normalized generator source, expansion/precheck/
   postcheck and expected catalog/role manifests. Pin raw bytes of generated SQL
   and function bodies; test LF/CRLF input produces the same installed semantics.
   Compare actual catalog against reviewed expected values, never learn a new
   expected function hash from an untrusted current database.
3. Disposable pre-expansion: candidate artifact, all four false, old schema.
   Start minimal safe context with all unrelated provider/MQTT/IoTLab/Telegram/
   LLM/schedulers disabled. Assert no wx query, missing-table validation or DDL.
   Keep spring.jpa.hibernate.ddl-auto=validate and spring.sql.init.mode=never.
   Existing publication/source/import schema guards remain in force.
4. Disposable expansion only: seed existing Farm/zone/sensor/history rows; record
   IDs/values/hash/count before, apply reviewed generated additive SQL as migration
   owner, then postcheck. No destructive constraint/index drop, no reading rewrite.
   Farm revision1 represents location at expansion, not reconstructed past moves.
   Check old artifact coordinate writes advance revision and old behavior works.
5. Candidate OFF/ON disposable matrix: disabled safe; enabled fails closed for
   wrong schema/constraints/trigger/function/index/privileges. Runtime must not
   own protected objects or have SUPERUSER/BYPASSRLS/schema CREATE/DDL inheritance.
   Test real INSERT/UPDATE/DELETE under runtime/migration roles; existing Farm
   writes must work. Prove atomic fenced writer/receipt/consumer links.
6. Before any real expansion obtain independent exact-target approval: DB and
   topology identity, supported PG version, runtime roles/ACL, current image,
   backups/restoration evidence, generated script/catalog hashes and maintenance
   plan. No approval inferred from this document or merged code. This task runs
   no real expansion/backfill/provider check/deployment itself.
7. Separate HUMAN operator rollout: compatible additive expansion with flags OFF,
   verify expected existing guards and new catalog, then candidate image OFF.
   Enable history read/store first only after exact target validation. New APIs
   unavailable until approved enablement; Overview/legacy weather unaffected.
8. Collector/backfill enablement needs a separate actual provider access/license/
   attribution/quota review. Five farms * hourly requests plus daily chunked ERA5
   and legacy traffic must fit the operator's actual plan. Weighted requests may
   differ from simple HTTP count. Contract10/min200/day is a new-module safety
   ceiling, not provider-plan certification. No real call permitted by C0/A–F.
9. ADMIN enrolls one verified current revision; observe bounded jobs/errors/fences,
   then up to5 after review. Coordinate change disables implicit routing by leaving
   new revision unenrolled; explicit reenrollment required. AI enablement is last,
   after receipts/authorization/model-stub tests; Knowledge gates stay unchanged.

## Worker, pool and budget safety

Short transactions use normal transaction pooling-compatible row locks; no
session advisory lock or dedicated connection during HTTP. Claim/admission takes
control row0, then slot/job/Farm in fixed order. Commit verifies lease epoch,
unexpired job and slot, active enrolled current Farm revision and enabled config.
Database server time governs leases/reservations, not per-replica local clocks.
Lease90s/heartbeat15s; at most4 valid cluster writers and2 local synchronous
threads; stale physical I/O may finish later and must be discarded. Failed/lost
heartbeat cannot renew ownership or checkpoint using a stale epoch.

Retry scheduling releases slot, never sleeps holding a connection. Reserve quota
before each HTTP attempt; never refund/reset on failure/restart. SQL uses database
time: last60 elapsed seconds cap10, current UTC date cap200; serialized admission.
Forecast polling de-duplicates scheduled slot. Per-chunk max3 attempts includes
PARTIAL; explicit new failed-job continuation may request only remaining bounds,
with new idempotency key and new bounded budget, never rewrite old attempt history.
Cancellation/OFF fences active work and prevents new commit, but is not a promise
to immediately abort all DNS/trickled network reads. Connect/read timeouts3/5s are
stage timeouts, not a proven hard overall deadline. No unbounded queue/thread.

No retention deletion in A–F. Captures of forecast vintages grow even when values
deduplicate; measure disposable worst-case bytes/counts under declared5-farm
schedule and set monitored storage alerts before collector release. Do not invent
storage sizing/throughput evidence. Query365d is not retention365d. Storage-full
fails weather safely without corrupting receipts or masking normal farm/sensors.

## Disable / rollback / recovery

- Operator first turns collector/backfill/AI evidence OFF, fences and drains
  in-flight jobs, verifies no new capture/receipt-use writes, then history OFF.
  Runtime startup flags may require an operator image restart; no dynamic-refresh
  capability is assumed. Never restart production from this task.
  This must cover the full replica/writer inventory; one instance's OFF flag is
  not cluster authorization. Cancel outstanding jobs through the guarded command
  path when needed and verify durable cancellation/lease expiry before rollback.
- Retain nine tables, Farm column/trigger, captures, values, receipts, attempts,
  job checkpoints and volumes. No DROP/TRUNCATE, revision rewind or delete script.
- Roll back image only to a tested compatible artifact. Old artifact retains
  legacy live/cache behavior; it cannot read new weather APIs/evidence. This is
  not universal rollback or zero-data-loss proof; T41 covers named artifacts only.
- A later collector restart respects leases, quotas, cancellation and checkpoints.
  Do not relabel old FORECAST as historical rain or overwrite latest corrected
  values. Missing slots remain explicit. Reanalysis freshness does not prove truth.
- Catalog/privilege drift: leave flags OFF, retain safe code/error evidence and
  obtain reviewed repair proposal; do not auto-repair expected hashes/ACL/DDL.
- Stop disposable fixtures and retain volumes/logs after actual tests. None have
  been created/started by C0, so fixture stop evidence is NOT APPLICABLE here.

Release gates still open: C0 approval, A–F implementation/tests, actual target/
topology/roles/artifacts, capacity measurement, provider eligibility/attribution/
combined quota, real-target migration/deploy/enablement authorization. Station
observation, provider immutable issued revision, farm-local timezone configuration
and forecast skill/agronomic validity are outside established capability.
