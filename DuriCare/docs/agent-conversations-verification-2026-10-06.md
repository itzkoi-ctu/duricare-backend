# Agent conversations — verification, 6 October 2026

Implementation and limits: [agent-conversations.md](agent-conversations.md).
Evidence directory: [verification/agent-memory-2026-10-06](verification/agent-memory-2026-10-06).
Times below are Asia/Bangkok (UTC+7); API/DB timestamps are UTC.

## Changed files and important diffs

New production files in `agent/conversation/`:

- AgentConversation.java, AgentMessage.java: entities and foreign keys.
- AgentConversationRepository.java, AgentMessageRepository.java: owner-scoped
  lookups, locked continuation/deletion and bounded history query.
- IAgentConversationService.java, AgentConversationService.java: ownership,
  rate limiting, hint validation, history, persistence, DTO mapping and deletion.
- AgentMemory.java: complete-pair count/character budget.
- AgentRateLimiter.java: per-user sliding window.
- ToolInvocationRecorder.java: bounded arguments and OK/DENIED/EMPTY trace.
- ConversationSummary.java, MessageResponse.java: response DTOs.
- ConversationDatabasePrivacy.java: RLS and Data API grant protection.

New `agent/config/AgentSystemPrompt.java` extracts the existing shared instructions.
Modified AgentConfig.java, AuthorizedToolCallback.java, AgentTestController.java,
AgentAskRequest.java, AgentAskResponse.java, AgentChatService.java, application.yml
and .env.example. Scheduler code and individual tool business logic are unchanged.

New tests in `agent/conversation/`: AgentMemoryTest.java, AgentRateLimiterTest.java,
ToolInvocationRecorderTest.java, AgentConversationServiceTest.java,
ConversationApiTest.java. AgentChatServiceTest.java adds a history/fallback test.
Documentation includes this report, agent-conversations.md and the evidence files.
The pre-existing staged AGENTS.md -> SKILL.md rename was preserved.

[changes.patch](verification/agent-memory-2026-10-06/changes.patch) contains the
exact tracked diffs plus new Java files, including the ask orchestration,
repository ownership predicates, role-message history, callback recording and
quota methods. No commit or deployment was performed.

## (a) Three live turns and (c) forced fallback

Two local instances of the new JAR used the real configured PostgreSQL, Qdrant
Cloud, Gemini and DeepSeek services. Primary: `http://localhost:8387`.
Fallback instance: `http://localhost:8388`, with the existing
`AGENT_FORCE_GEMINI_429=true`. Scheduler was delayed 24h and MQTT subscribed only
to an isolated test topic. No device/sensor/threshold/knowledge data was changed.
Three isolated app users were created with randomized passwords and test-prefixed
emails; credentials/tokens are omitted from all evidence.

Real directory data: zoneA = Khu A, farm 1, PHAT_TRIEN_TRAI; ZONE-02 = Khu B,
farm 3, KIEN_THIET_CO_BAN. ADMIN is required for this two-farm conversation.

Conversation UUID: `8871d94a-b672-4030-a698-faa541086375`.
Full requests, responses and the six saved messages: [turns.json](verification/agent-memory-2026-10-06/turns.json).

1. POST primary `/api/agent/ask`:
   `{"question":"Khu zoneA có cần tưới không?","zoneCode":"zoneA"}`.
   HTTP 200, `gemini/gemini-3.1-flash-lite`, six recorded tools for zoneA,
   including getZoneProfile and stage-specific searchKnowledge. Answer states
   soil moisture 100% and ends with the truthful UNKNOWN citation.
2. POST fallback `/api/agent/ask`:
   `{"question":"còn khu B thì sao?","conversationId":"8871d94a-b672-4030-a698-faa541086375"}`.
   HTTP 200, `deepseek/deepseek-flash`, six recorded tools. All zone arguments are
   ZONE-02, not zoneA; knowledge stage is KIEN_THIET_CO_BAN. The answer starts
   `Khu B (ZONE-02)` and gives advice without asking which zone. This request did
   not restate the first question or supply a zoneCode. Its first exchange came
   from DB history, proving cross-provider continuation.
3. POST primary, same UUID:
   `Trong câu trả lời đầu tiên về zoneA, bạn đã nêu độ ẩm đất bao nhiêu? Nhắc lại
   con số đó và phân biệt với nhận định vừa rồi về khu B.`
   HTTP 200, Gemini. Answer starts `Trong câu trả lời đầu tiên về zoneA, tôi đã
   nêu độ ẩm đất là 100%` and distinguishes the zones' growth stages. toolsUsed=[]:
   it recalled the stored answers without a new tool invocation.

Equivalent curl commands (access tokens are placeholders, not saved values):

```bash
curl -sS --max-time 240 http://localhost:8387/api/agent/ask \
  -H "Authorization: Bearer $TOKEN_A_PRIMARY" -H 'Content-Type: application/json' \
  -d '{"question":"Khu zoneA có cần tưới không?","zoneCode":"zoneA"}'
curl -sS --max-time 240 http://localhost:8388/api/agent/ask \
  -H "Authorization: Bearer $TOKEN_A_FALLBACK" -H 'Content-Type: application/json' \
  -d '{"question":"còn khu B thì sao?","conversationId":"8871d94a-b672-4030-a698-faa541086375"}'
```

Both instances logged the configured six tools. The fallback log contains
`Agent Gemini chat HTTP 429; retrying same request once via DeepSeek`.
DeepSeek's existing thinking.type=disabled / unset reasoning-effort configuration
was unchanged. [fallback-and-citation.log](verification/agent-memory-2026-10-06/fallback-and-citation.log).

## (b) Ownership and farm-scoping

Actual responses in [security.json](verification/agent-memory-2026-10-06/security.json):

| Request | Identity | Result |
|---|---|---|
| GET /api/agent/conversations | B (ADMIN) | 200, [] |
| GET /api/agent/conversations/{A-id}/messages | B | 404, {"error":"not_found"} |
| DELETE /api/agent/conversations/{A-id} | B | 404, {"error":"not_found"} |
| POST /api/agent/ask with A's conversationId | B | 404, {"error":"not_found"} |
| POST /api/agent/ask with zoneCode=ZONE-02 | OWNER farm 1 | 403, {"error":"forbidden"} |
| POST /api/agent/ask with only question | B | 200, own new conversation |
| DELETE B's new conversation | B | 204 |
| GET deleted conversation's messages | B | 404 |

The question-only POST confirms backward compatibility. JWT/CSRF security was
not weakened. Existing bearer APIs (including DELETE) do not require cookie CSRF;
refresh/logout protection remains unchanged.

## (d) DB versus response versus invocation logs

[db.json](verification/agent-memory-2026-10-06/db.json) contains the six DB rows
for the three-turn conversation and direct latest-reading SQL results. It does
not contain records from real users' conversations.
[tool-trace.log](verification/agent-memory-2026-10-06/tool-trace.log) contains
request-correlated callback lines and completion lines.
[trace-comparison.json](verification/agent-memory-2026-10-06/trace-comparison.json)
was generated with assertions that the DB toolsUsed JSON equals the returned
response and logged completion JSON, and that each invocation log name/outcome
matches that same request's list in order.

| requestId | ASSISTANT DB id | Tool count | Result |
|---|---:|---:|---|
| bb3b675d-5c7c-421a-9047-a3ac45633cc0 | 2 | 6 | DB = response = logs |
| 60f949b3-218b-4daa-99f9-662d73cacba7 | 4 | 6 | DB = response = logs |
| b8c9ebd2-af2b-4637-947c-d4aebbf82818 | 6 | 0 | DB = response = logs |

Direct DB comparison: zoneA soil moisture=100%; ZONE-02 soil moisture=100%,
temperature=29.9°C, humidity=55%. These equal the live answer's cited sensor
numbers. Readings are the actual latest persisted readings, dated October 4 for
zoneA and September 30 for ZONE-02; they are not freshly received hardware samples.
The 46.9mm forecast came from the existing weather tool, not SQL; this task did
not independently validate forecast accuracy against the weather provider.

## (e) HTTP quota

[rate.json](verification/agent-memory-2026-10-06/rate.json): user B sent 10 short
greetings in parallel, then an 11th ask within the same minute. Earlier test
quota entries were allowed to expire before starting this batch.

```json
{"phase":"11th request","status":429,"response":{"message":"Bạn đã gửi quá nhiều câu hỏi. Vui lòng thử lại sau một phút."}}
{"firstTenStatuses":[200,200,200,200,200,200,200,200,200,200],"elapsedSeconds":10.23}
```

## (f) Automated checks

Installed Maven 3.9.10 was used because the Windows wrapper/cached 3.9.16 attempts
stalled. Mockito required running outside the sandbox (Windows attach pipe access
denied inside it), with `-Djdk.net.unixdomain.tmpdir=.../DuriCare/target`.

Focused run: 33 tests, 0 failures/errors. Final full test phase: **135 total,
133 passed, 0 failures/errors, 2 skipped** (the existing opt-in live diagnostics).
The full verify test phase passed; its packaging step initially failed because
the two live JVMs held the JAR open on Windows. After stopping those JVMs,
`mvn -o -DskipTests verify` completed successfully. No code changed between the
successful final test phase, packaging retry and the final live checks.

New/extended named checks, all PASS:

- AgentMemoryTest.latestCompleteTurnsAreChronologicalAndBoundedByCount
- AgentMemoryTest.budgetExcludesWholeOldPairInsteadOfOrphaningOrTruncatingAdvice
- AgentRateLimiterTest.eleventhRequestIs429AndUserWindowsAreIndependentAndExpireAt60Seconds
- AgentRateLimiterTest.simultaneousRequestsCannotExceedTheLimit
- ToolInvocationRecorderTest.capturesArgumentsAndOutcomesIncludingDenialWithoutPersistingPayloadOrExtraSecrets
- ToolInvocationRecorderTest.sharedCallbackRecordsEachInvocationAndSchedulerWithoutRecorderIsUnaffected
- AgentConversationServiceTest.newChatSavesCompletedPairWithTraceAndReturnsCompatibleFields
- AgentConversationServiceTest.foreignConversationCannotBeReadDeletedOrContinuedEvenByAdmin
- AgentConversationServiceTest.unauthorizedHintIsRejectedBeforeCreationOrLlmAndListingIsRepositoryScoped
- AgentConversationServiceTest.existingHistoryAndNewZoneHintArePassedWithoutReusingOldZoneAsAnAuthorizationBypass
- ConversationApiTest.allConversationEndpointsAreAuthenticated
- ConversationApiTest.otherUsersConversationReadDeleteAndContinueReturn404
- ConversationApiTest.ownerOtherFarmHintReturns403AndQuestionValidationReturns400
- AgentChatServiceTest.midConversation429ReplaysExactRoleHistoryAndViewingContext

Existing AgentChatServiceTest checks also passed for non-429 errors, timeouts,
embedding 429, exact fallback replay, citations and the empty-knowledge guard.
Existing AgentFarmScopingTest and AgenticAlertSchedulerTest passed, including
scheduler per-farm identity and no regression to tool authorization.
Every test name/result, including skips, is in [tests.json](verification/agent-memory-2026-10-06/tests.json).

## Cleanup and limits

[privacy.json](verification/agent-memory-2026-10-06/privacy.json): both new tables
have RLS enabled, anon SELECT=false, authenticated SELECT=false. No browser/Data
API grants were added. This is aligned with the [Supabase RLS guidance](https://supabase.com/docs/guides/database/postgres/row-level-security).

[cleanup.json](verification/agent-memory-2026-10-06/cleanup.json): deleted 26 test
messages, 11 test conversations and all 3 test users; their refresh tokens were
also deleted. Both verification JVMs were stopped, and the ignored temporary
production env/test-credential copies were deleted. The two new empty tables
remain as the feature's schema. Production backend was not deployed/restarted.

Limits explicitly not established by these tests:

- ToolsUsed is an invocation trace, not an automatic correctness score. Responses
  still need expert labeling. The first answer includes agronomic effects not
  established by this test; recording memory does not validate such claims.
- The third historical answer repeats an UNKNOWN citation without new tool
  evidence; the existing warning-only post-check flags it. It does not block
  history recall or convert an old source into new retrieved evidence.
- The scheduler's new production live run was intentionally not triggered;
  its stateless/scoping behavior is covered by existing automated tests.
- Quota is local to a process; no distributed quota or restart persistence.
- Locked turns hold a DB connection during the LLM call. Multi-replica/load
  behavior beyond the ten-request batch is not benchmarked.
- This task changes backend only. A frontend must retain/send conversationId to
  use multiple turns; the old client remains a question-only client until wired.
- Only seven currently unsourced knowledge entries exist (UNKNOWN). Source-tier
  citations do not imply externally verified agronomic authority.
