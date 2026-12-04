# RAG-CHAT-CURRENT-EVIDENCE-001 — READY FOR HUMAN REVIEW

Date: 2026-12-04, Asia/Bangkok. Branch `codex/rag-chat-current-evidence-001`; base `c3244728bb18d7d9a3ade0cf28986bf6cfcd96db`, main verified via GitHub MCP. Reused this chat's clean task-owned completed diagnostic workspace; old branches retained, no worktree provisioned. Fetched verified main before branching; no pull/rebase/merge/reset/stash/clean.

DOCS_ROOT `E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123`; approved DOCS_REVISION `8a3115ee23976b13f48b54662ed18940917a8d4f`. Reloaded/hash-verified all 11 required blobs: PROJECT_OVERVIEW, CURRENT_STATUS, IOT_INGESTION, DATABASE, API_CONTRACT, BACKEND_GUIDE, WORKFLOW, GITHUB_WORKFLOW, GITHUB_MCP, thesis/FEATURE_LOG and thesis/evidence/README. Read repository root/child AGENTS and SKILL unchanged. Existing dirty shared docs are preserved; thesis delta is proposed in this branch, not mixed into that work.

## Problem and actual evidence

The user's screenshot shows two generic governed-source refusals. Read-only sanitized logs of release47282754634 show a search at 18:12 (3 hits; COMPLETE, 8 distinct points, 0 rejected), then model calls at 18:14 and 18:15 with requestedTools=[], citation_not_in_tool_output and unverified_citation. Times match the screenshot; the projection does not join actor/conversation ownership. There is no proof of a changed/revoked publication, or that a particular uploaded PDF was among those earlier hits. Whether the unverified attribution was copied from history or generated otherwise remains unknown; raw model text was not retrieved.

CitationEvidence is new per HTTP request. Without a current search, a generated name/tier cannot match its empty source set. The guard correctly refuses but previously offered no recovery from this omission.

## Exact scope — five changed files

1. `DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/CitationEvidence.java`: report whether current retrieval was recorded; detect an explicit Căn cứ header without lookup.
2. `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AgentChatService.java`: reuse a single-attempt helper; permit exactly one recovery with a fixed system instruction to call the registered searchKnowledge tool.
3. `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/CurrentKnowledgeRecoveryTest.java`: 18 new scripted-model integration cases.
4. `DuriCare/docs/rag-chat-current-evidence-001/REPORT.md`: this review report.
5. `DuriCare/docs/rag-chat-current-evidence-001/THESIS-PROPOSED.md`: traceability/evaluation delta.

The retry uses the same identity, original question/history/viewing context, collectors, recorder and shared eight-dispatch budget, including quota fallback. It does not forward the rejected draft. Tool selection remains with the model and execution with existing registered authorized callbacks; no second registry, Java-preloaded search, guessed zone or growth stage. Recovery instructions preserve authorized context and request getZoneProfile when stage is needed.

After recovery, require an actual retrieval even if the model removes its citation header. Empty results retain the deterministic insufficient-knowledge response. Wrong attribution after an actual search gets no additional recovery. Any recovered draft still passes exact source/tier and existing governed A/B eligibility/admission before persistence. A stricter configured governed round cap also remains effective.

This addresses the reproduced explicit-citation omission; it does not classify or prove grounding of every agronomic sentence without a citation. If the model still omits lookup or verification fails, refusal remains expected. No validator is weakened to force success. Recovery may add provider/embedding work and latency within existing bounds; it is not a latency, cost or semantic-quality guarantee.

## Compatibility/security

No API/DTO/public refusal text, schema/migration/env, dependency, role, vector payload, frontend, MQTT, scheduler, CI/CD or infrastructure change. History does not become trusted evidence. Only ask gets this recovery; scheduler behavior is unchanged. Non-attributed navigation does not trigger extra lookup. Transport/503 failures gain no retry; existing 429-only fallback remains. New logs contain fixed reasons, not rejected model output.

## Verification

**194 PASS / 0 FAIL / 0 ERROR / 0 SKIP**, 27 selected suites after the last application/test edit; includes 18 new cases. Earlier focused 17 PASS is historical, not added to this count. `related-final.json` contains every named test and suite.

New named scenarios: firstQuestionRecoversThroughRegisteredToolWithSameTrustedContext (both primaries); followUpKeepsHistoryButRequiresNewKnowledgeRatherThanTrustingOldCitation; successfulCurrentRetrievalDoesNotAddRecovery; nextQuestionCannotBorrowPreviousRequestsCollectorOrBudget; badPairAfterCurrentRetrievalIsNotGivenAnExtraModelAttempt; secondOmissionFailsClosedEvenWhenModelRemovesTheCitation; repeatedUnsupportedCitationGetsOnlyOneRecovery; emptyRecoveredSearchReturnsInsufficientEvidenceRatherThanInventedGuidance; recoveryDoesNotRelaxNameTierMatching; unrelatedReplyWithoutAttributionDoesNotTriggerKnowledgeOrExtraDispatch; quotaDuringRecoveryKeepsSameBudgetAcrossFallback (both directions); recoveryCannotCreateNinthModelDispatch; lowerGovernedBudgetCannotBeResetByRecovery; failedRecoveryDiscardsGovernedEvidenceWithoutAdmission; recoveredAnswerStillRequiresGovernedAdmission; recoveryTransportFailurePropagatesWithoutAnotherAttemptOrFallback.

Related coverage includes AgentChatServiceTest, DeepSeekPrimaryRoutingTest, ChatRoundBudgetIntegrationTest, ChatLoopBudgetRegressionTest, GovernedAgentConsumerTest, CitationAttributionTest, GovernedRetrievalTest, KnowledgeCitationsTest, AgentConversationServiceTest, ToolInvocationRecorderTest, KnowledgeSearchToolTest, ZoneProfileToolTest, AgentFarmScopingTest and ExpertFoundationTest. Tests use Spring AI 2.0.1 ChatClient/advisors/callbacks with scripted model responses/mocks, not a real provider. No app startup, database, credentials, real embedding/LLM, alerts or live API requests. No database-query/schema change, so no PostgreSQL fixture/migration protocol was run. Full project broad regression is NOT RUN; selected relevant regressions are fresh, not historical totals.

Offline packaging PASS; JAR SHA-256 `e059de48fcacb7623a6e42062c9e34a3cadf136a012173f97eb7ec7b0db8f9c5`, recovery marker present. This does not establish deployment. Unchanged-module compiler deprecation/unchecked warnings remain.

## Evidence/preservation and gates

Packet `rag-chat-refusal-20261204` in this chat's evidence root contains FIX-BASELINE.json, sanitized LOG-READBACK records, related-final.json, PACKAGE-RESULT.json, full five-file candidate.patch including untracked source/docs, exact file hashes, reconstruction/apply/reverse checks, VERIFICATION.json and FINAL-SEAL.json. Original 41 staged entries/diff and older task dirty files must match final verification; task index remains empty. Shared docs and instructions are untouched.

Preparation failures retained: verified main object absent locally before fetch (no source mutation); helper rejected a hyphen in log tag before Maven (helper corrected); report parent directory creation initially refused by filesystem permissions (created through authorized task-scoped file operation). No application-test failure is hidden by these preparation steps.

State: **Implemented/offline tested**, not live verified after this fix. Real DeepSeek might still omit the tool on recovery, so do not promise all questions succeed. After HUMAN diff approval: publish task branch, HUMAN creates/merges PR, existing CI/CD runs unchanged. Separately approved live retest should repeat initial/follow-up fertilizer questions, verify current searchKnowledge/toolsUsed, exact citation and persisted history, plus a refusal case. No semantic accuracy or agronomic effectiveness score follows from these fixtures.

STOP before stage/commit/push, PR, migration or deployment. Candidate commit/PR references do not yet exist.
