# PUBLICATION-ORPHAN-PROBE-001 — implementation and thesis evidence proposal

Investigation began 11 December 2026; verification continued 12 December 2026 (UTC+7).
Base: 469182698ec2ab723ff226766f70c56a9c1ea46d (main, PR82). Branch: codex/publication-orphan-probe-001.
The clean task-owned care-numeric-preview worktree was reused; no new worktree was provisioned.
Approved shared docs: E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123 at 8a3115ee23976b13f48b54662ed18940917a8d4f. Eleven immutable files, including thesis/FEATURE_LOG.md and thesis/evidence/README.md, were loaded and hash-verified. Shared dirty docs were not edited.

## Motivation and evidence

The OWNER numeric care pilot e0e4d519-b20f-413c-bf06-4b4b4b4c9e6f stopped BLOCKED_EVIDENCE. Safe live diagnostics identify SELECTION_ADMISSION, QueryTimeoutException, SQLSTATE57014, 10034ms, eight vector candidates, and a cancelled knowledge_source FOR SHARE statement. Later read-only observations counted 24324 successful cleanup jobs and ~98–101% PostgreSQL CPU (approximately one core). These later snapshots do not retrospectively identify the exact row blocker or prove all CPU was caused by one function.

The previous reconciler queued another cleanup job for old non-active namespaces, including namespaces already empty. A fresh isolated PostgreSQL baseline replay using the two original compiled worker/store classes produced one cleanup job where the new empty-namespace regression expected zero. Baseline classes were restored to the candidate afterwards; application source was not swapped or reset.

EVD-ORPHAN-PROBE-20261212-01: approved plan and read-only live diagnostics in the earlier care-numeric-postmerge packet.
EVD-ORPHAN-PROBE-20261212-02: baseline-bytecode-replay-r2.log, expected0/actual1. Earlier compilation/setup/engine failures are retained separately and are not counted as a reproduced application defect.

## Design and behavior

- Separate read-only orphan hints from enqueueing. A hint is never deletion authority. The store rechecks job/run/publication bindings, quiet lease, terminal state, absence of a live job and active accepted-run exclusion under the existing source/head/job locks before creating cleanup work.
- Probe the existing exact publication/run vector namespace before enqueueing. Empty namespaces create no job, run, event or cleanup receipt. A positive count enters the existing verified cleanup flow. An exception, cancellation or negative count is unknown, never empty/success.
- The existing reconciler interval remains60seconds. At most four namespace probes are attempted per reconciliation. Existing30second transport deadlines and bounded network executor remain. No external probe is permitted inside a caller transaction. Concurrent reconciliation of the same worker is fenced.
- Throttle every attempted namespace, including failed/unknown probes, for at least one hour of monotonic time. Actual revisit time also includes polling/traversal delays. The scheduling window holds at most4096 namespace attempts and stops admitting new entries while full until entries expire.
- A publication cursor rotates the scan across publications; a bounded per-publication run cursor advances across namespaces even when earlier throttle entries expire. Empty namespaces remain eligible for later probes; they are never permanently excluded.
- Run cursors are soft per-process scheduling state, with at most4096 publication entries and least-recently-used eviction. Restart permits fresh bounded reads; no durable probe success is fabricated. This does not claim globally coordinated quotas or universal starvation bounds across frequent restarts or more than4096 publications. Existing persisted cleanup history remains a fallback ordering for a publication without a remembered cursor.
- No REST/JSON API, schema/migration, env, fingerprint, source eligibility gate, retrieval ranking, LLM prompt, dose calculation or10second RAG admission deadline changes. PublicationVectorPort is unchanged. OrphanNamespace is an internal scheduling record, not an HTTP DTO.

## Changed responsibilities

PublicationWorkerStore owns read-only candidate SQL and locked enqueue revalidation. PublicationWorkerService owns bounded probe orchestration and diagnostics. OrphanProbeWindow owns only monotonic throttling and traversal cursors. Lifecycle/race fixtures explicitly inject positive hints; separate tests exercise actual empty/unknown/positive probes and real database revalidation.

## Verification

EVD-ORPHAN-PROBE-20261212-03: named JUnit results and logs in the task evidence packet. Focused pre-cursor run:24 PASS,0 failures/errors/skips. Final results must be taken from the source-bound report/metrics rather than adding overlapping suite totals.
Required cases include empty namespace/no job growth; one-hour recheck and late points; unknown/negative count; restart; four-probe budget;101-run traversal despite expiry; provider fingerprint; no network in transaction; active accepted-run rejection; same-publication next-run selection; source write versus RAG share-lock contention; existing fencing/retry/revoke/cleanup receipts and governed gates.

EVD-ORPHAN-PROBE-20261212-04: exact diff, source manifest, Java architecture guard, doc binding and fixture shutdown records. Java17/Spring Boot4.1.0 and existing dependencies are unchanged; Maven runs offline. PostgreSQL17.6 is task-owned on localhost55486 with synthetic credentials/data and fake embedding/vector/weather/MQTT/notification transports. No live provider, AI, broker publish, production DB/config write, production restart or deployment in this implementation.

## Limits and review boundary

Preventing empty cleanup churn does not remove the existing24324-job audit history, and does not prove that every legitimate cleanup commit now fits the live RAG deadline. No production performance or semantic/agricultural accuracy claim is made. Real Qdrant behavior remains separately gated; the HTTP/provider fixtures are not live cloud validation.

After source review, human-approved commit/push, human merge and existing CD, independently verify idle cleanup behavior, resource usage and fresh bounded numeric care acceptance. The previous failed pilot must not be replayed blindly. No adoption, calendar activation, actual fertilizer execution or pump command occurred during this repair.

This is a proposed thesis feature-log/evidence addendum, not a publication or academic conclusion. Source remains unstaged/uncommitted pending full diff review. No PR creation, merge or deployment by Codex.

## Final local results — 12 December 2026

The latest named class results across the recorded segments consolidate to339 PASS,0 failures/errors/skips across19 suites. These are deduplicated class results, not the sum of overlapping Maven runs. The source-bound task report/TEST-METRICS.json records every case and its evidence segment.22 new cases cover the probe/scheduling/PG behavior. The broad worker integration class passed all79 cases, including its existing101-namespace lifecycle history case; the separate101-run expiry test verifies the new soft cursor logic.

The initial wide run completed262 passing cases and16 fixture errors. The disposable DB initially lacked anon/authenticated roles required by existing privacy tests; these NOLOGIN roles were created only in the fixture. The consumer fixture lacked the current IWeatherHistoryService dependency and predated the separate chat classification phase. It now supplies a mock weather history port and an explicit IN_SCOPE fake model response for the in-scope test questions, while retaining the real classifier advisor/parser, its no-tool assertion and all grounding/admission/persistence assertions. Domain/fallback model mocks remain distinct. No production scope logic or guard was weakened. An additional60 scope/parser/wire cases passed.

A focused pre-cursor run passed24 cases. All failed setup/assertion/classifier-fixture attempts remain recorded separately. They are not described as passing runs or erased. The final selective consumer/scope Maven run passed70 cases. Maven used the existing offline dependencies; selective test-source recompilation was enabled for the final fixture follow-up after the full application/test compile.

An EMPTY probe itself creates no cleanup work/receipt for that namespace. Existing lease expiry, pending cleanup, retry and reconciliation operations retain their original behavior. Previously queued work and the accumulated production audit history are not removed by this change.
