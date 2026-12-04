# RAG-CHAT-REQUIRED-RETRIEVAL-002 — READY FOR HUMAN REVIEW

Date 2026-12-04, Asia/Bangkok. Branch `codex/rag-chat-required-retrieval-002`; base `a320231c5caf331d760aa025284b1cd7b4c57129` (main / merged PR59). Existing clean chat-owned task workspace reused after verifying R1 HEAD7252238 and main have the same tree. R1 branch/evidence remain intact; no new worktree, reset, stash, clean, rebase or merge.

Approved shared input: DOCS_ROOT `E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123`, DOCS_REVISION `8a3115ee23976b13f48b54662ed18940917a8d4f`. All11 immutable required documents were reloaded/hash-verified; original repository instructions remain unchanged from the previously read R1 input. Dirty shared docs are untouched; thesis delta is proposed here for review.

## Why R1 was insufficient

Real runtime readback after deploy release47329298689 shows:

- 19:08:08 initial model call; 19:08:10 missing-current-retrieval recovery; 19:08:11 searchKnowledge; 19:08:17 three results; 19:08:19 response. The user's screenshot shows the organic-fertilizer answer.
- 19:09:01 follow-up call; 19:09:04 recovery; 19:09:07 another text response with no search and refusal_second_omission. The screenshot shows the generic refusal.

R1 correctly limits recovery and refuses an unsupported answer, but its retry instruction alone does not compel real DeepSeek tool use. The prior scripted-model tests explicitly covered a second omission as a refusal; they did not prove real-model compliance. Keep that failure as evidence, not a closed live acceptance claim. Readback is sanitized by timestamp; no actor/conversation ID join or raw model-response inspection was performed.

## Change — exactly eight files

1. `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/AgentConfig.java`: install the new request-local advisor in both existing clients, with governed reader ON or OFF.
2. `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/CurrentKnowledgeRequiredAdvisor.java`: enforce provider tool choice only during the existing ask recovery.
3. `DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/CitationEvidence.java`: private request-local recovery flag, cleared effectively once a current retrieval is recorded.
4. `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AgentChatService.java`: mark recovery required; handle advisor refusal safely even with governed mode OFF.
5. `DuriCare/src/test/java/ctu/project/DuriCare/agent/config/CurrentKnowledgeRequiredAdvisorTest.java`:15 new client/advisor/tool tests.
6. `DuriCare/src/test/java/ctu/project/DuriCare/agent/config/CurrentKnowledgeRequiredWireTest.java`:3 new in-memory SDK wire tests.
7. `DuriCare/docs/rag-chat-required-retrieval-002/REPORT.md`.
8. `DuriCare/docs/rag-chat-required-retrieval-002/THESIS-PROPOSED.md`.

During recovery with no current lookup, narrow model-visible callbacks to the **existing registered** searchKnowledge and optional getZoneProfile. Require a tool call: DeepSeek `tool_choice=required`, Gemini `ToolChoice.Mode.ANY` with the same allowed names. Profile lookup can occur first when stage/context is needed. This is a per-dispatch options copy; the underlying authorized registry is not edited and tool callbacks execute through their existing authorization/recording wrappers. Java does not fabricate a source, choose a zone, guess a stage, or add a second tool registry.

After searchKnowledge records a retrieval, the next dispatch uses original provider options and all original tools again; an empty search also releases required mode but is caught by the existing no-knowledge guard. If the provider ignores required choice, returns an unexpected function, lacks a registered search callback, or has unsupported/unsafe options, refuse before an unverified answer or disallowed tool can escape. DeepSeek thinking must already be disabled; the advisor does not override enabled thinking or accept raw unregistered tools. The existing prompt-only recovery remains one opportunity, not an unbounded retry loop.

The advisor runs after governed pre-dispatch checks and before the shared chat budget advisor. Initial generation, recovery, profile/source continuations and provider quota fallback share the same eight-dispatch request budget. Repeated profile calls can still exhaust that budget and are refused. A configured stricter governed cap remains in effect. No transaction or DB connection spans a model call. Empty results, exact source/tier checks, current publication validation, snapshots and final persistence admission remain mandatory.

## Compatibility and limits

No API/DTO/public refusal text, schema/migration/env, role, dependency, vector payload, frontend, MQTT, alert scheduler, CI/CD or infrastructure change. No real model calls, live writes, restart or deployment by this task. Scheduler requests bypass this ask-only advisor. Ordinary ask dispatches and already successful current retrievals remain automatic. Request-local identity/context/collectors and the original question/history are preserved; rejected generated text is not forwarded to recovery.

The trigger remains the R1 explicit Căn cứ-without-current-retrieval condition, not a universal classifier for every uncited agronomic statement. Required tool choice reduces the reproduced omission at the provider boundary; provider failures, missing data, wrong citations, revoked sources or budget exhaustion can still produce a correct refusal. This is not a guarantee that every question returns advice. It does not measure source relevance, per-claim support, agronomic correctness, cost or latency.

Checked exact local Spring AI2.0.1 APIs and [DeepSeek official completion documentation](https://api-docs.deepseek.com/api/create-chat-completion/): required tool choice needs thinking disabled. Existing application configuration already enforces that policy. No provider web tools are introduced. Gemini option handling is tested through the actual ChatClient/advisor loop with a scripted model; DeepSeek additionally has full SDK JSON serialization checks. Neither proves acceptance by a live provider after this patch.

## Verification after final source/test edit

**221 PASS /0 FAIL /0 ERROR /0 SKIP**,30 selected suites. Includes18 new cases (15 advisor/client loop +3 SDK wire); earlier12 and18 focused checks are retained but not added to221. Full case names/results are in `related-final.json` under `rag-chat-required-retrieval-002-20261204`.

New coverage: ignored prompt now receives required choice (both primaries); exact narrowed functions; profile before source; restored ordinary functions after lookup; same identity and budget through quota fallback both ways; ignored required choice refusal; disallowed tool blocked before invocation; missing search callback; repeated profile bounded by8; empty search; unrelated/already grounded paths; final governed admission; scheduler bypass; enabled-thinking rejection; unknown provider-option rejection. Wire tests intercept SDK requests in memory to prove initial automatic choice, recovery required choice, thinking disabled and source/profile-only declarations, no rejected draft forwarding, executed source tool and later automatic choice/full registry; also provider ignoring required choice and 503 without another HTTP retry.

Related regression includes all agent service and knowledge suites plus DeepSeekConfigurationTest, conversation/recorder, source/profile tools, farm scoping and Expert foundation. Existing R1 tests remain green. Runtime/HTTP tests here use scripted models or MockRestServiceServer interceptors with test-only keys, no real network/provider/DB. No full backend startup or full project broad regression. No PostgreSQL fixture because no query/schema code changed. No live answer/persistence/semantic acceptance after this patch.

Packaging PASS; JAR SHA-256 `825578b7d8eb0f636262b176b0a5b08a1044e7aa5c79e8341a6a6fe924ab775a`; required-tool advisor and R1 recovery markers present. Unchanged-module deprecation/unchecked warnings remain. A helper one-liner to prepare the packaging script failed at local quoting before writing/running it; replaced with an explicit script. An exploratory read of guessed DeepSeekConfig.java returned missing-file; actual provider wiring is AgentConfig.java. Neither is an application-test failure.

## Review/evidence/preservation

Candidate packet contains original R1 real failure readback, official/SDK source trace, BASELINE.json, per-case results, package result, full8-file diff including untracked files, exact working snapshots/hashes, apply/reverse/reconstruction, VERIFICATION.json and seal. Verify final preservation record: original41 staged paths/diff, older import-task dirty files, shared docs and root/child instruction bytes; task index0. Proposed thesis delta is part of the reviewed branch.

STOP before stage/commit/push, PR, migration or deployment. After reviewed publication and HUMAN merge/deploy, repeat the exact same two fertilizer questions in one conversation, check required recovery→current source lookup→valid answer→persisted history and citation snapshots, plus a refusal case. Do not silently increase the round cap or remove source guards if that test fails. No candidate commit/PR exists yet.
