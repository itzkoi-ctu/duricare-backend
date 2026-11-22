# CHAT-QUALITY-002 READY FOR HUMAN REVIEW

Date: 2026-11-22 Asia/Bangkok. Branch `be/CHAT-QUALITY-002` in the existing
`E:/CTU/LuanVan/duricare-worktrees/chat-quality-001` worktree. No new worktree was provisioned.
Base `a2d43f2c31a767f9be8bb11f9023a401fa0da71f` is the verified backend main merge of CHAT-QUALITY-001;
its tree matches published commit f16b0db31ba08631365db64bd8d6904010a5c934 exactly.
HUMAN asked to continue upgrading the chatbot; existing priority remains
accuracy/data/sources/citations. New implementation and tests stay offline.
The earlier push approval does not authorize this task's stage/commit/push.

## Reproduced problem and correction

With governed reader OFF, the real AgentConfig client/tool loop dispatched a
scripted model nine times for one question. Existing eight-round protection was
inside the governed-only advisor. Spring AI2.0.1 ToolCallingAdvisor builder has no
max-iteration setting in the pinned library. The finite probe terminated after
nine calls, so it does not claim a real provider was observed looping forever.

Chat now creates a trusted request-local ChatRoundBudget with an eight-dispatch
ceiling. Both provider clients share the stateless ChatRoundBudgetAdvisor;
the budget is passed through trusted ToolContext, never accepted from model
arguments. The advisor runs inside the tool loop immediately before a model
dispatch, after existing governed eligibility/round checks. Quota fallback uses
the same object, so switching providers does not grant another eight calls.
Quota failures count when a dispatch was attempted. An answer on round8 remains
accepted. The next question creates a fresh budget. Synchronization prevents
concurrent reservations from exceeding the cap.

On exhaustion the service returns a deterministic Vietnamese message asking the
user to focus on one zone/topic, with `modelUsed=chat-guard` to identify a system
response. No ninth model call, content-repair retry or late draft is returned.
Governed evidence, if present, is discarded on this guard path; the existing
Gate B rejects discarded evidence before persistence. Existing shorter governed
round limits retain their earlier refusal and run first. Missing/forged trusted
budget on an ask dispatch fails closed rather than creating a new counter.

Normal DeepSeek-primary chat, explicit Gemini rollback routing,429-only fallback,
503 propagation, citation validation, trusted identity, weather receipts and
memory construction are unchanged. Scheduler does not create/use this new chat
budget; its existing governed checks and model order remain unchanged. A finite
scheduler fixture deliberately reaches9 rounds to verify that separation.
No endpoint, DTO field, schema, dependency, ingestion, Compose or CI change.

This guard bounds logical ChatModel dispatches, not individual parallel tools,
tokens, monetary spend, SDK-internal HTTP retries or wall-clock duration. It does
not detect repeated semantic content or prove an answer is entailed by a source.
One stalled HTTP/tool invocation can still wait independently of this counter.
Legitimate tasks needing more than8 model dispatches will receive the focusing
message; the ceiling matches the existing governed maximum. The tag chat-guard
is a server-generated refusal marker, like the existing governed-gate marker.
Its frontend presentation and live behavior were not exercised here.

## Actual verification

| Run | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| baseline-loop, application still pinned main | 0 | 1 | 0 | 0 |
| fixed-loop | 30 | 0 | 0 | 0 |
| focused-rounds | 62 | 1 | 0 | 0 |
| Final focused subset within broad (not a separate rerun) | 63 | 0 | 0 | 0 |
| broad-rounds, final source | 922 | 0 | 0 | 512 |

Baseline failure was actual9 > expected maximum8, not a build/infrastructure
error. The exact frozen probe source is unchanged before/after the fix. Baseline
and corrected runs use the real application client factory, service, advisor and
tool callbacks with scripted model/query-only tool responses. Additional tests:

- ChatRoundBudgetIntegrationTest: shared cap across429 fallback in both provider
  orders, final answer on round8, new budget after exhaustion, stricter governed
  limit, unchanged scheduler path, missing/forged context rejection before model.
- ChatRoundBudgetTest: parallel reservations and independent request objects.
- Existing DeepSeekPrimaryRoutingTest/DeepSeekConfigurationTest: provider tagging,
  thinking disabled,429 signal,503/error handling and no provider ping-pong.
- Existing GovernedAgentConsumerTest/WeatherEvidenceTest and broad offline auth,
  citation/memory, IoTLab/MQTT/Hard Alert, weather/import regressions rerun.

The first expanded focused run had62 PASS/1 FAIL: an absent toolContext produced
NPE rather than the intended explicit missing-budget rejection. A null-context
check corrected that new advisor boundary. Its assertion was retained and passes
in the final broad. No model call was admitted by the failed boundary probe.
The final focused63-case subset is counted from fresh broad XML, not a separate
focused rerun, and failed-attempt evidence remains intact.

Compilation: PASS. The final run binds 631 pom/src files before
and after execution with unchanged hashes. `test-results.json` contains current
totals and selected per-suite counts; broad-rounds.json/XML in the sealed evidence
directory contains every suite and exact skip reason. Existing database/live
guards account for SKIP; those tests are not counted as PASS. No .env was loaded
or production/provider credentials forwarded by the private Maven process.
No real provider, production DB, live REST endpoint or full application startup
was used. Local fixture tests are not evidence of real-model tool choice or
agricultural accuracy. PostgreSQL disposable: NOT RUN, no schema/SQL changes.
Real-model evaluation still needs expert-reviewed labels and separate approved
provider/target/budget execution. The optional request for user examples does not
turn these synthetic fixtures into approved semantic gold data.

## Environment / rollback / source authority

No new environment variables, gates or migration. Existing
AGENT_CHAT_PRIMARY_PROVIDER remains deepseek by default; gemini remains the
rollback routing setting. The eight-round ceiling is a code constant, with no
model-controlled override or new activation mode. Existing governed settings may
still enforce a smaller bound. Changing chat provider does not disable the cap.
Rollback proposal is the previous application artifact through normal HUMAN
release controls; no data/vector/schema rollback. No rollout or rollback run.

The task retains approved shared-reference revision `0675e008d694c425422ea2fd4f3474ef7825d78e`
at DOCS_ROOT recorded in ENTRY.json; eleven required files including thesis
feature/evidence instructions were re-read and hash-verified. Docs observed main
b7d4812ee485d818b40e0a2c7d9e53c2a2ec4b24 is the FARM-VIS closure docs merge,
not automatic approval of a new chatbot contract. Source was read at the chosen
main; no unapproved ranking, freshness or source-filtering policy was introduced.

## Exact changed/new files

- `DuriCare/docs/chat-quality-002/REPORT.md`
- `DuriCare/docs/chat-quality-002/THESIS-NOTE.md`
- `DuriCare/docs/chat-quality-002/test-results.json`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/AgentConfig.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/ChatRoundBudgetAdvisor.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AgentChatService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/ChatRoundBudget.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/ChatLoopBudgetRegressionTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/ChatRoundBudgetIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/ChatRoundBudgetTest.java`

## Review evidence and protection

Evidence root `E:/CTU/LuanVan/verification/chat-quality-002-2026-11-22`. ENTRY/REMOTE-ENTRY record baseline/authority.
baseline-loop, fixed-loop, focused-rounds and broad-rounds each retain logs,
before/after input hashes, metadata and fresh XML reports. candidate.patch,
MANIFEST.json, PATCH-VERIFICATION.json and FINAL-SEAL.json bind the complete
candidate and strict apply/reverse/reconstruction checks. Short artifact paths
avoid the historical Windows long-path issue. No index staging is used.

PRESERVATION-FINAL compares original backend, dirty canonical docs and completed
FARM-VIS worktree HEAD/full status/exact staged diff with task entry. Original41
staged paths/hash remain protected; no writes are issued to those roots. This
does not provide byte snapshots of every unrelated unstaged/untracked file.
Task index remains0. No stage, commit, push, PR, merge, runtime gate, deploy or
canonical docs modification. Recommended review/commit unit after separate
approval: chat dispatch budget plus integration regressions and these task/thesis
records. No performance/semantic-quality improvement percentage is claimed.
