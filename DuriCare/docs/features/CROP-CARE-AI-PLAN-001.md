# CROP-CARE-AI-PLAN-001 — proposal implementation

Status: implemented and tested in the task worktree; not live accepted. Feature defaults OFF.
Approved C0: `ae7f088a392de3676cfd8971637bf57663f10aba714bb9297a5b4444301436b8`.
Base: `c17d8bc676ef6d7dea514b18d4578d952f43ed16`; branch `codex/crop-care-ai-plan-001`.

## Decision and responsibility boundaries

The existing governed RAG pipeline selects passages from the same collections, fingerprint, stage filtering,
ranking and publication eligibility used by chat. A narrow adapter rejects legacy/UNKNOWN-only material.
Rule-mandatory exact current passages can be added with the explicit REQUIRED_BY_ENVELOPE label.
There is no second knowledge corpus, tool registry or autonomous care write tool.

DeepSeek receives a bounded snapshot and chooses product grams per tree and calendar dates inside an independently
reviewed `CCP-ENVELOPE-2` artifact. The server resolves product fractions and labels from that artifact, calculates
N/P2O5/K2O with exact decimal arithmetic and checks ranges, increments, compatible mixtures, windows, spacing,
maximum event counts, completed nutrients, existing reservations and the proposed reservation against cycle ceilings.
Fixed `CCP-RULE-1` plans remain supported; the new path does not turn the LLM into a fixed recipe selector.

Current raw telemetry has no reviewed calibration/method adapter. It is descriptive, with exact reading identity,
dataBasis, identityAssurance, observedUnit and mixed-source aggregate warnings. It is never a validated numerical
adjustment fact. Required measured facts without a verified adapter block the proposal before model dispatch.
Raw mg/kg values are never converted into a fertilizer deficit. Generic age/stage envelopes can explicitly require
no soil facts. No real agronomic envelope is installed by application startup or this implementation.

The model's title, explanation, preconditions and handles are untrusted candidate material. Executable draft titles
and notes use neutral server text. Bounded numerical validity is not proof of agronomic optimality or entailment.
Irrigation proposals are checks; there is no pump command, water volume or automatic irrigation execution.

## Additive API

All routes are under `/api/v2/care`, ADMIN/OWNER only, current Farm/Zone authorization before flag/schema disclosure,
actor-owned job identity, no-store responses, canonical decimal strings and lowercase UUIDs.

- `GET /rules/{ruleRevisionId}?farmId&zoneId&forDate`: applicable immutable rule detail.
- Existing `GET /zones/{zoneId}/context?farmId`: additive consistent bounded ledger.
- `GET /tasks/{taskId}/executions?farmId&zoneId`: complete root-to-leaf correction chain.
- `POST /ai-proposals`: exact CCP-AI-1 request; 202 new job, 200 exact replay.
- `GET /ai-proposals/{proposalId}?farmId&zoneId`: status/result readback, never redispatch.
- `POST /ai-proposals/{proposalId}/cancel`: exact farmId/zoneId/expectedVersion body.
- Existing CCP-1 `/operations`: new ADOPT_AI_PROPOSAL command creates one new DRAFT only.

The job view includes createdAt/capturedAt/expiresAt, contextHash/resultHash, safeErrorCode and the historical
adoptionOperationId after adoption. The terminal result includes candidate, normalizedDraft only when validated,
checks, nullable provider usage, server-owned evidence handles/passages/references and structured inputBasis.
The UI must show semantic quality NOT_ASSESSED and require human review. These review fields expire with the job
payload; immutable plan revisions retain only operational doses, source references and validation hashes, not the
objective, raw passage bodies or copied telemetry/history context.

ADOPT_AI_PROPOSAL uses the existing care receipt and audit transaction. It rechecks actor, scope, versions, TTL,
current facts/weather, exact immutable result, current envelope and source-head eligibility under locks.
It creates no task, reservation, execution, reminder or ordinary care log. A different adoption operation cannot
create a second draft; the exact original operation can replay its historical receipt.
Existing ACTIVATE_PLAN remains a separate explicit human action and revalidates envelope v2 doses and anchors.
Reported actual work is retained truthfully; v2 actuals outside reviewed conditions are not marked validated.

## Job, cost and recovery policy

One active job per actor, one globally claimed job; five new actor jobs and fifty global jobs per UTC day.
Replay occurs before new admission OFF/quota/date gates, while authorization remains mandatory.
An actor+UUID+epoch transport fence and durable one-per-kind attempt row precede external dispatch.
One embedding reservation and one completion reservation per job; no completion retry, repair, fallback, tools,
streaming or new UUID on readback. Existing Gemini query binding disables SDK/transport retries.
DeepSeek uses the existing configured API key/model, fixed official endpoint, JSON output, thinking disabled,
4096 requested output tokens, 60-second response deadline and response byte caps.
Provider model alias differences have not been accepted by a real pilot; an unexpected returned model fails closed.

Capture is bounded, job lease 120 seconds, proposal validity 30 minutes, context 49152 UTF-8 bytes,
model content 65536 bytes, at most twenty tasks/three products per task/eight source passages/twenty history records.
Dedicated finite daemon dispatch/retrieval/privacy workers do not occupy the application's shared scheduler.
Expired leases become UNKNOWN and retain attempt reservations. There is no automatic paid replay.
Privacy maintenance continues when new admission is OFF, if the explicit AI tables exist.
After 24 hours terminal raw request/context/result bodies are redacted; digest, admission day, attempt and adoption
tombstones remain. A stopped or unavailable database may delay the janitor; enabling admission is not a substitute
for checking operational cleanup health. Canceling after adoption returns the current ADOPTED view and receipt link.

## Schema and operation gates

`CROP_CARE_AI_ENABLED=false` (or `care.ai.enabled=false`) is the default. The ordinary care/reminder flags are unchanged.
The resource `db/crop-care-ai-plan-001.sql` is an explicit additive migration for ccp_ai_job, ccp_ai_attempt,
ccp_ai_adoption. It requires the existing care schema, an operator-set expansion marker and the existing runtime role.
No auto-DDL, SQL init, new role, credential change or RLS privilege claim is introduced. A privileged existing role
still requires API/query privacy controls; the code does not pretend BYPASSRLS becomes tenant isolation.
Function bodies, exact trigger bindings, expected indexes and table privileges are checked against the pinned catalog.
Startup OFF works without AI tables; startup ON rejects missing migration or automatic DDL and makes no provider call.

This change does not migrate a real DB, enable a flag, deploy or create approved professional rules.
Rollback before AI writes is additive; after any v2 draft/task write, rollback to an older image requires separate
compatibility review. Do not drop tables, erase receipts or silently reinterpret v2 doses as fixed-v1 events.

## Verification and remaining gates

Run the CareAi*Test and CarePlan*Test groups with Maven and the explicitly isolated local PostgreSQL fixture.
Actual loopback HTTP verifies CSRF, authentication, role restrictions, bounded bodies and one-request provider behavior.
Software arithmetic fixtures and fake knowledge/model/weather ports are clearly labeled and are not field measurements
or professional approval. RAG regression uses controlled inputs, not a live Qdrant/Gemini call.
The task review report and protocol mapping distinguish PASS, PARTIAL and NOT_RUN; selected tests do not close all C0 protocols.
Remaining gates: Antigravity FE integration, real governed Qdrant/weather integration, real-provider pilot with budget,
professional envelope/content review and independent live acceptance. No model accuracy or field effectiveness result
can be inferred from these software tests.
