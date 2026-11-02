# RAG-PUB-001B — F1/F2 remediation report

**RAG-PUB-001B REMEDIATION READY FOR HUMAN REVIEW**

Review findings dated 2026-11-01 Asia/Bangkok; corrected test runs completed on
2026-11-01; evidence finalization 2026-11-02. Uncommitted backend task only.

## Authority, baseline and protected workspace

HUMAN supplied the independent CHANGES REQUESTED review and explicitly authorized
snapshot/restoration to the exact submitted candidate. Worktree:
`E:/CTU/LuanVan/duricare-worktrees/rag-pub-001b-worker`; branch
`be/RAG-PUB-001B-worker`; unchanged HEAD/base `80ac19e3614d13ce8b86ed6a69742a282e561e43`.
Fresh connected GitHub MCP main observations at entry and final check: backend
`80ac19e3614d13ce8b86ed6a69742a282e561e43`, frontend `d08482238f45d30d87a1f052bf7df84eb50479dd`, docs `6dc5f032547655733b89219eaece84934abcf8c9`.
Docs advanced from the prior observed3903 revision; this is observed reference
drift, not a new approved publication contract. Retain the approved shared packet
at `verification/gov-p0-next-phase-readiness/inputs/approved-shared-packet`, revision
`3903e3a3adc3e5a7dd74583012bdda32c618b995`, and the separately HUMAN-approved exact
nine-file contract SHA256
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
Normative packet unchanged; disabled ADMIN bearer401/domain403 clarification retained.
Baseline policy, repository instructions, DuriCare/SKILL, shared workflow/API/DB/IoT
and thesis records were loaded. No unrelated Gemini503 fallback or canonical
docs/thesis edit, consumer implementation, credential change or scope expansion.

The original submitted patch was
`ad8be15cb46b857e800f92b2c45d5cb21a569d39dbdcd44bfca7279b4268aa2c` (35 files).
Before any restoration, `entry-source-snapshot.zip`, `entry-tracked.diff` and
`entry.json` retained existing non-secret tracked/untracked source. The snapshot's
1076 file hashes were independently checked against entry;
no real env file was read/copied. Baseline archive plus exact original patch was
reconstructed and35 original raw-byte hashes matched before restoration. HUMAN
authorized restoring the worker's drifted files to that exact candidate; all
restored paths are in `restoration.json`. Existing unrelated untracked files were
preserved. No reset/stash/clean/index operation or foreign-workspace repair.

`preservation.json`: original backend source/HEAD/branch/status, staged binary diff
and **41 staged entries PASS**; staged SHA256
`9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`. All other captured workspace logical Git,
source and status checks PASS; inventories unchanged. Raw index-byte equality is
not claimed. The prior sealed worker's 762 external artifacts
remain byte-identical. Protected73dc/ebc8 contents were not accessed. No staging,
commit, push, PR, merge, Project change, production migration/provider or deployment.

## Implemented corrections

**F1 — independent expired sibling recovery.** The deferred source-wide coherence
check still requires current run identity, job/publication binding, fence, status
and exact job/run lease equality. It no longer requires every unrelated RUNNING
sibling to have an unexpired lease. Time passing can legitimately expire multiple
sibling leases; recovery can commit each job independently under the existing
source-first locks. Claim/progress/renewal/proof/activation time guards, owner CAS,
deferred proof-expiry check and five-claim budget remain. SQL template, generated
bridge and pinned catalog are regenerated together. Mixed CLEANUP/INDEX expiry
test verifies both transition to RETRY_WAIT/EXPIRED, fencing, fresh takeover runs,
stale denial and successful recovery processing. A separate negative test proves
job/run lease mismatch is still rejected atomically.

The initial remediation test attempt exposed a fixture defect: the age helper used
two different clock_timestamp() values to age job/run leases. Expired siblings then
failed the retained structural equality check and poisoned later recovery scans.
The helper now copies the exact aged job lease into its current run. It still
temporarily disables/restores exact triggers solely for disposable synthetic age
injection. This preserves a physically possible expired state rather than relaxing
production equality. The initial six ERROR results are retained, not reclassified.

**F2 — fair bounded orphan traversal with revisits.** Hints order by persisted
cleanup-attempt history, falling back to original run lease time. Explicit job
targets and whole-cleanup run receipts identify exact namespaces; whole-publication
requests do not mark namespaces they never froze. Failed attempts rotate too.
Select one oldest candidate per publication before the global100-row limit so a
single publication's long history cannot occupy the entire prefix. Recheck live
job exclusion/target safety under existing source locks. No new table/column,
in-memory cursor, mutable historical field or permanent cleaned-run exclusion.
Newly constructed stores retain traversal position through PG history. Previously
cleaned namespaces remain eligible for stale external writes.

Regression covers101 namespaces on one publication through a complete traversal,
a second publication behind that long prefix, no repeat before all101 are visited,
late repopulation after first cleanup and successful revisit, store reconstruction
and failed-attempt rotation. Existing exact namespace, accepted ACTIVE run, foreign
publication and one-live-job guards remain. The unchanged reviewer101-orphan probe
now selects different first/second namespaces. This proves finite fixture traversal;
it is not a throughput benchmark or guaranteed latency under unbounded arrivals.

## Actual checks and named evidence

Evidence root:
`E:/CTU/LuanVan/verification/rag-pub-001b-remediation-2026-11-01/`.

| Check | Actual result | Evidence |
| --- | --- | --- |
| Initial remediation focused run | **FAIL:119 PASS /0 FAIL /6 ERROR /1 SKIP** (126 total) | runs/20261101-164128-Focused; fixture mismatch above |
| Corrected focused publication suite | **PASS:126 PASS /0 FAIL /0 ERROR /1 SKIP** (127 total) | runs/20261101-171413-Focused |
| Corrected broad offline regression | **PASS:858 PASS /0 FAIL /0 ERROR /2 SKIP** (860 total) | runs/20261101-173358-Regression |
| Unchanged reviewer dual-expiry probe | **PASS:1/1** | independent-probes/twoExpiredLeasesOnOneSourceMustRecoverIndependently.log |
| Unchanged reviewer101-orphan probe | **PASS:1/1** | independent-probes/orphanBatchMustAdvanceBeyondAlreadyCleanedOldestRun.log |
| Main/test compile | **PASS**, Maven offline focused and broad runs | maven.log in above runs |
| Worker bridge preservation/repeat/catalog/drift/receipt suite | **PASS:8/8** on disposable PG | PublicationWorkerMigrationTest XML |
| Worker PG integration suite | **PASS:31/31**, including four new regression cases | PublicationWorkerIntegrationTest XML |
| Worker startup suite | **PASS:4/4** | PublicationWorkerStartupTest XML |
| Foundation startup suite | **PASS:4/4** | PublicationStartupIntegrationTest XML |
| Final real container/schema inventory | **NOT VERIFIED**, Docker engine unavailable at final read-only attempt | disposable-final-state.json |
| Real services, migration, activation/retrieval, frontend/browser, deployed image/restore/soak | **NOT RUN** | Outside authority/release gates |

Command: `powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-pub-001b-remediation-2026-11-01/Run-Tests.ps1 -Suite Focused`;
same command with `-Suite Regression` for the broad run. Maven uses `-o` and
`*Test,!DuriCareApplicationTests,!*LiveTest` for broad selection. Synthetic services,
localhost HTTP and disposable PostgreSQL only:127.0.0.1:55449,
`duricare_rag_pub_001b_test`, non-superuser/non-bypass test role `gov001_owner`.
Verified retained container ID before starting:
`7797c1fa1c9630648ca45aacce156bde49fe4c54859772b2c3a79a1b70ba4f70`.
No real .env loaded, production database or actual provider contacted.

Four new named cases (all PASS in focused and broad XML):

- `twoExpiredLeasesOnOneSourceMustRecoverIndependently`
- `coherenceStillRejectsRunLeaseMismatchWithoutChangingTheLiveClaim`
- `orphanTraversalCovers101NamespacesAndOtherPublicationThenRevisitsLateWrites`
- `orphanRotationSurvivesStoreRestartAndFailedCleanupAttempts`

`NAMED-TEST-RESULTS.md` and `named-tests.json` list every case/status, including
the initial errors and actual two skips. SKIP: opt-in pristine foundation catalog
capture and opt-in expert browser evidence. DuriCareApplicationTests and live suites
are excluded/NOT RUN. Focused counts, probes and broad counts overlap and are not
summed as unique coverage. Existing BE-002, IOT-003/IOT-004, governance/identity,
Hard Alert and legacy Agent/RAG/fallback/scheduler regressions are included in broad.
Each successful run has the same424 main/test/pom inputs before/after and matches
the actual current source; the unchanged reviewer probes also bind the same424
inputs. Report/docs finalization does not alter those tested inputs. Age injection
is synthetic, not120s/10min wall-clock soak or a real process-kill rehearsal.

## Exact diff and startup compatibility

Full candidate: **37 repository files** against fixed main; F1/F2 delta:
**11 files** relative to original35-file reviewed candidate. Exact lists,
bytes and SHA256: `changed-files.json`, `remediation-files.json`. Full diff:
`candidate.patch`; changes since original review: `remediation.patch`. Hash binding
and whitespace/apply/reverse/reconstruction results are in `diff-validation.json`
and `worktree-binding.json`. These artifacts are generated after this report and
bind the final raw working-tree bytes, including this report. No intentional edit
outside that manifest belongs to this candidate. No application/dependency/CI/
Compose/IoT/legacy consumer change is added by remediation.

All publication default flags remain false: API, worker, activation and governed
reader. Hibernate `validate`; SQL init `never`. Runtime activation/reader opt-in
still fails startup; shipped activation gate always returns false. Worker opt-in
still requires API, exact bridge and explicit verified adapter bindings. No new ENV
variable, public API/DTO, state model, schema table or credential requirement here.
Enabled API accepts the exact A or corrected B catalog; worker requires corrected B.

Bridge remains an explicit separately reviewed SQL operation, never startup DDL.
Corrected SQL/catalog/generator match disposable actual PG catalog and strict repeat.
The superseded pre-review B verifier is not trusted by the corrected bridge; a
target already carrying it needs a separately approved upgrade procedure. Do not
disable preflight or run the script as automatic repair. No real B installation
was authorized or performed by this task.

Rollback/release: retain matching corrected functions/tables/jobs/runs/receipts/
events and a corrected-B-compatible image with controlled flags. The old A enabled
publication API fails on B verifier; the superseded B image is likewise not a
compatible corrected-catalog rollback. No destructive down SQL/function downgrade.
Backup/restore/image rehearsal, target-owner/grants/engine acceptance, real isolated
collection/model/adapters, throughput/backlog/soak, governed consumer Gate A/B and
separate activation acceptance remain release gates. No zero-data-loss, operational
rollback safety or exactly-once external-effect guarantee.

## Task/thesis traceability and next HUMAN review

Record ID `RAG-PUB-001B-REM-20261101`; evidence IDs
`EVD-RAG-PUB-001B-REM-F1`, `EVD-RAG-PUB-001B-REM-F2`,
`EVD-RAG-PUB-001B-REM-REGRESSION` refer respectively to above probes/new named cases
and the fresh broad run. Motivation: independently reproduced recovery deadlock
and orphan starvation. Initial state: exact35-file patch with both reviewer probes
FAIL; current state: implemented/tested as above. Verified: source-bound local
fixture behavior and preserved workspaces. Unresolved: release/provider/operational
acceptance and final independent Docker schema inventory. No production/scientific
conclusion. No Issue/commit/PR reference is invented; branch/base shown above.
This task-local record accompanies the code for review. Canonical dirty docs/thesis
and the immutable approved packet were not edited; docs-main drift is not approval.
`acceptance-evidence.json` refreshes supporting evidence for all66 frozen cases;
full release oracles remain conservatively PARTIAL or NOT RUN.

Proposed later commit: `fix: recover sibling publication leases and rotate orphan cleanup`,
keeping SQL/template/catalog and store/tests coherent. HUMAN reviews the complete
37-file worker candidate and11-file correction before separately authorizing any
stage/commit/push. Another independent review is required to close CHANGES REQUESTED.
Nothing staged, committed, pushed or published by this task.

## Exact repository file manifest

- `DuriCare/docs/knowledge-publication-worker/FRONTEND-HANDOFF.md`
- `DuriCare/docs/knowledge-publication-worker/MIGRATION-RECOVERY-REVIEW.md`
- `DuriCare/docs/knowledge-publication-worker/RAG-PUB-001B-IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/knowledge-publication-worker/RAG-PUB-001B-REMEDIATION-REPORT.md`
- `DuriCare/docs/knowledge-publication-worker/build_worker_fixture.py`
- `DuriCare/docs/knowledge-publication-worker/generate_worker_bridge.py`
- `DuriCare/docs/knowledge-publication-worker/job-run-guard.sql.txt`
- `DuriCare/docs/knowledge-publication-worker/receipt.sql.txt`
- `DuriCare/docs/knowledge-publication-worker/snapshot.sql.txt`
- `DuriCare/docs/knowledge-publication-worker/worker-catalog-query.sql.txt`
- `DuriCare/docs/knowledge-publication-worker/worker-coherence.sql.txt`
- `DuriCare/docs/knowledge-publication-worker/worker-event-guard.sql.txt`
- `DuriCare/docs/knowledge-publication-worker/worker-integration-cases.java.txt`
- `DuriCare/docs/knowledge-publication-worker/worker-recovery-cases.java.txt`
- `DuriCare/docs/knowledge-publication-worker/worker-remediation-cases.java.txt`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/IPublicationWorkerService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationActivationGate.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationConfig.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationEmbeddingPort.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationSchema.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationStartupEnvironment.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationVectorPort.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationWork.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerStore.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerVerification.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/QdrantPublicationVector.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/SpringAiPublicationEmbedding.java`
- `DuriCare/src/main/resources/db/knowledge-publication-worker-catalog.json`
- `DuriCare/src/main/resources/db/knowledge-publication-worker.sql`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationFoundationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationProviderAdaptersTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerMigrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerStartupTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerTest.java`
