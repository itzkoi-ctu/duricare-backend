# Deployment proposal and release gates

C0 executes none of this. Local/disposable implementation tests require next
authority. Real migration/config/restart/provider/MQTT/LLM/Telegram acceptance
requires separate exact target/operator/script/image/window approval.

1. Pin same C0 packet in BE/FE. Preserve original 41 staged entries, FE farm
   remediation and FARM-SETUP APIs. Provision task worktree only after separate
   permission; no baseline pull/rebase of an existing candidate.
2. Implement shared service façade and bounded reads, JDBC receipt/catalog,
   transaction recovery and narrow retired-close guard. No new dependency,
   JPA table auto-DDL, CI/Compose/infra or ingestion rewrite. Keep defaults OFF.
3. Unit + two-connection disposable PG: exact uniqueness/lock behavior,
   failure-at-each-stage rollback, late commit, retired close, bound projection,
   stale metadata worker, legacy MQTT compatibility, scope and existing regressions.
   Compile/package plus named tests/broad results source-bound. No live services.
4. Rehearse expansion on baseline fixtures and already-expanded source fixture;
   compare complete source catalog, all reading columns/checksums, mapping/progress
   JSON, IDs/constraints and old/new startup. New table/guard catalog must be
   generated from disposable SQL and reviewed, never invented catalog hashes.
5. Before real expansion: inventory actual DB schema/role, grant memberships,
   Data API exposed schemas, default privileges and backup/restore evidence.
   Private duricare_source_ops must not be Data API exposed. DuriCare JWT is
   not Supabase Auth: no auth.uid policy substitution or browser role grants.
   Revoke effective PUBLIC/anon/authenticated/table/column/function access;
   SELECT/INSERT runtime only. Owner/superuser/BYPASSRLS can bypass RLS and
   enforce no tenant isolation by DB role; application checks still required.
   Record role privilege limits honestly; do not force role migration or weaken
   other source/catalog verifiers to make startup pass. No credential collection.
6. Real SQL successor must remove the proposal's unconditional refusal only
   after a separately reviewed exact expansion is generated. This file is NOT
   an executable migration. Preserve legacy UNIQUE(source,external_id), all
   source IDs/history and existing mapping-projection function hash. Only
   source_assignment_guard's retired close branch changes; new verifier pins
   full old/new definitions. Reformatting function bodies changes catalog hashes.
7. Drain source mutation writers and affected IoTLab workers before enablement.
   Single-active IoTLab poller remains required; reserved lease fields do not
   prove distributed coordination. Deploy compatible writers with new flag OFF,
   then separately approve ON. An old metadata-OFF bound worker is unsafe.
8. Proposed new ZONE_SOURCE_ENABLED=false maps zone-source.enabled. Existing
   source-identity.metadata-enabled false default remains (relaxed Spring env
   spelling SOURCE_IDENTITY_METADATA_ENABLED, not SOURCE_IDENTITY_ENABLED).
   No change here to how deployment supplies that property. Scoped writer false
   and unconditionally refused by current SourceIdentityStartup; never toggle.
   FARM_VIS_ENABLED=false default remains; new wizard ON requires true because
   existing discovery depends on it. IOTLAB_ENABLED=false default remains and
   mapping.enabled separate; neither is implicitly enabled by registering/giving
   an assignment. reactivatePolling=true is explicit and does not clear BLOCKED.
9. ON + missing/drifted new schema => fail closed/readiness refusal, no repair.
   OFF + no new schema => no new-object query/DDL; existing source expansion is
   still required by current JPA model even with metadata OFF. App startup is
   not globally read-only: old privacy/soil initializers remain untouched.

## Rollback boundaries

Stop new submissions; reconcile exact pending operation keys before changing
writer version. Turn new gate OFF without deleting receipts/assignments/readings
or checkpoints. Keep source expansion and close-only guard compatible with
current/old schema checks. Do not auto-unclose assignments or reverse a completed
replace. An intentional later replace is a new audited command with current
tokens; it cannot erase old effects. Do not restore keyless old writers into an
uncertain operation retry path. If guard catalog rejects an old image, rollback
is blocked until reviewed compatible artifact; do not drop protections.

OFF does not globally stop MQTT, IoTLab or retained-data visibility. The accepted
source/assignment effect remains a fact even if UI feature is OFF. No automatic
table drop/TTL/purge, volume deletion or history rewrite. Storage is unbounded
over time (one <=32KiB public receipt per successful new command plus index);
capacity alerts/backup policies need operator planning, no arbitrary lifetime
write quota. UI/visual acceptance, production compatibility, two deployed
replicas, lock/load/soak and actual rollback remain NOT RUN.

Primary references checked 2026-11-24: PostgreSQL17 transaction isolation,
explicit locking and JSON types, PgBouncer features; Supabase changelog and
RLS guide. These describe mechanisms, not proof this proposed implementation
works. No Supabase MCP/CLI query, advisor or migration was executed in C0.

## C0-v2 P1 enablement prerequisite

Before ON, all source admission writers must use the shared Sensor
FOR NO KEY UPDATE helper and D07 lock order, including legacy endpoints on the
new image, same-stream/no-op, REPLACE and close/binding paths. New endpoint
deployment alone is insufficient. Reads after any wait must be separate fresh
READ COMMITTED statements, not a pre-lock/ORM snapshot. Require ZS-T21a–h
two-connection new/new, new/legacy, both orderings, cross-provider collision,
legitimate multi-source controls, replace/assign and rollback/deferred-commit
acceptance before enablement. At C0 these are all NOT RUN. Old images/manual
writers that bypass this protocol remain outside the approved mutation window.
No global UNIQUE(sensor_id), new MQTT protocol requirement, ingestion lock or
additional P1 migration is proposed. The existing inert SQL proposal changes
only its version/comments for this finding; definitions retain their C0-v1 bytes.
