# CHAT-CARE-ORCHESTRATION-001 — CI compatibility repair review

Status: local fix tested; awaiting renewed human approval before stage/commit/push. Date 12/12/2026 UTC+7. Branch codex/chat-care-orchestration-001; base 25b21120e8a34954c137eed44ee4eecb8c2385f9.

## Observed failure and cause

GitHub Actions run [48986719782](https://github.com/itzkoi-ctu/duricare-backend/actions/runs/48986719782), job150671797313 failed at Build and run test backend. Real remote counts: 3028 selected, 1 failure, 2 errors, 1183 skips. ApiHistoryApiTest.ownConversationArraysRetainFieldsAndMessageChronologyForAdminAndOwner still expected 8 fields although reviewed CHAT-CARE-1 adds careActions as the ninth. ExpertFoundationTest.expertDirectToolAndCallbackWithTrustedExpertContextReturnSafeRefusal and fallbackPreservesToolContextForOperationalUserAndDeniesExpertAndAnonymous used nameless ToolCallback mocks; the new specialized tool boundary needs their ToolDefinition name. Real Spring tool callbacks always provide that definition.

## Exact repair and preservation

Only two existing test sources change: config/ApiHistoryApiTest.java now expects nine fields and asserts empty careActions arrays for USER and ASSISTANT under both ADMIN/OWNER; identity/ExpertFoundationTest.java now supplies a named getSensorData ToolDefinition to the callback fixture. It explicitly verifies neither call overload executes for EXPERT/anonymous, and the operational fallback preserves the original ToolContext. Metadata reads are allowed; invocation safety assertions remain.

No application Java, authorization policy, API DTO/request/schema, migration, dependency, env, workflow or deployment change. The approved C0-v1 72d4a35f6d092e4fbfcf367f76d96b346d6367dd6ea5d8580252ba7fa7ec5efa is unchanged. Existing production flags and the 15/12 demonstration deployment were not touched. The repair stays on the task-owned branch to update the existing human PR after approval; no new worktree was provisioned, and no other checkout was edited.

## Fresh checks and limitations

- Targeted seven-class run: 79 PASS, 0 failure/error/skip: ExpertFoundationTest(6), ApiHistoryApiTest(11), CarePlanPreparationCallbackTest(12), CareActionConversationTest(12), CareActionProjectionTest(8), CarePreparationInputTest(27), ConversationApiTest(3).
- Full CI-equivalent test selection: **1845 PASS / 1183 SKIP / 0 FAIL / 0 ERROR**, 3028 selected. Offline `mvn -o -Dtest=!DuriCareApplicationTests test`. Full log ci-suite-r1.log. Skips are reported, not passed; no separate PostgreSQL URL was configured, matching the absence of integration DB configuration in CI.
- Java architecture guard PASS; diff check PASS. No test exclusion, reduced assertion or workflow bypass was added to make this pass. Existing explicit application-context exclusion is copied from the existing CI command.
- Tests use fake provider/transport configuration and existing synthetic fixtures. No real model/production DB/MQTT/Telegram or deployment was invoked. Local test phase passed; remote CI rerun and Maven verify/package remain unverified until the approved repair is pushed and CI executes.

The prior 559 affected-cohort result remains historical. It missed these two legacy classes; the full CI-selection rerun now covers them. Counts overlap the targeted run and must not be added together.

## Thesis traceability

Evidence ID EVD-CHAT-CARE-CI-REPAIR-20261212. Motivation: reconcile legacy authorization/history fixtures with the approved additive chat-care contract. Initial source: published candidate 25b2112, real failed CI linked above. Decision: repair stale test doubles/assertions rather than relax production authorization or remove the additive field. Implemented: two test fixture changes. Tested: counts and named methods above. Verified scope: local synthetic test/MockMvc behavior only. Unresolved: remote green CI, package/release/live checks. No academic performance, agronomic quality or field-validity conclusion follows.

DOCS_ROOT E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123, DOCS_REVISION8a3115ee23976b13f48b54662ed18940917a8d4f; all eleven approved shared inputs including thesis/FEATURE_LOG.md and thesis/evidence/README.md were reloaded from immutable git blobs and hash-verified in DOCS-BINDING.json. Dirty shared docs remain unchanged. This task-local traceability record is included in the exact review diff; no future commit/PR identifier is invented.
