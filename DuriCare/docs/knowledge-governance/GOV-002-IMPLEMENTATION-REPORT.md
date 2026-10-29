# GOV-002 implementation report

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Later integration and deployment update — 2026-10-29

GOV-002 and GOV-ID-001 are integrated in backend PR #17; FE-GOV-002 in PR #6.
The human reports GOV-ID-001 and FE-GOV-002 deployed. See [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md)
for exact revisions, the previously executed test-project migration and remaining
FE callback/integration evidence gaps. The original readiness and unavailable
Git/deployment statements below are historical. No tests or operational actions
were rerun for this documentation update; production acceptance is not inferred.

## Backend implementation verification — 2026-10-28

GOV-ID-001 backend verified in this local candidate: focused 99 PASS; broad
739 selected / 732 PASS / 0 FAIL / 0 ERROR / 7 SKIP.
The pre-existing UserSummary id mapping was preserved. Fresh real loopback HTTP
login and /me for ADMIN, OWNER and EXPERT match persisted app_user IDs; refresh
is token-only. This does not establish frontend integration or remote deployment.
FE should consume user.id **only after verifying the real finalized response**
from its intended backend, compare it to ownerUserId, and fail safely when absent.
ID09/frontend ID11/K39–K44 remain NOT RUN here. No frontend files or task messages
changed. See [implementation report](GOV-ID-001-IMPLEMENTATION-REPORT.md) and
[named acceptance](GOV-002-IDENTITY-ACCEPTANCE.md). Original Governance v1.1 remains unchanged.

GOV-002 READY FOR HUMAN REVIEW

Date: 2026-10-27, Asia/Bangkok. CODEX_BE completed Governance 1B-2 through 1B-4 in the authorized isolated worktree. This is code-review readiness; migration, merge, frontend acceptance and production release remain separate gates. GOV-002 did not stage, commit, push, create a PR, merge, deploy or update a Project.

## Baseline and contract

Connected GitHub MCP get_commit(main) resolved backend d986b69a47c79c460a1739649223eaaed94f0c79, frontend 2f9aaba9b28d3d4af99a8a55095636e07dafd5c3 and docs 3903e3a3adc3e5a7dd74583012bdda32c618b995. Backend base remained fixed at d986b69 throughout, branch be/GOV-002-review-workflow, path E:/CTU/LuanVan/duricare-worktrees/gov-002-review-workflow. Compared with earlier fa5c1306, current main includes IOT-004 and explicit source-identity defaults; no Governance contract change was introduced.

The task-context approved docs packet is 3903e3a3. Required guides/workflow/thesis files were loaded from immutable Git objects into task-owned evidence, without editing the dirty docs checkout. Governance functional approval is separate: contract v1.1 in GOV-001 bfe8492917c10a441059e2f4562f6844c58b86b0 has canonical LF SHA-256 ab6e8271cee5dd4100e69eb69cb58d8712c226889b20596a09aee30591a045be, identical in the selected backend base. Working CRLF and canonical Git-blob hashes are both recorded. HUMAN's GOV-002 attachment a6ebd456-cddd-45d4-ac3b-384ee5bfe8ee sections 1–4 authorize implementation against that existing contract. Latest main was not treated as new contract approval. See GOV-002-task-baseline.json and target/gov-002/task-baseline.json. Antigravity must load the same record; no other task was messaged.

## Actual implementation

| Package | Completed behavior | Evidence |
|---|---|---|
| A / 1B-2 | Submission validation; server actor/time/DURI-1B-v1; SUBMITTED withdrawal; immutable submitted metadata/chunks; latest-terminal-only sequential new DRAFT with ancestry and stable logical chunk IDs; stale/repeated rejection; atomic audit | K10–K16 HTTP/DB, K01–K09 retained. Initial checkpoint 33 PASS |
| B / 1B-3 | ADMIN queue/candidates with repository filtering and scoped totals; eligible non-self VERIFIED/enabled reviewer assignment; IN_REVIEW; scoped reviewer queue/snapshot; fresh reassignment with REPLACED history; cancellation on IN_REVIEW withdrawal; access revocation | K17–K24. Initial checkpoint 15 PASS; final includes disabled/suspended candidates, exact DB totals, concurrent assign/reassign and one-version increment |
| C / 1B-4 | Current assigned enabled VERIFIED EXPERT decisions APPROVED/CHANGES_REQUESTED/REJECTED; both versions; reason/checks/conflict/tier/rationale/policy/comment validation; immutable decision; atomic outcome/completion/audit; completed snapshot access | K25–K38; controlled suspension/disable orderings; decision/reassign/withdraw races; audit-failure rollback; zero provider calls; system identity rejection |
| Readiness | Explicit two-table migration, trusted catalog verification, read-only preflight, RLS/effective privilege checks, immutable/deferred integrity guards, full-model validate startup, operator/frontend/thesis handoff | Fresh PostgreSQL, real isolated application HTTP and full offline regressions |

No publication API/job, embedding/Qdrant write, automatic URL fetch, document upload/download, generated professional decision, frontend, RAG ranking, IoT rule, scheduler, Hard Alert, authentication/refresh/CSRF or farm-scoping change was introduced. APPROVED means professional review under DURI-1B-v1, not PUBLISHED or scientifically validated.

## API and authorization compatibility

Eleven new routes follow v1.1; the six existing source/draft/history APIs retain their routes and request semantics. GOV-002-FRONTEND-HANDOFF.md lists all paths, DTOs, roles, versions, Locations and errors. Reassignment follows the exact approved request: revision version plus activeAssignmentId. No unapproved assignmentVersion request field was added; the assignment row is locked/versioned internally. Decisions require both revision version and assignmentVersion.

ADMIN coordinates and reads, but cannot decide or edit/withdraw another owner's draft. Wrong role/status is 403; private/unassigned resources are 404. Disabled/stale-token accounts retain 401 authentication; a request authenticated before a concurrent disable is refreshed under lock and can receive 403. Replaced/cancelled reviewers lose assignment access; eligible completed reviewers can read only their decided snapshot. Counts/candidates are repository-filtered; lookups expose no account email/password. Existing safe validation/version/body-limit/503 envelopes are reused. Unknown fields and invalid enums are rejected without echoing rejected values.

## Concurrency, snapshot and audit integrity

Real Spring transactions acquire relevant account SHARE locks in increasing ID order, profile WRITE locks in increasing profile ID order, then source, revision and assignment. SHARE interoperates with the unchanged integrated profile-first status UPDATE guard's account SHARE. Accounts/profiles are refreshed after locking; existing ExpertAuthorization remains authoritative. No provider/network call occurs inside a governance transaction.

Version/state/assignment are checked under locks. Source locking serializes revision creation. Reassignment increments revision version once even with a fixed Clock. Tested competing mutations yield one valid change with matching audit; an injected audit failure rolls back decision, revision outcome and assignment completion. Explicit system identities are rejected before persistence.

Original GOV-001 metadata/chunk snapshot and audit guards remain unchanged. New decision rows reject UPDATE/DELETE/TRUNCATE; assignment identity/closed history is immutable. Deferred checks require assignment creation/completion/cancellation, corresponding audit and decision/revision outcome to agree at commit. New revisions copy content/logical IDs, never assignments or decisions. Repeated expansion after a completed review compares hashes of all nine account/Expert/Governance tables and exact decision readback. These are synthetic fixture results, not every deployment/interleaving or a production performance claim.

## Migration and startup

src/main/resources/db/knowledge-gov002.sql adds knowledge_review_assignment and knowledge_review_decision: 26 columns, 18 catalog constraints including two deferred constraint triggers, 13 indexes, six triggers and three guard functions. It verifies SQL-owned active-assignment uniqueness, unique decision assignment/revision, restrictive composite FKs, validation checks, immutable history, RLS and exact catalog definitions/security metadata. New UUID tables add no sequences. Unknown/conflicting objects abort; historical rows and incompatible constraints/functions are never silently rewritten/replaced. GOV-001/Expert/IOT SQL and application.yml remain unchanged in Git.

Readiness verifies the verifier's body/security metadata before invocation; drift returns module-local 503 without repair. Privilege checks include direct/inherited/SET ROLE-only membership, function execution and PostgreSQL 17 MAINTAIN. Three failing disposable regressions reproduced gaps in the first verifier; the corrected version rejects them atomically. Actual platform roles/grants and a hostile privileged DBA remain outside fixture assurances.

Startup remains Hibernate validate / SQL init never with the real global automatic-DDL guard. Before expansion, full-model validation fails without catalog mutation; after explicit expansion it validates; unsafe update override rejects. New workflow HTTP suites prepare synthetic schemas explicitly, then start the actual application with validate and the real guard. Existing historical Hibernate-first regression fixtures mock the guard only in test scope. Prior unrelated privacy initializers retain their startup SQL; no claim of zero startup SQL is made.

knowledge-gov002-preflight.sql and GOV-002-DB-PREFLIGHT.md provide bounded read-only schema/constraint/index/trigger/function/role/state/lock diagnostics without document/account-secret export. Missing visibility, truncation, timeout or drift is UNKNOWN/NO-GO. GOV-002-ROLLOUT.md requires target-shaped backup/restore and exact old-image rehearsal, exact rendered SQL/checksum and target/operator/window approval, quiesced writers, explicit expansion and validation before deployment.

Existing main-triggered deployment has no explicit SQL migration stage. HUMAN must verify expansion before merge or independently verify an effective deployment hold. No hold, real preflight or real migration was executed here. Before commit, migration errors require immediate ROLLBACK/connection close. After expansion retain all history/tables and use a rehearsed compatible image or reviewed forward fix; no destructive down migration exists. Exact old-image behavior, target volume/locks/grants, restore and production release remain NOT RUN/UNKNOWN. Image rollback does not undo SQL. IOT source identity flags remain false and scoped switch remains prohibited.

## Definitive tests

Command from DuriCare: `& ./Run-Gov002Tests.ps1 -Tests '*Test,!DuriCareApplicationTests' -Run final-offline-03 -Goal verify`.

**722 selected / 715 PASS / 0 FAIL / 0 ERROR / 7 SKIP**, 92 suites. PostgreSQL-backed PASS: **278**; other unit/mock/local-HTTP PASS: **437**. Compile, package and Boot repackage PASS. Logs/fresh XML: target/gov-002/final-offline-03.

Environment: Java 17.0.12, Maven 3.9.10, PostgreSQL 17.11 in disposable duricare-gov002-test-15465, loopback 15465 / duricare_gov002_test. Fixture role gov001_owner is not superuser; CREATEROLE supports existing role-inheritance tests and is not a production runtime-role recommendation. No .env/production credentials were loaded. TestDatabaseGuard enforces a separate datasource; development URL is an unused loopback placeholder. Providers are mocks/local fixtures and live gates are false.

| Governance suite | Selected | FAIL | ERROR | SKIP |
|---|---:|---:|---:|---:|
| GovernanceMigrationTest | 66 | 0 | 0 | 0 |
| GovernanceStartupIntegrationTest | 3 | 0 | 0 | 0 |
| GovernanceValidationTest | 6 | 0 | 0 | 0 |
| GovernanceWorkflowAccessTest | 2 | 0 | 0 | 0 |
| GovernanceWorkflowMigrationTest | 19 | 0 | 0 | 0 |
| KnowledgeDecisionIntegrationTest | 28 | 0 | 0 | 0 |
| KnowledgeDraftIntegrationTest | 20 | 0 | 0 | 0 |
| KnowledgeHibernateMigrationTest | 1 | 0 | 0 | 0 |
| KnowledgeReviewIntegrationTest | 9 | 0 | 0 | 0 |
| KnowledgeSubmissionIntegrationTest | 7 | 0 | 0 | 0 |


Named cases and every suite/skip are in target/gov-002/test-results.json; K01–K46 mapping is in GOV-002-K01-K46-EVIDENCE.md. BE-002, IOT-003/004, Expert 1A, authentication/farm/tool authorization, legacy RAG/fallback and scheduler tests were rerun. Historical results are not fresh evidence. Expected final skips:

- AgentToolDiagnosticsLiveTest.compareAskAndStructuredAssessmentWithTheSameRegisteredClients — Environment variable [DURICARE_LIVE_DIAGNOSTIC] with value [false] does not match regular expression [true]
- HardAlertRuleEngineLiveTest.repeatedViolationCreatesOneRowAndOneNotificationThenRecoveryResolvesIt — Environment variable [DURICARE_LIVE_DB_TEST] with value [false] does not match regular expression [true]
- IotLabLiveTest.authenticatesAndFetchesOneReadOnlySmallPage — Environment variable [IOTLAB_LIVE_TEST] with value [false] does not match regular expression [true]
- IotLabRecoveryLiveTest.recoversRealStreamsAndReconcilesPlatformCountsThroughAuthenticatedHttp — Environment variable [IOTLAB_RECOVERY_LIVE_TEST] with value [false] does not match regular expression [true]
- IotLabTimeWindowDiagnosticLiveTest.comparesFractionPrecisionAndMillisecondShiftControls — Environment variable [IOTLAB_LIVE_TEST] with value [false] does not match regular expression [true]
- IotLabTimeWindowDiagnosticLiveTest.comparesBatchAndSingleStreamResponseShapeWithoutChangingParser — Environment variable [IOTLAB_LIVE_TEST] with value [false] does not match regular expression [true]
- ExpertPhase1AIntegrationTest.browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled — EXPERT browser opt-in false; backend fixtures still ran

NOT RUN: DuriCareApplicationTests (unisolated startup; real isolated workflow HTTP is tested); frontend/browser K39–K44; production/development preflight/migration/deployment; target-shaped restore/exact older-image rollback; real IoTLab/MQTT/Telegram/Qdrant/embedding/model calls; governed publication.

Failed/superseded attempts remain in the ledger and are not summed: restricted loopback access; incomplete synthetic submission fixture; corrected verifier-string/startup-harness mistakes; formatter-caused SQL failures; three deliberately reproduced privilege-parity failures and a corrected SQL role-alias ambiguity. Earlier broad runs 716/717 selected passed before the final privacy additions; final-offline-03 alone supplies definitive totals.

## Formatter recovery and protected workspaces

An external IDE formatting operation affected 175 task-worktree files around 20:11 and broke SQL operators/function bodies. It was not invoked by this task. The complete snapshot/diff is retained under target/gov-002/unexpected-formatting. HUMAN explicitly answered “Yes—restore formatter changes and continue”. Exactly 146 unrelated tracked files were restored to the pinned task base; unchanged GOV-001 formatting was retained; task SQL guard definitions/operators were recovered and freshly tested. Source and build copies had both been formatted, so no unchanged old binary is claimed. No reset/clean/stash/index operation or protected-checkout cleanup was used. Dollar-quoted SQL/catalog body hashes must not be casually auto-formatted.

- E:\CTU\LuanVan\duricare-backend: STAGED CONTENT PRESERVED; RAW INDEX BYTES CHANGED; 909 files checked; changed paths []; HEAD preserved=True, raw index preserved=False, staged patch preserved=True; staged entries 41.
- E:\CTU\LuanVan\duricare-frontend: PASS; 537 files checked; changed paths []; HEAD preserved=True, raw index preserved=True, staged patch preserved=True; staged entries 0.
- E:\CTU\LuanVan\docs\ai: PASS; 29 files checked; changed paths []; HEAD preserved=True, raw index preserved=True, staged patch preserved=True; staged entries 0.
- E:\CTU\LuanVan\duricare-worktrees\iot-004-source-identity: EXTERNAL SQL RENDER OBSERVED; PRESERVED AS FOUND; 974 files checked; changed paths ['DuriCare/src/main/resources/db/iot-004-expand.sql']; HEAD preserved=True, raw index preserved=True, staged patch preserved=True; staged entries 0.

Original backend feature/expert-role retains its 41 staged entries. All other IOT-004 delivered artifacts match their recorded hashes; an external edit to its expansion working file replaced __SCHEMA__ with public and removed the final newline. That file was not written or restored by GOV-002, and a read-only copy/diff is retained under target/gov-002/protected-external-changes. Original backend staged contents/modes and all 41 entries match the entry patch; raw index bytes changed, so byte-identical index preservation is explicitly NOT claimed. No original-checkout index write was issued by this task. Frontend/dirty docs were not edited; separate FE-003 and protected 73dc/ebc8 contents were not accessed/reused. Only the authorized task branch/worktree and disposable DB were provisioned. Task-generated verification outputs were archived in ignored evidence; tracked fixture outputs restored to this task's base.

The final candidate contains 35 files (8 modified, 27 new). `git diff --check`, full patch parsing and reverse-application checks PASS. New-file whitespace/conflict checks and high-confidence secret-pattern review have no findings. Packaged SQL matches reviewed source after newline normalization; validate/never defaults and the real guard class are present in the JAR. Exact hashes are in validation.json and deliverable-hashes.json.

Cleanup: successful tests removed their own schemas. Six early failed-startup fixture schemas were identified in the verified disposable database, validated against the task-owned name pattern and removed. Remaining test schemas: 0. Only duricare-gov002-test-15465 was stopped; its volume/evidence were retained, and no real database or other service was touched. See target/gov-002/cleanup.json.

## Delivery, limits and human gates

DuriCare/target/gov-002 contains candidate.patch, changed-files.json (exact absolute/repository paths, sizes, SHA-256), validation.json, deliverable-hashes.json, test-results.json, baseline/acceptance/protected snapshots, HTTP/DB evidence and earlier attempts. Raw ignored evidence is not retained by a future source commit; preserve approved sanitized copies before cleanup. Supporting documents: GOV-002-FRONTEND-HANDOFF.md, GOV-002-DB-PREFLIGHT.md, GOV-002-ROLLOUT.md, GOV-002-THESIS-RECORD.md and GOV-002-task-baseline.json.

Remaining gates: HUMAN exact-diff/code acceptance; Antigravity/browser/integration K39–K44; actual target/roles/grants/volume/backup/restore and older-image rehearsal; separately approved SQL/operator/window and rollout validation; migration-before-deployment ordering before merge. No backend publication/RAG feature is implied.

Recommended HUMAN decomposition: (1) cohesive workflow entities/services/controllers/DTOs plus explicit migration/readiness; (2) acceptance/concurrency/startup/privacy/regression tests and offline runner; (3) reviewed operator/frontend/thesis/evidence documentation. Coordinate schema/application ordering even if commits are separated. This task creates no commit or PR; exact-diff review must precede separate stage/commit/push authorization.

## Exact changed/new files

| State | Repository path |
|---|---|
| NEW | DuriCare/Run-Gov002Tests.ps1 |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-DB-PREFLIGHT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-FRONTEND-HANDOFF.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-IMPLEMENTATION-REPORT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-K01-K46-EVIDENCE.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-ROLLOUT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-THESIS-RECORD.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-task-baseline.json |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/AssignmentStatus.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceAccountRepository.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceDtos.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceHttpAdvice.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceValidation.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowAccess.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowSchema.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/IKnowledgeDraftService.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/IKnowledgeReviewService.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeAssignmentRepository.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDecisionRepository.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDraftController.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDraftService.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewAssignment.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewController.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewDecision.java |
| NEW | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewService.java |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeRevisionRepository.java |
| NEW | DuriCare/src/main/resources/db/knowledge-gov002-preflight.sql |
| NEW | DuriCare/src/main/resources/db/knowledge-gov002.sql |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceHttpFixture.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceStartupIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowAccessTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowMigrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDecisionIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeSubmissionIntegrationTest.java |
