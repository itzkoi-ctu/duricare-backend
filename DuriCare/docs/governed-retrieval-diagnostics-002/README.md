# GOVERNED-RETRIEVAL-DIAGNOSTICS-002

Task base: `969d24bbcb98a6b678bea69bab5a00e6f6044f9a` (merged diagnostics PR68). Branch: `codex/governed-retrieval-diagnostics-002`. This follow-up reuses the clean task-owned worktree; no new worktree was provisioned. It does not change source selection, current legacy fallback, authorization, retries, budgets, public DTO/schema/env or user-facing refusal.

## Confirmed observation

The supplied request `fdc9ad4e-946a-4328-961a-d7c5f6d3cd02` returned an answer after `Governed retrieval status=UNAVAILABLE distinctPoints=7 rejected=7`. It used one legacy UNKNOWN hit `irrigation-kien-thiet-co-ban`, not the named governed VietGAP hits from the earlier request. That ID matches the built-in JSON entry with source null. This identifies the path, not an expert source or validated irrigation threshold. ADMIN Farm ownership is not the cause shown by the tool trace.

A bounded read-only SSH inspection of backend and PostgreSQL Docker logs from12:30:50Z through12:31:40Z found the UNAVAILABLE marker but none of the enumerated timeout/deadlock/permission/pool/OOM markers. Backend was running with restartCount0. Only42 backend and3 PostgreSQL lines were read. This narrow observation does not rule out Java/JDBC/application errors and cannot recover the exception discarded by the old catch. No raw logs, env values, DB content or credentials were retained. No container exec, SQL request, provider/model request, config change or restart occurred.

## Reproduced implementation defect

GovernedRetrievalService catches RuntimeException around three distinct stages, resets to legacy-only results and discards the exception. Previous diagnostics cover answer rejection and final persistence, not this non-rejecting fallback path. Thus a successful answer can still indicate a governed retrieval outage. Existing rejectedCount is computed after validCount resets to0; when UNAVAILABLE it is not proof that all inspected candidates were individually invalid.

## Safe stage diagnostics

New WARN example (illustrative, not the actual production cause):

`Governed retrieval unavailable requestId=<existing trusted UUID> phase=CANDIDATE_VALIDATION failureKind=DATA_ACCESS failureType=QueryTimeoutException domainCode=NONE sqlState=57014 round=1 distinctPoints=7 phaseElapsedMs=1200 rejectedCountReliable=false fallback=LEGACY_ONLY`

Phases:

- GOVERNED_SEARCH: governed collection metadata/search and raw candidate processing.
- CANDIDATE_VALIDATION: publication/readiness/PG-authoritative validation of vector candidates.
- SELECTION_ADMISSION: GateA final eligibility/lock/catalog check on selected hits.

Exception type and domain code are allowlisted constants; messages, SQL text, prompts, excerpts, source URLs and stack traces are not added to the log. SQLSTATE uses the existing bounded-safe extraction. Phase time is a local monotonic elapsed observation, not a performance benchmark. Calls to the unscoped comparison pool log requestId=untracked; actual chat search carries its trusted evidence requestId.

The new event MUST NOT set the collector's rejected flag or rejection reason: legacy fallback is still the reviewed current behavior. No additional retry/provider call is introduced. A fixed metadata log annotates reliability without changing the existing diagnostic record shape/counter semantics. Changing whether UNKNOWN/legacy evidence may support advice is separate policy work requiring explicit review.

## Acceptance / next runtime check

After HUMAN review/merge/deploy, one separately authorized question can identify the exact stage/type/code using `Governed retrieval unavailable` and its requestId. Match that to `Agent evidence retrieved`. If no outage occurs, do not call the historical cause fixed. If phase/type indicates a reproduced defect, prepare a narrow fix with tests; do not disable publication readiness, loosen permissions, mass reindex, remove sources or retry blindly.

This implementation fixes missing diagnostic information. It does not claim to fix an unknown historical production exception.
