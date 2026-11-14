# WEATHER-001 C0-v2 — rollout/rollback proposal

C0-v2 only; **NOT an execution approval or executable production runbook**. No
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
   The expected weather catalog now has10 tables, archive request-envelope dates,
   and the restricted expiry function. Guard its owner/body/search_path/ACL and
   PUBLIC EXECUTE revocation. Creating/revoking/granting occurs in one migration
   transaction; no public-execute window is accepted. No broad runtime DELETE.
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

No acquisition/audit/evidence retention deletion in A–F. Captures grow even when values
deduplicate; measure disposable worst-case bytes/counts under declared5-farm
schedule and set monitored storage alerts before collector release. Do not invent
storage sizing/throughput evidence. Query365d is not retention365d. Storage-full
fails weather safely without corrupting receipts or masking normal farm/sensors.

## C0-v2 F1: logical chunks and provider read-ahead

Archive chunk [from,to) remains1..7 UTC days, to<=todayUTC−6d. Send inclusive
start_date=date(from), end_date=date(to). Budget2..8 requested dates/48..192 hourly
epochs/<=768 four-variable slots in the same request, including the needed to
sample. Filter precipitation from<t<=to and instant data from<=t<to; discard all
other raw envelope values. Logical coverage/quality/checkpoint never count these
discarded values. Capture records logical bounds plus the explicit upstream dates.
No invented boundary or reassignment to the next hour. Null/absent required to
sample stays PARTIAL and exhausts max3 attempts without advancing; missing unused
read-ahead alone does not block an otherwise complete chunk.

Ninety days=12*7+6 logical days:13 chunks/calls,103 upstream date-days,2472 raw
epochs/9888 raw variable slots,2160 unique precipitation hours. Adjacent upstream
envelopes overlap but their filtered logical slots do not. Max39 attempts, each
<=2MiB/1000 points/5000 slots and all10/min200/day reservations unchanged. No budget
reset, boundary-only call or hidden fourteenth chunk. All are planned bounds;
new fixture checks are not proof of provider availability or runtime completion.

## C0-v2 F2: pagination selection storage

First history/forecast page requires the primary read-write DB: scoped short
READ COMMITTED transaction, control-row0 lock, fresh quota counts, one statement
materializing complete selected IDs, commit before page1. Later requests use the
same stored IDs/ordinals/hash and reauthorize; no latest-per-slot requery or open
transaction/connection between pages. fetchedAt remains honest receipt time;
knownAt, IDs and snapshot createdAt are not commit-visibility watermarks. A newly
started query with the same knownAt may differ after a late commit.

wx_query_snapshot caps:3000 entries/512KiB each,5/actor20/farm100 physical rows,
24h absolute expiry/no extension; lock250ms/statement2s. Excess rows/bytes reject400;
capacity429; expiry/missing snapshot400; no silent prefix, unexpired eviction or
new automatic query. History flag ON runs bounded expiry sweep once/min/replica
and per admission: at most10 expired rows under row0 via the pinned definer
function. OFF performs no cleanup/table read. Payload cap50MiB plus unmeasured
storage/index overhead. Expired unswept rows still count toward physical bounds.
This narrow transient-delete exception does not apply to acquisitions/receipts.
Receipt JSON owns its selected IDs/hashes/results, never references ephemeral
snapshot rows, and survives cleanup. Repeatable pagination and receipt replay
need real two-connection late-commit tests after approval; C0 checks are synthetic.

## Disable / rollback / recovery

- Operator first turns collector/backfill/AI evidence OFF, fences and drains
  in-flight jobs, verifies no new capture/receipt-use writes, then history OFF.
  Runtime startup flags may require an operator image restart; no dynamic-refresh
  capability is assumed. Never restart production from this task.
  This must cover the full replica/writer inventory; one instance's OFF flag is
  not cluster authorization. Cancel outstanding jobs through the guarded command
  path when needed and verify durable cancellation/lease expiry before rollback.
- Retain ten tables, Farm column/trigger, captures, values, receipts, attempts,
  job checkpoints and volumes. No DROP/TRUNCATE, revision rewind or delete script.
  Expired query snapshots alone may have been removed by the reviewed cleanup
  function; they are transient cursors, not durable weather/evidence records.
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
