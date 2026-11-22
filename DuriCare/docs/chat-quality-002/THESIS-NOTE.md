# CHAT-QUALITY-002 — thesis traceability

2026-11-22 Asia/Bangkok; branch be/CHAT-QUALITY-002; base a2d43f2c31a767f9be8bb11f9023a401fa0da71f.
HUMAN continuation authorization; same task-owned worktree reused after the prior
chat improvement was merged. No new Issue/PR created; current changes uncommitted.
Approved shared reference 0675e008d694c425422ea2fd4f3474ef7825d78e retained and verified.

Motivation/source state: the existing max8 model-round guard applied only when
governed retrieval was enabled. A finite model double requesting the same query
tool passed a ninth dispatch through the real configured client with reader OFF.
CQ2-BASELINE records1 actual failure (9 >8), not a real production incident.

Implemented: synchronized request-local eight-dispatch ceiling, inner chat
advisor installed for both providers, shared context across quota fallback,
deterministic focusing response tagged chat-guard on exhaustion. Existing
governed checks run first; scheduler behavior, sources, routing, API and DB remain
unchanged. Challenges: count actual model dispatches inside the tool loop; avoid
reset on fallback; preserve strict governed refusal/persistence semantics.

Tested: CQ2-FOCUSED (final broad subset) 63 PASS; CQ2-BROAD
922 PASS / 512 SKIP, zero FAIL/ERROR.
CQ2-BINDING covers exact diff, frozen baseline probe and source/artifact hashes.
Verified only under scripted model/tool fixtures. Real model semantic quality,
source entailment, wall-clock behavior, token/cost control, live runtime, UI and
PostgreSQL were NOT RUN. No claim of improved agricultural accuracy or measured
latency. Proposed canonical thesis delta only; canonical dirty docs unchanged.
Commit/PR references and deployment evidence require later reviewed follow-ups.
