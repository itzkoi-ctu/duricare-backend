# RAG canonical efficiency — rollout and rollback proposal

Task `rag-canonical-efficiency-001`; implementation approval does not authorize production SQL.
Base `df7ebbc43f86580e0b9c850a9328747319302f5b` (PR79). No endpoint, table, column, env flag,
model routing, source eligibility rule, canonical version, stored hash or vector identity changes.

## Compatibility and order

The new application accepts two exact coherent worker states: the historical worker canonical
function/verifier/catalog and the optimized canonical function/verifier/catalog. Foundation-only
readiness keeps its existing behavior. Mixed pairs, arbitrary body changes, signature/security
drift, grants, RLS/policy/trigger/index drift, and incomplete/untrusted origin expansion fail closed.
The read-only catalog query and all receipt/snapshot checks still execute; there is no eligibility
cache, unsafe verifier execution, or startup migration.

1. Review the complete candidate diff, tests and task-local thesis record. Human merges the backend
   change and permits the existing CD process; this task does not deploy or create a PR.
2. Independently verify the running image/JAR and packaged resource hashes. Confirm supported PG
   version and exact schema/owner/runtime roles. Verify readiness on the historical DB state.
3. Prepare an exact operator packet from those packaged resources for the verified schema. Replace
   `__SCHEMA__` only with the approved lowercase identifier. Record image/resource/before-state
   function source hashes, table counts, active heads, accepted runs and writer configuration.
4. Obtain approval for the exact target, packet hashes, maintenance window, backup destination,
   writer quiescence and rollback. Create and verify a recoverable encrypted/off-host backup under
   that approval. No passwords, connection strings, raw source content or personal data in reports.
5. Pause writers/workers by the reviewed operational procedure. Do not allow a deploy or concurrent
   schema change during the window. Execute only `knowledge-publication-canonical-apply.sql` as the
   verified owner using a client that stops on error (for psql, `ON_ERROR_STOP=1`). The transport uses
   one transaction, local pg_catalog search_path, 5s lock timeout and 60s statement timeout; it locks
   the five publication tables and authenticates the complete supported before state.
6. Run `knowledge-publication-canonical-postcheck.sql` separately. Verify application readiness,
   unchanged stored manifest/approval/receipt hashes, counts and heads, and bounded eligible reads.
   Resume writers only after independent acceptance. A failed SQL transaction is rolled back; do
   not continue statements in an aborted session or blindly rerun an unknown-outcome command.
7. Only then propose a separately bounded live care successor. The historical failed adoption
   remains immutable; read its outcome and expiry, do not extend it or replay it blindly. Model
   output validation, user review, adoption and activation remain separate acceptance steps.

## Rollback

While writers remain paused, execute the exact reviewed `knowledge-publication-canonical-rollback.sql`
with stop-on-error, then verify historical worker readiness and before-state function/catalog hashes.
It authenticates either supported coherent pair before atomically restoring both historical function
bodies. It does not change publication rows, receipts, tasks, sources, IDs or stored hashes. Unknown
catalog drift is refused; rollback is not a repair mechanism for arbitrary changes.

The old application rejects the optimized catalog. Therefore restore the historical DB pair and
independently verify it **before** rolling the application back to an image without this compatibility
support. Any business writes made since release require their own data-preservation assessment;
restoring these two function bodies is not a whole-database rollback.

## Evidence limits

Local synthetic tests establish canonical equivalence and transactional behavior in their recorded
environment. They are not production latency/SLA, agronomic accuracy, physical irrigation, or a
complete care feature live acceptance. Numeric fertilizer envelopes, reminders, model/provider calls,
production migration and browser acceptance are outside this implementation's executed scope.

Shared docs input: `E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123` at
`8a3115ee23976b13f48b54662ed18940917a8d4f`. Canonical dirty shared docs remain untouched.
