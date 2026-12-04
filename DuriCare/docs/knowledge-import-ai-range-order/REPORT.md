# KIA-RANGE-ORDER — IMPLEMENTATION READY FOR HUMAN REVIEW

Date: 2026-12-04, Asia/Bangkok. Branch `codex/knowledge-import-ai-range-order`; base `3709aded31455516a60a2f658b0f1f12447298c3` (main after PR57).
Workspace: the same clean, explicitly authorized task-owned diagnostic worktree. No new worktree was provisioned. Separate branch was created after verifying the old reviewed tree and main were identical. The old diagnostic branch and sealed packets are preserved.
Shared docs: `E:\CTU\LuanVan\duricare-worktrees\docs-rag-origin-chat-quality-20261123`, immutable `8a3115ee23976b13f48b54662ed18940917a8d4f`. All11 approved blobs reloaded/hash-verified; dirty shared checkout not edited.

## Confirmed failure and limits

The user-triggered DeepSeek job `7a06dc34-9648-4e55-90a5-2b7b398502d4` failed BLOCK_RANGE_ORDER on both the initial and sole repair response. The backend was running release47277921039 with the new diagnostic code; the provider slot was released and transient content scrubbed. This readback is historical live evidence, not a provider call made by this patch.
The failed check is `lo > hi || lo <= previousLast`: reverse ranges, out-of-order suggestions, overlaps, repeated blocks and inclusive shared endpoints all reject. The exact raw subtype cannot be recovered after scrubbing. No claim that decoding, connectivity, capacity or numeric token limits caused this particular rejection.
The active system prose said ranges must be continuous but did not explicitly state the global ordering/disjointness invariant. A JSON-schema comment mentioned semantic validation, while the repair only said the required JSON schema failed. This is a directly inspected instruction gap consistent with the rejection, not proof that it is the only cause of model noncompliance.

## Exact fix and compatibility

Only2 production files change: knowledge-import-ai-system.txt and AiPolicy.messages. The prompt explicitly uses supplied array order, inclusive ranges, ascending disjoint suggestions, no shared endpoints or repeated blocks, and one combined suggestion when multiple ideas share an indivisible block. Gaps are allowed; required conditions remain in the selected range. Source-position examples illustrate valid adjacency, overlap and reverse order without inventing actual IDs.
The constant repair reminder now emphasizes ordered/disjoint source ranges on the SAME scope. It is140 UTF8 bytes versus152 previously; it does not widen the repair-message size delta. No previous model output is included. The existing complete32768-byte message check still applies to initial and repair requests; the longer base instruction may reject a formerly near-limit selection, rather than silently truncate it or raise the limit.

This clarifies already enforced C0 D02 rules. It does not redefine accepted output. Logical KIA-PROMPT-1, KIA-OUTPUT-1, API/DTO fields, FE bindings and budget version remain unchanged. Existing POLICY_HASH includes systemSha256 and therefore changes with these system bytes. An old queued job with a different pin is fenced by the existing pre-dispatch STALE/stale_selection guard; accepted-key replay remains historical and is not a fresh call. No receipt is edited/reset and no automatic new UUID is created.
The old C0 provider-prompt text and exact sealed packet remain historical and untouched. This report is the explicit wording amendment for HUMAN review before publication. No validator, range sorting/clipping/deduplication, source reconstruction, model/provider/fallback, token budget, attempt count, migration, env, roles, MQTT, CI/CD or frontend code change.

## Fresh verification

Latest result per suite: **290 PASS /0 FAIL /0 ERROR /1 SKIP**, no double-counting reruns.18 new cases:14 range combinations,1 shared-block combination case,2 actual SDK-wire cases and1 PostgreSQL/loopback repair case.

| Suite | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| AiBlocksOutputTest | 9 | 0 | 0 | 0 |
| AiCanonicalTest | 32 | 0 | 0 | 0 |
| AiConfigurationTest | 3 | 0 | 0 | 0 |
| AiHttpTest | 7 | 0 | 0 | 0 |
| AiOutputDiagnosticsTest | 43 | 0 | 0 | 0 |
| AiPgIntegrationTest | 34 | 0 | 0 | 0 |
| AiProviderWireTest | 10 | 0 | 0 | 0 |
| AiRangeOrderTest | 15 | 0 | 0 | 0 |
| AiWorkerDiagnosticsTest | 3 | 0 | 0 | 0 |
| ImportAdmissionPgTest | 15 | 0 | 0 | 0 |
| ImportBoundaryTest | 13 | 0 | 0 | 0 |
| ImportCatalogCompatibilityIntegrationTest | 21 | 0 | 0 | 0 |
| ImportCatalogDumpRestoreIntegrationTest | 0 | 0 | 0 | 1 |
| ImportCatalogRepresentationsTest | 13 | 0 | 0 | 0 |
| ImportDocxHyphenTest | 8 | 0 | 0 | 0 |
| ImportExtractionTest | 33 | 0 | 0 | 0 |
| ImportFormatLimitsTest | 5 | 0 | 0 | 0 |
| ImportNoFetchTest | 1 | 0 | 0 | 0 |
| ImportPreviewBoundaryTest | 11 | 0 | 0 | 0 |
| ImportProcessTest | 7 | 0 | 0 | 0 |
| ImportTopologyTest | 7 | 0 | 0 | 0 |

New named checks: orderedDisjointInclusiveRangesRemainTheAcceptanceContract (14fixtures: valid adjacency/gaps and invalid overlap/repetition/reversal/shared endpoint), twoIdeasSharingOneBlockCanBeKeptTogetherButNotDuplicated, actualWireCarriesRangeRulesForInitialAndRepairWithoutChangingSourceScope, messageByteLimitStillRejectsBeforeEitherInitialOrRepairHttp, overlapGetsOneRepairThenValidPartitionKeepsSameScopeAndSource.
The PostgreSQL case programs an overlapping first response and valid disjoint second response in a loopback provider. It proves rejection→RETRY_WAIT→SUCCEEDED, exactly2 HTTP attempts, equal user/source messages, a repair containing the updated reminder, no raw first response in the second request, unchanged1-job budget, exact source reconstruction and slot release. A third worker tick sends nothing.
This is a programmed fixture, not a DeepSeek quality measurement. It cannot prove the real model will comply or the user document will succeed.34 AI PostgreSQL cases and36 legacy import PostgreSQL cases ran on the existing task-owned PostgreSQL17.12 fixture under separate compatibility/least-privilege roles. Container is stopped; volume retained. No production DB write, real provider call or application startup.
The1 SKIP is the opt-in real dump/restore protocol. JAR packaging PASS after the separate test runs. Full project broad regression and a post-patch real AI pilot are NOT RUN. Compilation warnings in unchanged modules remain warnings, not new test failures.

## Evidence, preservation and rollout

Full candidate patch includes all7 files, including3 test files and2 review/thesis records. Exact byte snapshots, normalized apply/reverse/reconstruction, file manifest and seal are in knowledge-import-ai-range-order-20261204. TEST-RESULTS.json includes every named case. DIAGNOSIS.json points to the sanitized live readback. PROMPT-DELTA.json records old/new system hashes and repair sizes.
41 original staged entries and their diff hash, three earlier feature-worktree dirty files,11 approved shared blobs and task index0 are verified. The prior diagnostic publication is already merged and is not rewritten. Any harness failures, if encountered, must be retained separately; these final runs are green.
Stop for HUMAN review; no stage/commit/push/deploy. After approval, publish this branch for human PR/merge and existing CI/CD. No migration or new env setting. Before rollout verify no active/unknown provider flight; preserve existing state and policy pins. After reviewed rollout, use one separately approved/user-triggered fresh request and read the safe diagnostic result. Do not blindly repeat the old failed operation or promise provider success from fixture tests. Rolling back an image changes its policy pin too; do not reset receipts or retry uncertain flights.
