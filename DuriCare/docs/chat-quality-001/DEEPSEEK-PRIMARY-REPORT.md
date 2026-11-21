# CHAT-QUALITY-001 — DeepSeek primary READY FOR HUMAN REVIEW

Date: 2026-11-22 Asia/Bangkok. Same worktree/branch `be/CHAT-QUALITY-001`.
Base: `70335189c962f08426c72c588ea12f72d65a0868`. Shared reference: `0675e008d694c425422ea2fd4f3474ef7825d78e`.
HUMAN approved changing chat priority in the existing worktree and requested
checking503. No new worktree, stage, commit, push, deployment or real provider
execution was authorized or performed. Canonical dirty docs remain untouched.

This successor includes the previous citation correction. Its twelve-file parent
seal remains immutable: `f218cf47dfcba880fadf08d399888ba099a7e53171a753f1df6c81e2ddbf1e7a`. `parent-snapshot/` retains
the exact parent files. The prior implementation report/results describe that
historical citation-only phase; this report and the successor seal bind the
current combined candidate. This change is the approved narrow override to
SKILL.md's historical Gemini-first chat rule; the skill file is unchanged.

## Implemented routing

| Path | First provider | Quota fallback | Other failures |
| --- | --- | --- | --- |
| Chat, default | DeepSeek | Gemini once on actual DeepSeek chat HTTP429 | Propagate through existing error handling |
| Chat, explicit rollback setting | Gemini | DeepSeek once on Gemini chat HTTP429 | Existing behavior |
| Scheduler / alert assessment | Gemini | DeepSeek once on Gemini chat HTTP429 | Existing behavior |
| Knowledge embedding/publication | Existing Gemini binding | Unchanged | Unchanged |

Only `ask` selects the configured primary provider. `assess` retains its previous
Gemini-first dispatcher. A fallback failure propagates; there is no provider
ping-pong or automatic content-repair retry. Both models use the existing single
authorized tool registry, trusted identity/context, history snapshot, governed
collector/Gate A/B, weather recorder and citation guard. `modelUsed` reports the
actual provider and served metadata model, or its configured name if absent.
Fallback can repeat query tools; weather receipts from both attempts remain in
the same recorder, and governed references remain in the same collector.
Revocation after the first provider's quota failure is checked before fallback.

`DeepSeekChatErrorHandler` marks429 at the SDK chat HTTP boundary before the
default Spring AI error handler loses typed status information. It never parses
the message/body for the substring429. Other statuses delegate to the existing
Spring AI response handler. DeepSeek's existing SDK retry policy remains zero
retries; thinking stays disabled and reasoning-effort stays unset. Gemini SDK
configuration/retries are unchanged; tests measure logical dispatches, with
DeepSeek HTTP fixture request counts asserted. No dependencies were changed.

## 503 checks explicitly requested by HUMAN

| Check | Actual result | Level |
| --- | --- | --- |
| DeepSeek HTTP503, body mentions429 | PASS: one intercepted request, no Gemini call | Actual SDK + mock HTTP response + chat service |
| DeepSeek primary503 | PASS: error propagates, zero Gemini calls | Scripted model/service |
| DeepSeek429 then Gemini503 | PASS: one dispatch per provider, no retry | Scripted model/service |
| Scheduler Gemini503 | PASS: zero DeepSeek calls | Scripted model/service |
| Fallback Gemini429 | PASS: no return to DeepSeek | Scripted model/service |

Named tests: `DeepSeekConfigurationTest.actualNon429HttpResponseNeverFallsBackEvenWhenBodyMentions429`
(401/403/500/503), `DeepSeekPrimaryRoutingTest.nonQuotaHttpErrorsNeverInvokeGemini`,
`geminiFallback503PropagatesWithoutRetry`, `scheduler503NeverInvokesDeepSeek`,
`geminiFallback429CannotBounceBackToDeepSeek`. This deliberately retains the
429-only failover policy;503 does not switch providers. No REST error contract
or controller status mapping was changed. Provider503 propagation tests are not
proof that the public API returns HTTP503 with a particular body. Live503,
production connectivity and endpoint error responses were NOT RUN here.

## Environment / operator handoff

Optional, non-secret setting (new application default is already DeepSeek):

```dotenv
AGENT_CHAT_PRIMARY_PROVIDER=deepseek
```

Rollback to the prior chat order uses `AGENT_CHAT_PRIMARY_PROVIDER=gemini`.
Accepted values are case-insensitive deepseek/gemini; blank/unknown values fail
service creation before a model call. Spring constructor default/override and
invalid-setting cases were exercised in isolated contexts, without JPA startup.
YAML alias/default is checked by DeepSeekConfigurationTest. `compose.backend.yml`
already loads `.env.production`; verify the effective process setting during a
separately approved rollout. Compose/CI/deployment files were not edited.

Keep `SPRING_AI_MODEL_CHAT` / `spring.ai.model.chat=google-genai`; it controls
Google model auto-configuration, not this application routing selector. Existing
`DEEPSEEK_API_KEY` and `GEMINI_API_KEY` remain required; never put keys in chat.
Gemini is still needed by scheduler, fallback and embedding. The configured
DeepSeek model remains `deepseek-flash`; live availability/served revision and
provider account/billing were not verified. No vector reindex or DB migration.
Keep `AGENT_FORCE_GEMINI_429=false`; that flag is a local test fault injector,
not a provider selector. It affects Gemini scheduler calls and chat fallback.
No worker/reader/activation/import/weather gates were changed or activated.

## Actual tests and source binding

| Run | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| First focused attempt | 0 | — | compile failure in new test helper | 0 |
| focused-routing-v2 | 96 | 2 | 1 | 0 |
| focused-routing-v3 | 100 | 0 | 0 | 0 |
| broad-routing-final | 911 | 0 | 0 | 512 |

The initial compile failure used a nonexistent exception factory in a new test;
it was corrected to the constructor verified from cached Spring7.0.8. The second
attempt exposed incomplete test doubles (missing model options and the runtime's
existing entityManagerFactory DependsOn sentinel), corrected in test setup.
The invalid-setting test now verifies the specific configuration rejection.
These failed attempts are retained, not counted as PASS. No production guard was
weakened to satisfy a test. The final broad also contains the added weather
receipt-continuation regression after the100-case focused pass.

Compilation and final broad: PASS. Before/after hashes of 626
pom/src inputs match. `deepseek-test-results.json` lists exact suite totals.
The prior thirty citation cases still run with an explicit Gemini rollback
selection; their assertions were preserved. New DeepSeek-first tests exercise
primary/fallback tags, trusted history/context, source/tier refusal, current
governed evidence, revocation, authorization-tool errors and weather receipt
retention. Existing scheduler, auth, MQTT/IoTLab, weather/import offline tests
were rerun in the broad suite. Database/live tests are SKIP by their existing
guards; PostgreSQL disposable was NOT RUN for this no-schema change.

Providers are model doubles or HTTP responses intercepted by the existing
MockRestServiceServer. The real SDK serialization/error handler and application
dispatch code run; no Gemini/DeepSeek request reaches an external service.
This applies the API Simulation skill's dependency-boundary verification using
the established fixtures. Postman CLI simulation, owner mock discovery and real
provider semantic evaluation were NOT RUN; no mocks were published or installed.
No claim of higher agricultural accuracy, citation entailment, cost or latency.
The prior citation guard remains lexical source/tier checking, not entailment.

## Review artifacts / preservation

Evidence: `E:/CTU/LuanVan/verification/chat-quality-001-deepseek-primary-2026-11-22`. ENTRY/REMOTE-ENTRY record authority/base and immutable
parent binding. All run logs, source inputs and fresh XML reports are preserved.
`candidate.patch` is the full combined diff against backend base;
`incremental.patch` is the change relative to the prior sealed candidate.
`MANIFEST.json`, `PATCH-VERIFICATION.json`, `PRESERVATION-FINAL.json` and
`FINAL-SEAL.json` bind source, artifacts and original41 staged entries. Source
reconstruction, strict whitespace apply/reverse and full untouched baseline
comparison are performed by seal.py after these docs. No staging is used.

Original backend HEAD/status/exact staged diff, dirty canonical docs and completed
FARM-VIS worktree are compared to the prior entry. Those snapshots do not prove
byte identity of every pre-existing unstaged/untracked file; no writes were
issued to protected roots. Task index stays0. The parent citation checker/prompt,
attribution tests, weather boundary tests and historical result JSON remain
byte-identical. Existing fixture policy selection edits are explicit and narrow.

Rollback proposal: choose Gemini through the new selector or restore the prior
application artifact using the normal HUMAN-controlled release process. Runtime
restart/deployment is a separate operator step and was not executed. No DB/data
rollback or vector rebuild. Recommended later commit split: citation guard/tests;
chat routing/HTTP handler with tests and env example; review/thesis records.
Commit/push still requires HUMAN approval of this successor exact diff.

The first reconstruction helper reached a Windows path-length limit (WinError206)
while expanding an existing tracked backup subtree into incremental-reconstruction.
The failed artifact directories/helper and PATCH-ATTEMPT-01.json were preserved.
Verification was repeated under short task-owned artifact paths r2/r3, with the
same source/test hashes; no application change or fixture-data repair was made.

## Full current changed/new file manifest

- `DuriCare/.env.example`
- `DuriCare/docs/chat-quality-001/DEEPSEEK-PRIMARY-REPORT.md`
- `DuriCare/docs/chat-quality-001/IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/chat-quality-001/README.md`
- `DuriCare/docs/chat-quality-001/SCENARIOS.md`
- `DuriCare/docs/chat-quality-001/THESIS-NOTE.md`
- `DuriCare/docs/chat-quality-001/deepseek-test-results.json`
- `DuriCare/docs/chat-quality-001/test-results.json`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/AgentConfig.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/AgentSystemPrompt.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/CitationEvidence.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AgentChatService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/DeepSeekChatErrorHandler.java`
- `DuriCare/src/main/resources/application.yml`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/config/DeepSeekConfigurationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/knowledge/CitationAttributionTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/AgentChatServiceTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/ChatQualityScenariosTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/ChatRoutingConfigurationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/DeepSeekPrimaryRoutingTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/GovernedAgentConsumerTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/tool/WeatherChatBoundaryTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherEvidenceTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernedConsumerIntegrationTest.java`
