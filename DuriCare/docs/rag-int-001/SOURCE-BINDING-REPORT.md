# RAG-INT-001 current-source binding review — 2026-11-03

**SOURCE BINDING REPAIRED — READY FOR HUMAN EXACT-DIFF REVIEW.**

Overall RAG-INT-001 remains PARTIALLY IMPLEMENTED — NAMED RELEASE GATES REMAIN.
F1/F2 remain closed; source-binding repair is tested on the current formatted Java
plus authenticated canonical SQL. This is neither Git approval nor production readiness.

Existing worktree: E:/CTU/LuanVan/duricare-worktrees/rag-int-001-governed-retrieval.
Branch be/RAG-INT-001-governed-retrieval, baseline b1902f1cd7fbd6691434d204f0fc3af347233d52, unchanged. Entry and
closure remote MCP observations are retained separately; observed backend/main,
frontend/main and docs/main remain b1902f1cd7fbd6691434d204f0fc3af347233d52,
fda252e27b0ce8b97369d10ebbc7004e5c53925e, c7981df9ac6fe054d11449f7402141e7e9af2b0e.
Observed docs main is not new contract approval. The approved shared packet
3903e3a3adc3e5a7dd74583012bdda32c618b995 and nine-file normative packet
d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e were reverified.
Separate scheduler approval F1-HUMAN-APPROVAL.json remains unchanged.

## Problem and repair

Independent review correctly held publication: formatted function bodies were
inconsistent with embedded prerequisite bodies and expected catalogs. No automatic
hash acceptance was introduced. HUMAN reports IntelliJ Reformat as the cause;
this task records that statement, rather than inferring an actor from a diff.

Entry snapshot contains202 normalized src drifts against the previous tested
source:187 Java,13 SQL,2 JSON; seven are inside the prior61-file candidate. This
is a later observation than the independent review's198/four, not a correction
of its dated count. All1123 inventoried files and the original tracked diff were
snapshotted before edits, excluding real env files. Baseline/index/worktree
inventory and raw before/after hashes are retained.

All187 Java files retain their entry bytes.186 have identical lexical token
sequences after ignoring comments/inter-token whitespace; IotLabDatabaseSafety
has one text-block indentation change whose dedented content matches. This
lexical comparison is supporting evidence, not a general semantic proof; fresh
compilation/integration/regression results below bind the exact retained source.

Four existing generators ran offline with authenticated unchanged templates and
reviewed inputs: generate_foundation.py, generate_worker_bridge.py,
generate_catalog_readonly.py, generate_evidence_expansion.py. Five outputs match
the previous tested source after LF/CRLF normalization. Nine historical SQL inputs
have no checked-in generator; only these SQL files were recovered from their
immutable baseline Git blobs after comparison with the previous passing source.
No Java reset, general worktree cleanup or hand-edited body/hash was used.

Worker verifier and approved_worker embedded in evidence expansion now match
exactly: MD5 cdf91013c46a511cd440adf7ab48e6c6. Parsed foundation/worker catalog
values match the reviewed catalogs. Whitespace inside authenticated function
bodies is significant except the existing approved LF/CRLF normalization.

Exact files written by the SQL repair (some return to baseline and therefore do
not appear as new task changes in the final baseline-relative patch):

- `DuriCare/src/main/resources/db/expert-phase1a.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/governed-evidence-expand.sql` — existing deterministic generator
- `DuriCare/src/main/resources/db/iot-004-expand.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/iot-004-preflight.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/iot-004-rollback.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/iot-004-switch.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/knowledge-gov002-preflight.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/knowledge-gov002.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/knowledge-phase1b1.sql` — authenticated canonical SQL input from immutable baseline
- `DuriCare/src/main/resources/db/knowledge-publication-foundation.sql` — existing deterministic generator
- `DuriCare/src/main/resources/db/knowledge-publication-worker-catalog.json` — existing deterministic generator
- `DuriCare/src/main/resources/db/knowledge-publication-worker.sql` — existing deterministic generator
- `DuriCare/src/main/resources/db/publication-catalog-readonly.sql` — existing deterministic generator
- `DuriCare/src/main/resources/db/soil-sensor-types.sql` — authenticated canonical SQL input from immutable baseline

## Fresh verification

All runs use the frozen copy of the current source, Maven offline/Java17, synthetic
configuration, mocked provider/delivery ports and the isolated PostgreSQL17.11
fixture. No real .env or service credentials were loaded.

| Run | Actual result | Scope |
| --- | --- | --- |
| runs/20261103-142156-SqlStartup | 228 total: 227 PASS / 0 FAIL / 0 ERROR / 1 SKIP | Affected migration/startup suites, authenticated catalogs, repeat/drift/atomic failure, foundation/worker/evidence and prior IoT/Governance/Expert compatibility |
| runs/20261103-142950-ConsumerPg | 79 total: 79 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Focused79 incl both original unchanged reviewer probes, F1/F2, Gate A/B and consumer persistence |
| runs/20261103-143217-Regression | 916 total: 914 PASS / 0 FAIL / 0 ERROR / 2 SKIP | Broad offline regression rerun on current source, not historical XML reuse |
| Standalone before-expansion startup oracle | PASS | Candidate reader OFF rejects missing knowledge_evidence through validate, with catalog unchanged; expected rejection is a passing safety oracle |
| Standalone after-expansion startup oracle | PASS | Same source-built synthetic full context starts with reader OFF, no provider invocation, catalog unchanged |

Commands: powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001-source-binding-2026-11-03/Run-Tests.ps1 -Suite
SqlStartup, then ConsumerPg, then Regression (separate invocations); Python
run_startup_probe.py for the two standalone oracles. Every method/result and raw
XML/log is retained in *-results.json and runs/. Before/after source hashes are
identical for every run. Overlapping suites are not added as unique coverage.

Broad SKIPs (opt-in tests; not passes):

- ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest#browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled
- ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest#capturePristineDisposableCatalogOnlyWhenExplicitlyRequested

DuriCareApplicationTests and *LiveTest are excluded/NOT RUN. Actual providers,
Telegram/LLM, deployed image, real migration and backup/rollback acceptance are
NOT RUN. No new application test failure occurred in these fresh runs. The
previous remediation's initial compile/setup failures remain historical records
in its sealed packet and are not silently relabeled PASS.

One new evidence-helper attempt initially asserted because it treated the JSON
written by IotLabDatabaseIntegrationTest at verification/reading-display as an
immutable input. The writer was identified, that generated-output classification
was corrected, and the helper passed. No test assertion or source was changed.
The original worktree JSON remains unchanged; all451 main/test/pom inputs were
stable throughout. See mid-run-binding.json for the explicit output exception.

## Exact source/diff binding

See changed-files.json / CHANGED-FILES.md for every raw/normalized hash. The full
candidate.patch includes the RAG candidate plus preserved formatting; rag-int-001.patch
and formatting.patch split those review scopes and compose to the same source.
The retained formatting overlay also includes foundation catalog JSON layout;
its parsed values remain identical to the authenticated reviewed catalog.
source-binding-delta.patch is the delta from the prior exact reviewed candidate.
candidate-diff-check.json records whitespace, apply, reverse and complete-tree
reconstruction checks. final-source-binding.json binds all451 main/test/pom inputs
to the current worktree and full reconstructed patch after LF/CRLF normalization;
the frozen copy preserves raw bytes, and tested-source-inputs.zip retains them.
No claim is made that a later edited worktree remains bound without rehashing.
Unrelated existing reading-display evidence JSON is excluded and preserved; no
generic git-add-all is appropriate. Scope separation is review organization, not
permission to publish any subset without its exact-diff approval.

## Configuration, compatibility and release gates

No new SQL migration, API/entity/DTO/schema contract, dependency, env variable or
activation was introduced. Defaults remain ddl-auto validate, SQL init never,
publication API default false, worker/activation/governed reader false and scoped
IoT writer false. New-image startup still requires the previously approved
explicit nullable evidence expansion even when reader OFF. Do not bypass this
with update/create. Existing RLS/REVOKE startup initializers still exist; these
tests do not prove startup under a DDL-incapable role.

The migration tests establish disposable compatibility and drift rejection,
including old writers/historical nulls; they do not establish real-image or
production rollback safety. Retain additive evidence columns and publication
history for a separately authorized code rollback. Never delete provenance or
rewrite lifecycle state to simulate rollback. No operational switch was run.

Named gates remain: actual reader/worker adapter bindings and shared immutable
fingerprint, isolated real collection/provider acceptance, real publication
receipt/retry/revoke/index/recovery and delivery acceptance; separately approved
target schema/owner/privileges/backup/restore and actual-image rollout/rollback;
coherent reader/activation approval. The formatter should exclude authenticated
SQL artifacts in future; regenerate and verify after any SQL edit. No IDE or
deployment configuration was changed here.

Only the existing task-owned disposable container8a7f5850a004322b08ff8ef9b28ece51503a2db9a023ba89c10e39642601bf7a,
127.0.0.1:55450/duricare_rag_int_001_test, non-superuser/non-BYPASSRLS gov001_owner,
was started and returned to exited. All96 retained synthetic table data hashes,
four schemas and zero-other-session closure matched entry; volume retained.
This scoped fixture-data check is not a full backup/zero-data-loss claim.

Original feature/expert-role checkout and41 staged entries remain preserved;
see protected-workspace-verification.json for exact foreign observations. The
dirty docs checkout has one
untracked filename/encoding observation with two differing path keys; its
HEAD/branch/index remain unchanged. No cause is inferred and no rename/restore
was performed. All other inspected foreign workspaces match entry. The approved
immutable docs packet was independently rehashed. No73dc/ebc8 content access,
frontend/docs checkout edit or foreign cleanup occurred.
Task index is empty. No stage/commit/push/PR/merge/project/CI/Compose/deploy or real
DB/provider action occurred. Recommended future review: RAG/source repair packet
and formatting overlay separately; commit/PR identifiers Not yet available.

Evidence ID EVD-RAG-INT-001-SOURCE-BINDING-20261103-01. Awaiting HUMAN review of this new exact diff; prior approval of
F1/F2 is not approval to commit the reformatted current worktree.
