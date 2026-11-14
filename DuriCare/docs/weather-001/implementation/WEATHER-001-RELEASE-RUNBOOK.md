# WEATHER-001 — implementation rollout and disable procedure

This is a review artifact, not authorization to operate a real target. Approval
of C0-v2 D01–D08 permits local implementation/disposable tests only. The original
18-file normative packet remains unchanged. Exact target, topology, roles,
backups, current artifact and operator commands need separate release approval.

## Configuration

| Environment variable | Default | Dependency and effect |
| --- | --- | --- |
| WEATHER_HISTORY_ENABLED | false | Enables explicit JDBC store/query beans only after read-only catalog/role validation |
| WEATHER_COLLECTOR_ENABLED | false | Requires history; bounded polling/reconciliation for explicitly enrolled current locations |
| WEATHER_BACKFILL_ENABLED | false | Requires history; ADMIN bounded enqueue, no implicit initial backfill |
| WEATHER_AI_EVIDENCE_ENABLED | false | Requires history; adds the typed stored-evidence tool and consumer receipt links |

No new secret or dependency. All four values can be omitted to remain OFF;
`.env.example` lists them explicitly. Keep existing Knowledge/IoTLab/MQTT settings
unchanged. These are startup settings, not a hot-reload control plane. Turning
one replica OFF is not proof that every writer is disabled. No real values were
changed by this task.

Keep `spring.jpa.hibernate.ddl-auto=validate` and `spring.sql.init.mode=never`.
The new weather package has no JPA entities, startup initializer or migration
runner. While history is OFF, no weather database/client/worker bean or catalog
query is created. Existing subsystem guards remain in force. New data endpoints
return explicit disabled status after existing authorization; capabilities remain
queryable. Contradictory dependent flags with history OFF fail startup.

Windows build note: the existing import verifier directly hashes an embedded
legacy GOV body and expects the baseline Git LF resource bytes. This task saved
the original CRLF bytes and returned fourteen tracked SQL resources to their
exact baseline Git blobs after proving EOL-only equivalence; no logical SQL diff
or guard change. `CANONICAL-BASELINE-RESOURCE-BYTES.json` records every before/after
hash. Keep these LF bytes for reproducible Windows tests/JARs. Do not reformat
function bodies, weaken a guard or substitute an unknown live catalog. A permanent
cross-platform change to that older verifier/build policy is a separate task.

## Expand → validate → enable

1. Review the candidate, test manifest and exact generated resources. Run
   `python tools/weather/generate_schema.py --check` offline. It accepts only the
   approved normalized SQL source. Do not edit generated SQL/function bodies or
   learn expected catalog hashes from an existing unverified database.
2. Independently identify the actual primary database/schema, PostgreSQL major,
   Farm owner/runtime role, every replica/writer and current image. Only PG17's
   catalog/deparser and built-in SHA-256 were tested. Other majors fail closed.
   Verify `farm.id bigint`, double-precision coordinates and actual legacy
   constraints; the weather revision at expansion does not reconstruct past moves.
3. After separate exact-target authorization, bind lower-case identifiers in
   `db/weather-history-precheck-readonly.sql`. It refuses an unsafe runtime,
   wrong owner/type/columns, unsupported major and preexisting weather objects.
   Review operator connection/TLS/pooler/storage topology and backup/restore proof.
   This task ran the precheck only on new disposable schemas.
4. With all four flags OFF everywhere, an authorized operator may separately
   apply the exact `db/weather-history-expansion.sql` as migration owner. It is
   one additive transaction, with no IF NOT EXISTS repair or destructive drop.
   It adds the Farm revision column/trigger, ten tables, constraints/indexes,
   fencing guards, five control/worker slots and narrow grants. Runtime must
   remain non-owner, NOSUPERUSER/NOBYPASSRLS/NOCREATEROLE, without schema CREATE
   or owner-role membership. Existing app-user/Farm row-lock privileges must
   also be verified; do not broaden audit privileges to fix a failed check.
5. Compare `db/weather-history-catalog-readonly.sql` output under the actual
   runtime with the pinned `db/weather-history-catalog.json`, including bodies,
   defaults, indexes, owners, ACLs, RLS, all weather-table triggers and function
   search_path. The reference came from the reviewed generated SQL installed
   into fresh task-owned PG17 schemas, not a production catalog. Verify five
   slots and actual existing row counts/IDs/hashes independently. No auto-repair.
6. Start the candidate OFF and verify legacy reads. Enable history alone only
   after exact-target approval and startup validation. Test OWNER/ADMIN scoping
   with approved synthetic operational data before broader access. Do not treat
   local fixtures as proof of current production state or a complete deployment.
7. Collector/backfill require separate provider eligibility, license/attribution,
   combined legacy/new quota, weighted-request, network and capacity review.
   Fixed module caps are 5 enrolled locations, 4 cluster leases, 2 local HTTP
   threads, 10 reservations/minute and 200/day; failures consume quota. They do
   not certify a provider plan. Explicitly enroll a verified current revision.
   Coordinate changes create a new unenrolled identity, including A→B→A.
8. Enable AI evidence last after consumer persistence/authorization checks. It
   reads local stored data and commits immutable receipts before model input;
   receipt-use joins the saved alert/message transaction. Knowledge Gate A/B,
   thresholds and irrigation/control policy remain unchanged.

## Disable and compatible image rollback

- Inventory every writer. Operator disables collector/backfill/AI, cancels jobs
  through the versioned ADMIN API where needed, and verifies cancellation or
  lease expiry/fencing and no further capture/use writes. Then disable history.
  No runtime flag change, cancellation, restart or deployment was performed here.
- Retain the ten tables, Farm column/trigger, all acquisition/receipt/job history
  and Docker volumes. Do not DROP/TRUNCATE/delete audit or rewind revisions.
  Only expired query snapshots may be removed by the guarded definer function:
  at most ten per call, no unexpired eviction, no runtime DELETE privilege.
- Baseline JAR `24ded99…` and candidate full JPA model were tested in separate JVMs
  before/after disposable expansion; old/new coordinate writes advanced revision
  and original sensor/reading/zone bytes remained equal. This is the named JPA
  compatibility scope, not proof of a production image, universal rollback,
  physical backup restoration or zero data loss.
- Restarted collectors use durable quotas/attempts/checkpoints; no refund or
  budget reset. Invalid payload/partial coverage cannot advance a checkpoint.
  Connect/read 3s/5s are stage timeouts, not a hard total deadline against DNS or
  a trickling peer. Do not invent missing final archive values.
- A changed catalog or runtime privilege fails enabled startup. Leave OFF and
  review a repair; never replace the expected catalog with an unknown live one.

## Bounds and remaining release evidence

Archive logical chunks are 1–7 days; upstream inclusive end-date reads the next
UTC date so the final preceding-hour rain value exists. Ninety days use thirteen
logical chunks, not fourteen hidden calls. Receipt timestamps never become an
invented provider issue time; data remains model-derived, not station observation.

Pagination first materializes selected IDs in one short MVCC statement. Later
pages use the stored ordinals, not a new latest-value query. Snapshots have a fixed
24h TTL and physical caps 5/actor, 20/farm, 100/cluster, 3000 entries/512KiB each;
receipt JSON survives their expiry. Primary read-write storage is required.

Before collector release, measure real schedule/storage growth, index/WAL
overhead, contention and alerting under the declared five-farm inventory. Local
correctness tests are not a production capacity benchmark, provider accuracy
evaluation or agronomic validation. Station identity/immutable model revisions,
production topology/TLS, weighted quota and external enablement remain unverified.
