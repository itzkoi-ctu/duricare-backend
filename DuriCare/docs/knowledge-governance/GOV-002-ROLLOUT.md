# GOV-002 migration and rollout — operator review, not execution

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Later operator evidence — 2026-10-29

The human now reports GOV-ID-001 and FE-GOV-002 deployed; BE PR #17 and FE PR #6
are merged. The earlier authorized GOV-002 migration ran on the project explicitly
designated by the human as test, with successful postchecks. See [the dated
deployment record](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md) for target, version,
hashes, Git revisions and remaining evidence gaps. This supersedes the initial
no-execution status for that one recorded target, not for any other environment.
The deployed datasource, runtime overrides and exact old-image rollback remain
unverified here. The original operator procedure below is retained; it is not an
instruction to repeat migration on a running system. No operation was executed
in this documentation update.

No production/development database was inspected or migrated. The fixed candidate base is backend d986b69a47c79c460a1739649223eaaed94f0c79, with integrated GOV-001 and IOT-004. Explicit migration adds knowledge_review_assignment and knowledge_review_decision, restrictive foreign keys, indexes, immutable/deferred integrity guards and backend-only RLS/grants. Existing source/revision/chunk/audit and Expert rows are not rewritten. There is no new startup migration runner and no new deployment workflow.

Migration-first ordering is mandatory. Source inspection shows main-push CI can trigger the existing deployment workflow with no explicit SQL migration step. HUMAN must verify expansion before merge, or independently approve and verify an effective deployment hold. The task creates no hold and does not inspect remote settings or execute workflows. CI success and image rollback do not prove schema or recovery safety.

1. Identify the exact database/schema, PostgreSQL version, table owner, runtime/browser roles, currently running images and maintenance/failure owners. Obtain separately authorized read-only preflight evidence. All production facts remain UNKNOWN here.
2. Review knowledge-gov002-preflight.sql and run it only on an approved connection after binding duricare.gov002_schema as a value, not interpolated SQL. Inspect every result, notice and missing permission. Table/constraint/index/trigger/function/role inventories must match the approved artifact; count checks may scan and timeout. Truncated, incomplete or hidden results are UNKNOWN/NO-GO.
3. Back up and demonstrate restoration into an isolated target-shaped environment. Capture existing Expert/Governance records, snapshots/audits, core table/catalog/privilege identity and full integrated model. Rehearse first/repeated migration, failure rollback and the exact old image before relying on application rollback. Synthetic fixture evidence does not replace target-volume or restore evidence.
4. Review the exact rendered SQL/checksum, operator, schema, ownership, PostgreSQL compatibility, write-stop window, blocking/timeout budgets and failure procedure. The migration requires current exact GOV-001 guards; it refuses untrusted verifier bodies, incompatible partial tables, drift and inherited browser exposure. Do not replace constraints, guess grants or rewrite historical records to force success.
5. After separate HUMAN authorization and quiescing writers, prepare a copy of src/main/resources/db/knowledge-gov002.sql with only the validated existing lowercase schema substituted for __SCHEMA__. Record both source and rendered hashes. Execute the complete script with stop-on-error. It already contains BEGIN/COMMIT, bounded lock/statement/idle-transaction settings and a task advisory transaction lock. On any error immediately ROLLBACK or close the connection. No partial continuation or Hibernate update workaround.
6. Verify committed new tables, all 26 columns, 18 catalog constraints (including deferred constraint triggers), 13 indexes, six triggers, three immutable/link guard functions, trusted verifier metadata, RLS and effective privileges. Reconcile against the exact reviewed script; a matching name alone is not enough. Recheck original records/catalogs/privileges and run preflight. New tables use UUIDs supplied by the backend and add no sequences.
7. Only after acceptance may HUMAN separately authorize Git integration/release timing. Startup remains ddl-auto=validate and SQL init never, with the real pre-EntityManagerFactory guard rejecting generation overrides. New JPA entities need expansion even with both IOT source-identity flags false. Keep those flags false and scoped switch prohibited; GOV-002 does not activate or migrate IOT metadata.
8. Perform separately approved authenticated smoke checks, compare HTTP state to the database, retain evidence and decide release acceptance. Optional real provider, MQTT, Telegram or model calls are outside this task.

The reviewed functional contract is unchanged v1.1, canonical LF SHA-256 ab6e8271cee5dd4100e69eb69cb58d8712c226889b20596a09aee30591a045be. Its reassign API uses revision version + activeAssignmentId; no unapproved assignmentVersion field was added. A successful professional decision is not PUBLISHED and never changes the legacy JSON/RAG data path.

Rollback: before commit, a failed script is rolled back and must leave existing records/catalogs intact; disposable tests provide the declared local evidence. After committed expansion, retain the new tables and all immutable assignments/decisions/audits. There is no destructive down migration or permission to delete history. Stop new workflow writes and use a rehearsed compatible image or reviewed forward fix. Earlier draft-only binaries may not present the new workflow evidence and may have unsafe automatic DDL settings; exact old-image behavior is NOT VERIFIED here. Restoring a backup is a separate human recovery decision accounting for writes since backup. No zero-data-loss or production rollback guarantee is made.

Existing account/profile locking is preserved: account SHARE in increasing account ID order, profile WRITE in increasing profile ID order, then source, revision and assignment. SHARE is required to interoperate with the integrated profile-first status-update guard's account SHARE. No network/provider call occurs inside a governance transaction. Deferred checks require assignment creation/completion/cancellation and its corresponding audit plus decision/revision state to commit atomically.
