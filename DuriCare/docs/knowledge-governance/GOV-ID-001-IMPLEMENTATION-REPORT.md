# GOV-ID-001 implementation report

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Later integration and deployment update — 2026-10-29

BE PR #17 and FE PR #6 are merged; the human confirms GOV-ID-001 and FE-GOV-002
deployed. See [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md) for
verified Git revisions, evidence limits and remaining FE P2 follow-up. This
supersedes the historical awaiting-review/commit/PR status below. Original test
results are retained and were not rerun; no independent runtime acceptance is
claimed. The current documentation follow-up remains unpublished.

Date: 2026-10-28, Asia/Bangkok. Owner: CODEX_BE. Status: GOV-ID-001 READY FOR HUMAN REVIEW.

## Result and source scope

The additive identity contract is present: `UserSummary(Long id, String email,
Role role, Long farmId)` maps `user.getId()`. This production edit was **already
present at task entry** and was preserved byte-for-byte. This task completed
mapping, exact response-shape, persisted HTTP/session/ownership tests and fresh
evidence. No additional production-code, endpoint, JWT claim, entity, schema,
configuration or dependency change was necessary for GOV-ID-001.

`POST /api/auth/login` returns `{accessToken,user:{id,email,role,farmId}}`;
`GET /api/auth/me` returns `{id,email,role,farmId}`. Both IDs match the persisted
`app_user.id` for ADMIN, OWNER and EXPERT. Refresh remains `{accessToken}` only.
Existing null farm fields, cookies, CSRF, rotation/reuse revocation, generic errors,
no-store headers, disabled/stale scope handling and server ownership are covered.
There is no `userId` alias or source capability flag. Request identity cannot
choose the actor: unknown auth-login fields retain the existing ignore behavior;
governance rejects unknown identity fields, and identity query parameters cannot
override the authenticated account.

Human authorization: “ok in the same worktre”, following the explicit question
to implement the referenced GOV-ID-001 prompt. Worktree remains
`E:/CTU/LuanVan/duricare-worktrees/gov-002-review-workflow`, branch
`be/GOV-002-review-workflow`, fixed HEAD
`d986b69a47c79c460a1739649223eaaed94f0c79`. No new branch/worktree was provisioned.
No remote Issue was created. Commit/PR for this delta: not available.

Connected GitHub MCP `get_commit(main,detail=none)` freshly resolved backend
`d986b69a47c79c460a1739649223eaaed94f0c79`, frontend
`2f9aaba9b28d3d4af99a8a55095636e07dafd5c3` and shared docs
`3903e3a3adc3e5a7dd74583012bdda32c618b995`; no drift from the GOV-002 record.
Observation time and authorization are in `target/gov-id-001/entry.json`.
The approved packet was explicitly loaded from
`target/gov-002/approved-docs` and its 11 files checked against the recorded
hashes and immutable docs Git blobs. Governance v1.1 and K01–K46 canonical
hashes also match: 13 checks PASS. API_SCHEMAS was inspected at the same docs
revision. Workspace baseline policy, applicable AGENTS and DuriCare/SKILL loaded.
Latest docs main was not treated as independent contract approval. The invoked
identity addendum supplies this narrowly authorized response contract.

## Verified formatter recovery

Entry contained 187 changed/new files, including a later formatter pass over
the prior review candidate and unrelated baseline files. A complete snapshot of
those changes is retained under `target/gov-id-001/entry-files`. Human explicitly
authorized: “Restore verified formatter changes and continue”. Restored 162
source/test/SQL files only where changes were whitespace/comment formatting;
prior candidate files were reconstructed and SHA-256 matched against the old
complete patch/manifest; unrelated files restored from pinned HEAD. This repairs
SQL operators split into invalid `- >` tokens. Identity code and current docs
were preserved. No original/protected-worktree file was restored or cleaned.
Exact paths/hashes/method: `formatter-restoration.json`. The identity test delta
is separate from these authorized recovery operations.

## Actual verification

**Broad: 739 selected / 732 PASS / 0 FAIL / 0 ERROR / 7 SKIP**, 94 suites. **292 PostgreSQL-backed PASS**, 440 other PASS. Focused: **99 PASS / 0 FAIL / 0 ERROR / 0 SKIP**, 10 suites. New identity cases: 3 mapping + 14 real HTTP = **17 PASS**. Fresh compile, test compile, package and Boot repackage PASS.

Focused command, from the Maven project:

```powershell
& ./Run-Gov002Tests.ps1 -Tests 'UserSummaryTest,AuthEndpointsTest,JwtServiceTest,RefreshTokenRotationTest,FarmAuthorizationTest,GovernanceIdentityIntegrationTest,KnowledgeDraftIntegrationTest,KnowledgeSubmissionIntegrationTest,KnowledgeReviewIntegrationTest,KnowledgeDecisionIntegrationTest' -Run identity-focused-03
```

Broad command:

```powershell
& ./Run-Gov002Tests.ps1 -Tests '*Test,!DuriCareApplicationTests' -Run identity-offline-04 -Goal verify
```

| Suite | Selected | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| AdminSeedRunnerTest | 3 | 0 | 0 | 0 |
| AgentFarmScopingTest | 5 | 0 | 0 | 0 |
| AuthEndpointsTest | 4 | 0 | 0 | 0 |
| ExpertFoundationTest | 6 | 0 | 0 | 0 |
| FarmAuthorizationTest | 7 | 0 | 0 | 0 |
| JwtServiceTest | 4 | 0 | 0 | 0 |
| RefreshTokenRotationTest | 3 | 0 | 0 | 0 |
| ScopedRepositoryTest | 3 | 0 | 0 | 0 |
| SecurityConfigTest | 4 | 0 | 0 | 0 |
| UserSummaryTest | 3 | 0 | 0 | 0 |
| GovernanceIdentityIntegrationTest | 14 | 0 | 0 | 0 |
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


Named per-case outcomes and attempts are retained in `test-results.json`.
The old GOV-002 `final-offline-03` totals are historical and are not added to
this run. Initial 21-case auth/mapping unit run passed. Restricted HTTP attempt
could not open loopback sockets; rerun used authorized local socket access.
First HTTP attempt with sockets passed 12/14; two test expectations compared
in-memory nanoseconds with persisted PostgreSQL microseconds. Tests now compare
persisted snapshots before and after cloning; no production behavior or
ownership/state/version/audit assertion was relaxed.

**SKIP (opt-in flags disabled):**

- AgentToolDiagnosticsLiveTest.compareAskAndStructuredAssessmentWithTheSameRegisteredClients — Environment variable [DURICARE_LIVE_DIAGNOSTIC] with value [false] does not match regular expression [true]
- HardAlertRuleEngineLiveTest.repeatedViolationCreatesOneRowAndOneNotificationThenRecoveryResolvesIt — Environment variable [DURICARE_LIVE_DB_TEST] with value [false] does not match regular expression [true]
- IotLabLiveTest.authenticatesAndFetchesOneReadOnlySmallPage — Environment variable [IOTLAB_LIVE_TEST] with value [false] does not match regular expression [true]
- IotLabRecoveryLiveTest.recoversRealStreamsAndReconcilesPlatformCountsThroughAuthenticatedHttp — Environment variable [IOTLAB_RECOVERY_LIVE_TEST] with value [false] does not match regular expression [true]
- IotLabTimeWindowDiagnosticLiveTest.comparesFractionPrecisionAndMillisecondShiftControls — Environment variable [IOTLAB_LIVE_TEST] with value [false] does not match regular expression [true]
- IotLabTimeWindowDiagnosticLiveTest.comparesBatchAndSingleStreamResponseShapeWithoutChangingParser — Environment variable [IOTLAB_LIVE_TEST] with value [false] does not match regular expression [true]
- ExpertPhase1AIntegrationTest.browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled — explicit browser fixture opt-in disabled

NOT RUN: ID09 and frontend portion of ID11; K39–K44; real frontend/backend
browser integration; unisolated `DuriCareApplicationTests`; production/shared
database operations, deployed HTTP, backup/restore and exact old-image rollback;
real MQTT/IoTLab/Telegram/Qdrant/embedding/LLM calls; publication/RAG ingestion.
No frontend PASS is inferred from backend or mocks.

Environment: cached Maven offline, Java 17, PostgreSQL 17.11, existing owned
`duricare-gov002-test-15465`, loopback port 15465, database
`duricare_gov002_test`. Synthetic accounts/passwords and unique test schemas only;
no `.env` loaded. TestDatabaseGuard rejects development/shared datasource identity.
The real HTTP app uses `ddl-auto=validate`, SQL init `never`, explicit model
fixtures and disposable expansion; safety customizer remains real. Transports/
external clients are mocked, ingestion disabled. Source identity metadata and
scoped writer default false; no scoped switch or deployment operation executed.
New HTTP tests verify zero external processing after each case. All six workflow
tables are compared after denied mutations; successful actions reconcile owner,
submitted actor, immutable snapshots and atomic audit actions against the DB.
The PENDING ownership case uses an explicitly synthetic historical-contributor
fixture; suspension uses the existing real administrator HTTP transition.

Cleanup PASS: the owned disposable database reported duricare_gov002_test and zero test schemas after all suites. Stopped only duricare-gov002-test-15465, the container started for this task; volumes and evidence retained. No shared or production database/service was changed.

## Files, complete diff and preservation

Complete candidate: **47 files**. Identity-specific review paths and all task entry recovery paths are separately identified in the manifests.

| State | Repository path |
| --- | --- |
| NEW | DuriCare/Run-Gov002Tests.ps1 |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-DB-PREFLIGHT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-FRONTEND-HANDOFF.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-IDENTITY-ACCEPTANCE.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-IDENTITY-ADDENDUM.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-IDENTITY-FRONTEND-HANDOFF.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-IDENTITY-IMPLEMENTATION-PROMPT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-IMPLEMENTATION-REPORT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-K01-K46-EVIDENCE.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-ROLLOUT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-THESIS-RECORD.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-002-task-baseline.json |
| NEW | DuriCare/docs/knowledge-governance/GOV-ID-001-IMPLEMENTATION-REPORT.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-ID-001-SHARED-DOCS-SYNC.md |
| NEW | DuriCare/docs/knowledge-governance/GOV-ID-001-THESIS-RECORD.md |
| MODIFIED | DuriCare/docs/knowledge-governance/README.md |
| MODIFIED | DuriCare/src/main/java/ctu/project/DuriCare/auth/UserSummary.java |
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
| MODIFIED | DuriCare/src/test/java/ctu/project/DuriCare/auth/AuthEndpointsTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/auth/UserSummaryTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceHttpFixture.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceIdentityIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceStartupIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowAccessTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowMigrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDecisionIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewIntegrationTest.java |
| NEW | DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeSubmissionIntegrationTest.java |

Full candidate: `target/gov-id-001/candidate.patch` and `changed-files.json`;
identity addendum against the reviewed 35-file candidate:
`identity-vs-reviewed.patch` / `identity-vs-reviewed-files.json`;
actual edits since this task entry:
`task-entry-delta.patch` / `task-entry-delta-files.json`.
Hashes and validation results: `validation.json` and `deliverable-hashes.json`.
Historical GOV-002 patches/manifests/reports are retained and not repointed.
Test-generated verification outputs are archived separately; tracked fixture
content is restored only if changed by this run and entry bytes are available.

PASS: git diff --check; complete candidate parses; reverse --check passes in the worktree with --ignore-whitespace for mixed LF/CRLF, and an additional exact reverse --check passes against canonical LF copies without ignoring whitespace. No source line endings were changed for verification. New-file whitespace/conflict checks, staged state empty, packaged validate/never and false source flags, and no deployment/CI/entity/dependency delta also pass. All prior Governance implementation/test/SQL source files equal the old reviewed hashes. Exact hashes and results are in validation.json.

- E:\CTU\LuanVan\duricare-backend: STAGED CONTENT PRESERVED; RAW INDEX BYTES CHANGED (CAUSE UNKNOWN); 909 entry files checked; HEAD/index/staged preserved=True/False/True; staged entries=41; changed paths=[].
- E:\CTU\LuanVan\duricare-frontend: PASS; 537 entry files checked; HEAD/index/staged preserved=True/True/True; staged entries=0; changed paths=[].
- E:\CTU\LuanVan\docs\ai: PASS; 29 entry files checked; HEAD/index/staged preserved=True/True/True; staged entries=0; changed paths=[].
- E:\CTU\LuanVan\duricare-worktrees\iot-004-source-identity: PASS; 974 entry files checked; HEAD/index/staged preserved=True/True/True; staged entries=0; changed paths=[].
- E:\CTU\LuanVan\duricare-worktrees\fe-003-admin-knowledge-edit: PASS; 540 entry files checked; HEAD/index/staged preserved=True/True/True; staged entries=0; changed paths=[].
- E:\CTU\LuanVan\duricare-worktrees\fe-governance-review: OUTSIDE-TASK CHANGE OBSERVED; PRESERVED; 553 entry files checked; HEAD/index/staged preserved=True/True/True; staged entries=0; changed paths=['scripts/verify-governance-review-logic.mjs', 'src/hooks/useKnowledgeSourceDetail.ts', 'src/pages/KnowledgeSourceDetailPage.tsx', 'src/utils/governanceAuth.ts'].

Protection is compared with this addendum's entry, not an earlier historical state. The IOT-004 rendered SQL pre-existed at entry and was not changed. The original raw-index hash changed during this run; its cause is UNKNOWN. Original source files and staged contents/modes (41 entries) match entry. No original index repair or protected-workspace write was issued by this task. Concurrent frontend edits are outside this backend candidate and were left untouched.

## Compatibility, rollout and remaining gates

Older consumers can ignore additive `id`; the finalized frontend must verify
real login and `/me`, compare positive safe numeric `user.id` with ownerUserId
and fail safely when identity is missing/invalid. Do not infer ownership from
email/display name/profile/farm/role. Do not silently retry pending mutations.
See identity FE handoff. No frontend files or task messages were changed/sent.

The identity delta needs **no SQL**. Existing GOV-002 expansion remains a separate
release gate: exact target/preflight/grants, authorized migration, representative
backup/restore rehearsal and effective migration-before-deploy ordering, or a
human-verified deployment hold before merge. Existing automatic CI/CD was not
changed. No production-readiness, deployment or zero-data-loss claim is made.
Image rollback does not undo the Governance schema; retain immutable rows/guards
and use the separately reviewed compatible-image/forward-fix procedure. Reverting
the additive field alone requires coordinating FE safe-failure behavior and no
database rollback.

Proposed review decomposition: existing GOV-002 workflow/migration plus original
tests; separate GOV-ID-001 UserSummary/auth/identity tests; documentation/evidence
handoff. Keep the migration ordering gate coordinated across any human-created
PRs. Nothing staged, committed, pushed, published or deployed by this task.
Awaiting human review of the exact candidate and identity delta.
