# CHAT-QUALITY-001 — thesis evidence note

Date: 2026-11-22 Asia/Bangkok. Branch: be/CHAT-QUALITY-001.
Backend base: `70335189c962f08426c72c588ea12f72d65a0868`. Approved shared-reference revision: `0675e008d694c425422ea2fd4f3474ef7825d78e`.
Task authority: HUMAN selected accuracy/data/sources/citations, then approved the
first increment and isolated worktree with “Duuyet”. No remote Issue/PR created;
candidate is uncommitted. This note is a reviewable delta for the shared thesis
feature log/evidence index, not a modification of the dirty canonical docs.

Motivation: a generated answer can cite an invented source or mix a retrieved
name with another result's tier. Initial code only logged unknown source names
and never enforced the source–tier pair. Ten of the thirty identical scripted
boundary probes reproduced escaping unsupported drafts on the pinned baseline.

Implemented: per-request source–tier attribution collection and whole-draft
refusal for unsupported/malformed explicit `Căn cứ:` citations. Governed mode
discards the collector and retains Gate B refusal behavior; legacy mode returns
a deterministic verification refusal. Prompts clarify existing current-evidence
and exact-tier rules. API/schema/dependencies/retrieval ranking unchanged.

Tested: final broad offline result 880 PASS,
0 FAIL, 0 ERROR,
512 SKIP. Same thirty probes now all PASS. Stable evidence
IDs CQ-BASELINE, CQ-FOCUSED, CQ-BROAD, CQ-BINDING refer to the artifact names in
IMPLEMENTATION-REPORT.md. An earlier Mockito self-attach attempt was aborted as
infrastructure failure and is not counted as a successful test execution.

Verified boundary: explicit citation attribution and tool evidence transport.
Unresolved: expert-reviewed semantic relevance/entailment, missing citations in
uncited advice, unsupported numbers outside explicit citations and actual
Gemini/DeepSeek quality. Real provider/live runtime/PostgreSQL were NOT RUN.
The offline success cannot support a claim that agricultural answers are correct
or that real-model accuracy increased by a measured percentage.

Rollback: application-only artifact rollback through the normal HUMAN-controlled
release process. No schema/data change to reverse. Deployment was not executed.


## Successor — approved DeepSeek-primary chat

Same date/branch/base; HUMAN explicitly approved same-worktree implementation,
then requested503 checks. Implemented chat-only provider selector/default
DeepSeek, Gemini429 fallback, typed quota detection at the DeepSeek HTTP boundary;
scheduler/embedding policy retained. No API DTO/schema changes or dependencies.
Optional AGENT_CHAT_PRIMARY_PROVIDER controls application routing; Gemini remains
required for scheduler/fallback/embedding. Both providers retain common trusted
identity/evidence/citation guards.503 propagates without provider failover.

Tested: focused100 PASS; final broad 911 PASS /
512 SKIP, zero FAIL/ERROR. First compile and incomplete
fixture attempts are retained separately. Evidence IDs CQ-DS-FOCUSED,
CQ-DS-BROAD, CQ-DS-503 and CQ-DS-BINDING map to the successor report and seal.
503 and429 are provider-boundary fixtures, not live failures. Model quality,
live provider availability, billing, production, PostgreSQL and deployment remain
NOT RUN. Earlier citation-only counts are historical, not current source binding.
No accuracy/latency/cost improvement measured. Exact diff remains for HUMAN review;
no commit/PR reference exists. Canonical thesis/docs were not edited.
