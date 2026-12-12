# CHAT-CARE-ORCHESTRATION-001 — backend implementation review

Status: Implemented and locally tested; human review required before stage/commit/push. Date: 12 December 2026 (UTC+7).

## Requirement and binding

Allow the assistant to offer an entry to the existing care-planning workflow from chat. Backend returns a generic form card; only explicit later UI confirmations can create a care proposal, adopt, activate or replace a plan. The standalone care page remains the care workflow owner until Antigravity implements the shared inline host.

Approved C0-v1 SHA-256: `72d4a35f6d092e4fbfcf367f76d96b346d6367dd6ea5d8580252ba7fa7ec5efa`. Base/main: `3f4d290e8bc647fcfbddef86cb39e2a7dbeb327a` (human-merged PR83). Branch: `codex/chat-care-orchestration-001`; reused clean task-owned worktree `care-numeric-preview-001/duricare-backend`. No new worktree was provisioned. No new commit or PR exists for this candidate.

DOCS_ROOT: `E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123`; approved immutable revision: `8a3115ee23976b13f48b54662ed18940917a8d4f`. All eleven required shared inputs were reloaded and hash-verified in `APPROVAL-AND-BASE.json` and C0 `DOCS-BINDING.json`: PROJECT_OVERVIEW.md, CURRENT_STATUS.md, IOT_INGESTION.md, DATABASE.md, API_CONTRACT.md, BACKEND_GUIDE.md, WORKFLOW.md, GITHUB_WORKFLOW.md, GITHUB_MCP.md, thesis/FEATURE_LOG.md, thesis/evidence/README.md. Shared dirty documents and protected workspaces were not edited. Historic documentation descriptions do not override the inspected current source.

## Implementation and API compatibility

- `CarePlanPreparationTool` is in the single existing `DuriCareToolRegistry`, with the existing authorization wrapper. It depends only on the entry projection, not care mutation services, repositories or model clients.
- `AgentChatService.ask` alone supplies a Java enum CHAT_ASK marker. Scheduler/system identity, missing/forged marker, EXPERT and unavailable care/care-AI flags produce no action. Classification remains tool-free and fallback retains the request context.
- Only optional `windowDays` (null or integer 1..30) is accepted. Raw JSON duplicate keys, trailing objects, extra properties, decimal/string/boolean/overflow values are rejected before Spring AI coercion. Actor/farm/zone/URLs/doses/operation IDs cannot be supplied as action authority.
- `AgentAskResponse` and `MessageResponse` add always-present `careActions`, default `[]`, max one immutable descriptor: schemaVersion CHAT-CARE-1, kind OPEN_CARE_PLANNER, windowDays. Existing constructors and fields remain. No new route, request, entity, SQL migration, env, dependency or transport configuration.
- Only successful matching tool input/output records yield actions. Persist only bounded windowDays in existing `tools_used`, select the first valid invocation, recheck role/flags on history reads. USER message text is never interpreted as an action. Malformed/oversized stored metadata fails safely without raw logging.
- A generic form card can accompany a grounded-answer refusal. The new HTTP test proves revoked RAG evidence still discards the answer and commits zero messages; the card does not become an evidence receipt or care operation.
- Existing care admission, source/hash/version/TTL checks, budgets, adoption, activation, replacement, reminders and actual execution stay under the existing care APIs. No LLM business-write tool is introduced.

## Fresh verification and evidence

Deduplicated affected cohort: **559 PASS / 0 FAIL / 0 ERROR / 0 SKIP**, 49 classes. This includes **59 new unit/callback/history cases**, **4 new real HTTP/PostgreSQL cases** and 123 cases across the selected PostgreSQL cohorts. The four added HTTP cases are primary/fallback history round trips, OFF/malformed metadata, and revoked evidence plus generic form. Provider/embedding/vector/MQTT/Telegram ports are mocked; no real provider cost or semantic quality is measured.

Commands: offline `mvn -o -Dtest=<classes in FINAL-COHORT.json> test`, then an affected chat + HTTP rerun after the final callback fix; exact named cases/counts are in TEST-RESULTS.json. Java 17 / existing dependency versions only. Tests used dedicated localhost:55487 PostgreSQL 17.6 with test-only credentials, bounded memory/CPU and task-owned tmpfs. The normal application datasource was a disabled loopback address; TestDatabaseGuard refused shared DB fallback.

Stable evidence IDs:
- EVD-CHAT-CARE-001-UNIT-20261212 — CarePreparationInputTest, CareActionProjectionTest, CarePlanPreparationCallbackTest, CareActionConversationTest.
- EVD-CHAT-CARE-001-HTTP-PG-20261212 — GovernedConsumerIntegrationTest; actual HTTP, Spring tool callbacks, DB tools_used readback and owned-history projection.
- EVD-CHAT-CARE-001-REGRESSION-20261212 — named deduplicated cohorts in TEST-RESULTS.json; care adoption/activation/replacement/budget invariants included in existing isolated DB tests.
- EVD-CHAT-CARE-001-ARCH-20261212 — architecture guard and twelve self-test fixtures PASS, explicit imports/lowercase root/DTO/module boundaries preserved; this is a syntax-level guard, not a SOLID or runtime correctness certificate.

All **18 backend protocols PASS locally**. **24 frontend + 3 complete integration-chain + 3 live protocols remain NOT_RUN**. Existing care DB component tests do not substitute for the new complete inline UI chain. See ACCEPTANCE-RESULTS.json for per-protocol mapping.

## Challenges and corrections

The first unit run had one incorrect test assertion attempting to parse the existing plain-text authorization refusal as JSON; corrected to assert its actual contract. A later regression reproduced Spring AI requiring ToolContext before the method could refuse missing context; the authorization wrapper now rejects that new tool call before framework dispatch. Both failed logs are preserved and superseded by named passing reruns. No existing authorization/refusal wording was relaxed.

## Impact, limits and release

No frontend code was edited. Antigravity still needs strict card parsing, shared inline host, explicit farm/zone and per-operation confirmation, one mutation owner, recovery/fencing, and 24 frontend protocols. No current proposal/plan state or durable cross-device chat-to-care association is stored in this descriptor. Current state must be read from existing care APIs.

The new HTTP fixture enables only the entry policy through a test delegate while leaving care workers OFF, rather than claiming a production ON startup check. Real-provider model selection behavior, browser UI, live permissions, deployment, performance/load and field agronomic validity remain unverified. No real LLM/MQTT/Telegram, production DB/config/restart/deploy was performed. The accepted 15/12 demo image remains unchanged.

Human-review gate: full candidate.patch, source seal, this report, named tests and thesis proposal must be reviewed before any stage/commit/push. Human creates/merges PR; no automatic release.
