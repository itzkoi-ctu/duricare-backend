# FARM-VIS release and configuration

## Defaults and compatibility

- FARM_VIS_ENABLED=false. This enables neither source metadata nor scoped writing.
- Layout storage is JDBC-owned. Hibernate validation does not require these tables
  while the feature is disabled; disabled layout APIs return 503 after authorization.
- Source inventory additionally requires source-identity.metadata-enabled and its
  existing expansion readiness. Existing source flags keep their current defaults.
- Before an enabled start, reviewed expansion and exact catalog must match. Missing
  or drifted tables/constraints/functions/triggers/indexes/ACLs are refused, not repaired.
- Startup rejects automatic SQL initialization even when FV is OFF. Enabled startup
  also rejects Hibernate create/update early.
  The existing global source schema safety remains in force even when FV is OFF.

## Explicit expansion review

The SQL is an operator template with __SCHEMA__. It is never an automatic migration.
Before any real execution, separately authorize target/image/role, validate schema,
verify backup/restore and review exact SQL hashes and bounded lock behavior. Execute
as the existing Farm/app_user owner; do not grant broad runtime privileges as a shortcut.
Reapplying the expansion refuses existing objects; inspect the catalog instead of
silently accepting a different shape. No extension or base-table rewrite is added.

The checked catalog resource is generated from a PostgreSQL disposable fixture and
reviewed against the SQL. It binds full definitions and normalized CRLF function
bodies; it is not a stored trusted-verifier function that startup executes blindly.
Privacy checks include direct PUBLIC grants and effective anon/authenticated privileges.

## Writer coordination

When FV is ON, existing Zone PUT refuses code changes and Farm transfers with named
409 errors. Normal same-code/same-Farm metadata saves retain existing semantics.
All Zone-writing instances must carry the guard before promising coordinated edits.
Firmware/broker rename, source-scoped uniqueness and an atomic exclusive stream swap
are outside this implementation. Disabling a metadata assignment does not disable
legacy unsigned ingestion. Reassigning an IoTLab mapping preserves polling state
unless reactivatePolling=true was explicit. Pending windows/checkpoints are retained.

## Rollback and limits

Feature OFF retains layout/receipt data and returns Zone PUT to its legacy behavior;
coordinate writers so this does not unintentionally reopen routing changes. Image
rollback retains additive tables. A deleted Farm loses its receipts only when the
ordinary Farm delete succeeds. Do not delete/reset receipts or drop tables on disable.

Per-request/per-receipt bounds do not cap total historical storage. Plan disk/index
capacity. TTL, eviction, archival, live SQL, source-scoped writer activation and
production startup/rollback rehearsals require separate reviewed work. No universal
rollback safety or zero-data-loss claim is made. The first representative Tree follows
the existing unordered legacy selection; this feature does not repair ambiguous
multiple-Tree data or establish a new representative-Tree policy.
