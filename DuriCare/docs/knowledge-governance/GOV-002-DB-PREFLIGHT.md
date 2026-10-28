# GOV-002 read-only database preflight

Operator review procedure only. Production execution and production preconditions are NOT RUN/UNKNOWN. Obtain separate authorization for the exact target, approved connection, diagnostic role, time budget and retained results. Do not paste credentials or connection strings into evidence.

Bind the existing lowercase schema using a parameter on the same connection:

```sql
SELECT set_config('duricare.gov002_schema', $1, false);
```

For a reviewed psql session, set a variable and bind it as a quoted value, then run the complete reviewed script:

```sql
\set ON_ERROR_STOP on
\set target_schema 'your_approved_schema'
SELECT set_config('duricare.gov002_schema', :'target_schema', false);
\i '/approved/path/knowledge-gov002-preflight.sql'
```

The script begins READ ONLY, applies 5-second statement/1-second lock/30-second idle transaction budgets, and ends ROLLBACK. It uses schema-safe identifier formatting and does not invoke installed application/verifier functions. On any failure, immediately ROLLBACK or close the session. Diagnostics never repair schema, change grants, fetch URLs, export source text or mutate rows.

Capture exact source checksum, database/schema/version, execution role, start/end time, all results/notices and any permission/visibility limitation. Required baseline tables are app_user, expert_profile, expert_status_audit, knowledge_source, knowledge_source_revision, knowledge_chunk_revision and knowledge_audit_event. New assignment/decision tables may be missing before expansion, which is NOT READY TO DEPLOY; after expansion both must match the reviewed model. Table estimates are planning inputs, not a lock-duration benchmark.

Inspect column names/types/nullability, validated constraints, exact unique predicates/index validity, immutable/deferred trigger bindings, normalized function hashes/security/search paths/owners, RLS, absence of unreviewed policies, PUBLIC grants and inherited browser privileges. Compare against the exact schema-rendered SQL and its rehearsal, not names alone. Runtime role DML and schema rights differ from browser rights; backend table owners bypass RLS, so application authorization remains essential. New UUID tables require no sequences.

Count outputs: duplicate_active_revisions=0; invalid_submission_markers=0; duplicate_active_assignments=0; workflow_link_inconsistencies=0. Assignment/decision row counts are inventories, not required zero after use. UNKNOWN_MISSING_TABLE is expected only for new pre-expansion tables and never a green deployment result. Investigate old transactions/blockers without killing sessions in this procedure. Missing catalog/stats visibility, a reached output cap, timeout, incompatible schema or unexplained data/privilege drift means UNKNOWN/NO-GO. Counts may scan large tables despite capped catalog output.

SELECT access on referenced tables and sufficient catalog visibility are needed; diagnostics do not need CREATE/ALTER/DROP. Do not grant privileges as part of preflight. PostgreSQL 17.11 is the disposable fixture engine; actual target version, size, schema drift, backup/restore and exact old-image compatibility remain unverified. See GOV-002-ROLLOUT.md for migration-before-deployment and rollback limits.
